# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

flipx is a single-module Android app (Kotlin, package `com.flipx.hinge`) for the Anbernic RG Rotate (Android 12, Unisoc T618, non-rooted). It holds the HOME role and routes the home button to one of two targets, usually launchers but any app will do, depending on whether the hinge is open or closed. Privileged work runs as the `shell` uid through [Shizuku](https://shizuku.rikka.app).

## Commands

Needs JDK 17 (`JAVA_HOME`) and the Android SDK (`ANDROID_HOME`, compileSdk 34). The wrapper downloads Gradle 8.7.

```
./gradlew assembleDebug
./gradlew assembleRelease
./gradlew lint
./gradlew testReleaseUnitTest
./gradlew testReleaseUnitTest --tests "com.flipx.hinge.SwitchRulesTest.featureOff_staysInEveryApp"
adb install -r app/build/outputs/apk/release/app-release.apk
adb logcat -s FlipxHinge        # every component logs under this one tag
```

Unit tests cover only the plain-Kotlin logic (`HingeKeys`, `SwitchRules`, `OwedSwitch`, `Pause`, `HomeClaim`, `FunctionKeyWatcher`, `Hotkeys`, `KeyAction`, `Brightness`, `ScreenTimeouts`, `OemRotation`, `OemHinge`, `ShoulderButtons`, `JumpPositions`, `ShizukuSetupState`, `TargetRows`, `RecentApps`, `UncoveredLauncher`). Everything else about hinge behavior can only be verified on the physical device, by flipping the hinge and watching logcat. The README's Troubleshooting section shows the expected log sequence.

Release builds are deliberately signed with the debug keystore so they upgrade dev installs in place. That key is per machine: installing over an APK built elsewhere (including upstream releases) needs an uninstall first, which clears flipx's settings.

## Architecture

The code runs in two processes with different uids, and most of the design follows from that:

- **App process** (normal uid): `MainActivity` (settings, grouped by hinge position), `StatusActivity` (setup details), `SetupStep` (what's missing and how to fix it, shared by both), `ShizukuSetupActivity` (installs and sets up Shizuku-Next), `HomeRouterActivity` (the HOME activity), `PauseTile` (quick settings tile), `ButtonBlocker` (accessibility service), `HingeReceiver`, `BootReceiver`, `ShizukuBridge` (binds the daemon), `Prefs`.
- **Daemon** (`HingeUserService`, shell uid): a Shizuku UserService with `daemon(true)`, so it outlives the app process. It cannot read `Prefs`; its configuration lives in in-memory fields that the app pushes over AIDL (`IUserService.aidl`). It does its work by spawning shell tools (`getevent`, `am`, `wm`, `cmd role`, `dumpsys`).

Flow on a hinge flip:

1. The daemon parses raw hex `getevent` output from `/dev/input/event2`. `KEY_F12` down = closed, `KEY_F12` up = open, `KEY_F9` down = open from sleep. `HingeKeys` drops the events that sleeping produces (see Device findings).
2. `writeState` sends an explicit `am broadcast` to `HingeReceiver`, which saves the state in `Prefs`. It is a receiver, not a service, because Android 12 blocks shell from starting services in background apps.
3. The daemon applies the rotation lock if enabled, then sends an implicit `flipx.HINGE_OPEN` / `flipx.HINGE_CLOSE` broadcast for external automation apps such as MacroDroid.
4. `maybeAutoSwitch` fires a HOME intent if `SwitchRules` allows it: always from flipx or a configured target (even an emulator), and from other apps only when the user has enabled that and the app isn't marked "stay". Known emulators are "stay" by default; `Prefs` stores only the user's changes to those defaults.
5. `HomeRouterActivity` reads the state from `Prefs`, launches the target and finishes. A normal home press enters here. The daemon's HOME intents carry the position (`EXTRA_OPEN`), which the router saves first, in case the app was killed before step 2 could.
6. If step 4 stayed in the app, the switch is owed (`OwedSwitch`). Launchers run as ordinary tasks, so leaving that app with Back reveals the old launcher with no HOME intent. The daemon follows `wm_set_resumed_activity` in the events log and fires HOME when the wrong launcher appears.
7. The same log shows when a launcher that the user didn't pick comes to light because an app closed (`UncoveredLauncher`). Android's home layer still holds a stock launcher, and `startActivityFromRecents`, which both the recent apps screen and `showTask` use, puts that layer right behind the app. The daemon then fires HOME. A launcher the user opened themselves is left alone; the reasons in the log tell the two apart.

`writeState` waits for its broadcast to finish and must stay ahead of `maybeAutoSwitch`; otherwise the router reads the previous hinge state. It uses the foreground broadcast queue, because at boot the background one is blocked for about 10 seconds.

After a boot the first launcher is chosen before the daemon runs, from the state saved in `Prefs`. When the daemon starts it reads the real position and treats the switch as owed, which corrects a wrong launcher.

Pausing (`Pause`, from the tile or `MainActivity`) stops steps 4 and 6 and keeps Home at the position the hinge had when pausing. That position is saved in `Prefs` and sent to the daemon; the real one is still tracked, and everything else follows it. `OwedSwitch` works with the position Home uses, so flips while paused don't touch it. When Home's position changes on resuming, the switch is owed.

Function key (`FunctionKeyWatcher`, KEY_F10 on `/dev/input/event3`): held for 500 ms, it makes the OEM give the HOME role to a stock launcher and open it. That happens in `PhoneWindowManager.interceptKeyBeforeDispatching`, on Android's repeated "still pressed" events, which is after accessibility services have filtered the key. So as the key goes down, the daemon has `ButtonBlocker` turn its filter on (`holdFunctionKey`), which ends the repeats, and off again on release. If that isn't possible (no accessibility service), the daemon waits for the OEM to take the role and takes it back with `cmd role add-role-holder`. Either way it checks the role for a few seconds after a long press, because Android can apply the OEM's change late, on top of flipx's. `HomeClaim` remembers a role that is still lost, so that the next press or flip takes it back.

Shoulder buttons (`ShoulderButtons`): `JoypadReader` streams `/dev/input/event3` to both this and the function key. The daemon keeps `activeButtons`, the buttons remapped at this moment (hinge closed, and the app in front isn't one that `SwitchRules.staysIn`), and runs an action only for those. It sends the same set to `ButtonBlocker`, an accessibility service in the app process that hides those presses from the app in front. The daemon turns that service on and off by editing `enabled_accessibility_services`. Without the service the actions still run, but the app gets the press too.

Hotkeys (`HotkeyConfig`), when the function key's long press is set to `HOTKEY`: while the key is held, `ComboButton`s run a second action, in every app and hinge position. Two sides decide this separately and must agree: the daemon runs the action (`FunctionKeyWatcher.onButton`; volume keys come from the hinge's event device), and `ButtonBlocker` hides the press, using the same config from `Prefs`. It needs the blocker, since otherwise the OEM reacts to the held key; without it a long press goes home instead.

Function key on an app that is already in front (`leaveApp`): the daemon takes the task used before it from `dumpsys activity recents` and shows it with `startActivityFromRecents`, a hidden call that shell has the permission for. Launchers go through Home instead, so the hinge position decides. Don't replace the call with a LAUNCHER intent: that restarts or leaves the running screen in apps like RetroArch.

Brightness (`BrightnessMemory`): on each flip the daemon saves the current level for the position being left and restores the other one. It works from `shownOpen`, the position the level on screen belongs to, so a wrong hinge reading can't save a level for the wrong position. The daemon's copy is the newest; it sends each change to the app (`ACTION_BRIGHTNESS`), which only hands it back to a new daemon.

## Rules when changing code

- **Bump `SERVICE_VERSION` in `ShizukuBridge.kt` on every change to `HingeUserService` or the AIDL.** Otherwise Shizuku keeps running the old daemon after the new APK is installed, and the change appears to do nothing.
- `ButtonBlocker` must request the key filter only while it blocks something. The filter sends every key press through flipx's main thread (about 2 ms), and games must not pay for that. Android also drops input in progress whenever the filter goes on or off, so don't toggle it needlessly.
- **A new daemon setting needs three pieces:** a `Prefs` entry, an AIDL setter, and calls to that setter both when the user changes it and in `ShizukuBridge.onServiceConnected`, which resyncs a fresh daemon.
- `pushPause` must run before `startWatch` in `onServiceConnected`, or the correction at daemon start switches launchers while paused.
- Don't send the app a broadcast and wait for it (`writeState`) inside an AIDL call, and don't take `lock` there, which a flip holds during that wait. The app calls from its main thread, which also has to run the receiver.
- AIDL methods have explicit transaction ids. Give new methods a new id, and leave `destroy() = 16777114` alone, since Shizuku reserves it.
- `ShizukuDownload` only accepts an APK signed with Shizuku-Next's certificate, which is pinned in the code. Shizuku gets shell access, so never loosen that check.
- `ShizukuSettingsFile` follows the format of `SettingsBackup` in Shizuku-Next's source. Restoring a file there replaces all settings, so only offer it for installs that flipx started. To check a change safely, load the file in Shizuku and cancel at the confirmation, which shows how many settings it read.
- Releases bump `versionCode` and `versionName` in `app/build.gradle.kts`, then push a matching tag (`v0.8`) on `main`. `.github/workflows/release.yml` builds and publishes it, signed with the key in the `DEBUG_KEYSTORE_BASE64` secret.
- The release notes are the version's section in `CHANGELOG.md` (`## 0.8`). It is written for users: features and bug fixes they would notice, in plain words. Leave out internal work such as CI, refactoring, tests and docs. Keep each bullet on one line, because GitHub shows line breaks in release notes.
- The app is shown to users as "Flipx-rgr". Code, comments and the package keep the name flipx; changing the package would lose every user's settings.
- `FlipxApp` reconnects to the daemon on every process start, but binding is asynchronous, so `ShizukuBridge.service` is still null for the first home press in a new process. Keep the `startActivity` fallback in `HomeRouterActivity` working.
- Only the UI (`MainActivity`, `SetupStep`) may call `tryBindOrRequest`, which can show the permission prompt. Background code uses `bindIfPermitted`.
- `onServiceConnected` re-sends every setting on each reconnect, so daemon setters must be harmless when repeated.

## Device findings (already investigated)

- **Read the foreground app from `dumpsys window displays`, never plain `dumpsys window`.** The plain dump starts with a snapshot of the last ANR, kept for two hours, whose stale focus lines match first and make auto-switch fire inside other apps.
- **A `KEY_F12` release while the screen is off is not an opening.** Linux releases held keys on every suspend, so a closed hinge "opens" on suspend and "closes" on resume. That release often aborts the suspend, and then the key stays released while the hinge is closed: a later real opening sends no event, and `getevent -p` reads "open". `HingeUserService.watchSensor` covers that case by watching the `GPIO KEY HALL` count in `/proc/interrupts`. The true position is in `/sys/devices/platform/gpio-keys/hall_status`, but shell can't read it.
- **Opening from sleep can turn the screen on and straight off again.** Suspending releases the held hinge key, and the kernel keeps the time of that release for the device's next event. If nothing clears it, the `KEY_F9` of a later opening carries that old time. Android counts the screen timeout from it, so once it's older than the timeout, the log shows "Waking up" and "Going to sleep due to timeout" a few ms apart. The daemon therefore sends `KEYCODE_WAKEUP` on every `KEY_F9`, unless the user turned the sleep fixes off.
- **The system setting `default_orientation` overrides `wm user-rotation`** (2 = landscape, 3 = portrait, for every app). The OEM updates it only on hinge key events, so when the key is stuck it goes stale and an opened device stays in landscape. `OemRotation` corrects it on each flip while the rotation lock is on.
- **The OEM's hinge handling makes the app in front hang while the device sleeps closed.** When two hinge key events come less than 800 ms apart, which the flickering during sleep causes, `PhoneWindowManager$SlideRunnable` injects `KEYCODE_F12`. No window can take it with the screen off, so Android reports an ANR 5 seconds later ("Application does not have a focused window") and kills the app. `OemHinge` turns the handling off (`hall_slide_enable`, on only when it's 1) while the hinge is closed and the screen is off (unless the user turned the sleep fixes off). The handling also locks on closing, unlocks on opening and updates `default_orientation`, so it must be on otherwise. An opening from sleep comes before flipx can turn it on, so the daemon then sends `KEYCODE_F12` itself, which makes the OEM read the sensor again. The "slide" actions in the device's settings don't affect the bug.
- Shell can read `/dev/input/event*` but not write to them (`sendevent` is denied). To simulate buttons, register a virtual pad with `/system/bin/uinput`; the daemon doesn't see it, but apps and `ButtonBlocker` do.
- **The OEM power saver force-stops flipx** 80 seconds or more after the screen goes off ("lock screen and clean up apps" in the events log), unless it's excluded from battery optimization. Shizuku restarts the app each time, so the kills repeat and can swallow the `writeState` broadcast of a flip. `SetupStep.ALLOW_BATTERY` asks for the exclusion. The code is `BackgroundCleanHelper` in `/system/framework/unisoc-services.jar`.
- The OEM switches the whole gamepad off while the screen is off (`singleadc-joypad/enable`, not writable by shell), so neither the function key nor the shoulder buttons can work then.
- **Don't use `KEYCODE_BRIGHTNESS_UP`/`DOWN`.** They change the level, but also open SystemUI's `BrightnessDialog`, an activity that takes the focus from a game and stays until it's dismissed. The daemon writes `screen_brightness` instead. The device has no light sensor, so there is no automatic brightness to work around.
- **Launch targets through their LAUNCHER intent, not HOME.** ES-DE's HOME activity reloads on every launch, while its LAUNCHER activity stays warm. HOME is only the fallback for launchers with no LAUNCHER entry.
- **Launchers and ordinary apps are launched differently.** `launchComponent` reorders the launcher's main activity to the front, which keeps ES-DE warm. In an ordinary app that would cover the screen the user left, so `openApp` sends what a launcher icon sends. `Launchers.isHomeApp` decides, and also counts turned-off HOME activities, because ES-DE turns its own off outside launcher mode. The picker's groups come from `listHomeApps`, which doesn't, so ES-DE can be listed under Apps and still be launched as a launcher.
- **ES-DE's 648×720 letterbox cannot be fixed without root.** `wm set-ignore-orientation-request`, `policy_control immersive.full`, `am compat` overrides and alternative intent routing were all tried and have no effect on this build.
- Shell commands that are broken or missing on this Android 12 build: `cmd media_session dispatch` (use `input keyevent KEYCODE_MEDIA_*`) and `cmd role get-role-holders` (use `cmd package resolve-activity` for HOME).
- The daemon isn't a normal app process, so some Android services aren't set up in it. `MediaSessionManager` crashes there until `MediaJump.initMediaServices` has run. Create such services lazily: an exception in the `HingeUserService` constructor means no daemon at all.
- The event device, key codes and rotation values (closed = 1, open = 0) are hard-coded for this device on purpose. `hinge-findings.md` has the reverse-engineering trail. Linux `KEY_F9` (scancode 67) appears as Android `KEYCODE_F8` in logs.
- With the rotation toggle on, both hinge directions are locked. The doc comments in `IUserService.aidl` (open = free rotation) and `Prefs.kt` (open = portrait) describe older versions; `HingeUserService.applyRotation` is correct.

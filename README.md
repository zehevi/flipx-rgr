# Flipx-rgr

> Two home screens for the Anbernic RG Rotate. Flip the hinge open, you land on your gaming launcher. Flip it closed, you land on your everyday launcher. Automatic.

The RG Rotate has a swivel hinge with a built-in Hall sensor. Flipx-rgr listens for that sensor's state changes and routes the system home button to a different launcher depending on whether the hinge is open or closed — turning the physical flip into a one-handed gaming-vs-everyday-use toggle. Optionally also locks the screen rotation to match each hinge state.

Flipx-rgr is a fork of [flipx](https://github.com/jlgrimes/flipx) by Jared Grimes. It adds opening any app instead of a launcher, switching from inside other apps, actions and combinations for the function key and shoulder buttons, screen timeouts and brightness by hinge state, and a guided Shizuku setup.

## Requirements

- **Anbernic RG Rotate** (Android 12, Unisoc T618). Other devices won't work — Flipx-rgr is hard-coded to this device's specific hinge input event.
- **No root needed.** Flipx-rgr runs as the `shell` user via Shizuku.
- **[Shizuku](https://shizuku.rikka.app)** installed and started. Flipx-rgr will not function without it.
- Two launchers you actually want to switch between (the stock Anbernic launcher, Pixel/AOSP launcher, Niagara, Lawnchair, hype, ES-DE, etc.), or any other app you'd rather land on, such as a music player.

## Install — from scratch

### 1. Install Flipx-rgr

Grab the latest APK from the [Releases](https://github.com/zehevi/flipx-rgr/releases) page and sideload it (`adb install flipx-rgr-vX.Y.apk` or open the APK file on the device).

If you have the original flipx, uninstall it first. Both use the same app ID but are signed with different keys, so Android can't update one to the other. This clears its settings.

### 2. Set up Shizuku

Shizuku gives non-root apps shell-level access using ADB. Open Flipx-rgr and tap **Set up Shizuku**; it walks you through these steps:

1. **Install Shizuku-Next.** Flipx-rgr downloads the latest [Shizuku-Next](https://github.com/rushiranpise/Shizuku-Next) release from GitHub and checks that its developer signed it. Android asks before installing it.
2. **Turn on USB debugging** and leave it on. No cable is needed.
3. **Load Flipx-rgr's settings for Shizuku.** Flipx-rgr saves a settings file to Downloads; load it in Shizuku with **Settings › Tools › Restore settings**. Flipx-rgr ticks this step once Shizuku has loaded it. Shizuku then starts on boot, restarts after a crash, and turns wireless debugging off once it is running.
4. **Pair and start Shizuku**, following its own instructions.
5. **Allow Flipx-rgr** when Shizuku asks.

After each reboot, Shizuku needs Wi-Fi once to start, and Android asks whether to allow wireless debugging. Tap **Allow**; hinge switching starts a few seconds later. Ticking "Always allow on this network" doesn't help, because Android 12 forgets it when it restarts.

With USB debugging on and TCP mode in use, other devices on your Wi-Fi can see the debugging port (5555). A new computer still needs your approval, so don't accept a debugging prompt you didn't expect.

If Shizuku is already installed, Flipx-rgr uses it as it is and never touches its settings. The [original Shizuku](https://shizuku.rikka.app) works too.

### 3. Configure Flipx-rgr

Open Flipx-rgr. The top line shows whether it's running. While something is missing, a box below it says what and has a button to fix it; work through those until it says "Flipx-rgr is running". Tap the line for details.

1. **Grant Shizuku permission** — Flipx-rgr will prompt; allow it.
2. **Start the watcher** — this happens by itself; if not, tap *Start watcher*.
3. **Pick your launchers, or any other app:**
   - **When open → Launcher or app:** your gaming launcher (e.g. ES-DE).
   - **When closed → Launcher or app:** your everyday launcher (e.g. the stock Anbernic launcher), or an app such as a music player.
   - The picker lists launchers first, then every other app with an icon. If you pick an app, the home button opens it while the hinge is in that position, so you won't have a normal home screen there. A running app resumes where you left it.
4. **Make Flipx-rgr the default home** — tap **"Make Flipx-rgr the home"**. Silent (no system chooser dialog) because it goes through Shizuku.
5. **Turn off battery optimization for Flipx-rgr** — tap **"Turn off for Flipx-rgr"**, then **Allow**. Otherwise the device's power saver can stop Flipx-rgr while the screen is off.

That's it. Press home or flip the hinge — Flipx-rgr routes you to the right launcher based on hinge state.

### 4. (Optional) Lock orientation to hinge state

**Lock rotation to the hinge** hard-locks the display rotation based on hinge state:

| Toggle | Hinge close | Hinge open |
|--------|-------------|------------|
| ON  | locked landscape (rotation 1) | locked 90° CCW of close (rotation 0) |
| OFF | Flipx-rgr doesn't touch rotation | Flipx-rgr doesn't touch rotation |

The open rotation matches the device's physical pivoted orientation when the hinge is open. Default off — turn on if you want Flipx-rgr to control rotation; leave off if you want apps + sensor to handle it.

### 5. (Optional) Switch from inside other apps

By default a flip only switches when you're already on one of the launchers or apps you picked. Turn on **Leave apps when flipping** and a flip will also leave whatever app you're in.

Tap **Games and apps to leave alone** to pick the exceptions. Common emulators are recognized and ticked for you, including ones you install later; untick any you don't want protected. An app you picked for a hinge position is never protected: a flip always leaves it, even if it's an emulator.

### 6. (Optional) Use the function key

Turn on **Use the function key** under **Features**, then choose what it does:

- **Short press**, separately for hinge open and closed: open an app, play/pause, stop music, next or previous track, forward or back 10 seconds, brightness up or down, or go to your launcher or app. The 10-second jumps work in apps whose media notification has a progress bar you can drag.
- **Long press**: open an app, go to your launcher or app, or use the key as a hotkey for other buttons.

If the app a press opens is already in front, that press takes you back to the app or game you used before it, exactly as you left it, or to your launcher. So one key can switch between a game and your music player.

Without this setting, a long press makes Android replace Flipx-rgr as your default home with a stock launcher. With it on, Flipx-rgr hides the key from Android while you hold it. It uses its own accessibility service for that, listed in Android's accessibility settings; it can't see what is on your screen. A few apps, mostly banking ones, refuse to run while any such service is on.

If you hold another button in a game while you press the function key, the game may see that button released.

**Hotkey for other buttons** gives the volume buttons, L1, L2, R1 and R2 a second function while you hold the function key. It works with the hinge open or closed, and in games too. At first, volume up and R1 raise the brightness, and volume down and L1 lower it; L2 and R2 stay normal. Change that under **While holding the function key**, which appears once you pick this option. A short press keeps its own action.

### 7. (Optional) Remap L1, L2, R1 and R2 while closed

Turn on **Remap L1, L2, R1 and R2** under **Features**, then pick an action for each button under **When closed**: the same choices as a short press of the function key. It starts with L1 as previous track and R1 as next track. **Normal button** leaves a button as it is.

- With the hinge open, all four are always normal buttons.
- They also stay normal in anything on the **Games and apps to leave alone** list. Common emulators are already on it; add Android games you play with the hinge closed. If you picked a game to open when closed, tick it there too; that only keeps its buttons normal.
- They only work while the screen is on, because the device switches its gamepad off with the screen.
- Apps don't see the press of a remapped button. To hide it from them, Flipx-rgr turns on its own accessibility service, listed in Android's accessibility settings; it can't see what is on your screen. A few apps, mostly banking ones, refuse to run while any such service is on. The service is off if you use neither this option nor the function key.

### 8. (Optional) Set the screen timeout by hinge state

Turn on **Set the screen timeout** under **Features** and pick a timeout under **When open** and **When closed**, for example 15 seconds closed and 10 minutes open. The choices are the ones Android's own display settings offer. Every flip then changes Android's screen timeout; turning the option off puts back the timeout you had before.

### 9. (Optional) Remember the brightness

Turn on **Remember brightness for open and closed** under **Features** and keep adjusting the brightness as you always do. Each flip saves the level you had and brings back the one you last used in the new position. Both positions start at the level you have when you turn it on.

You can also change the brightness with buttons: pick **Brightness up** or **Brightness down** as an action for the function key or a shoulder button. There are ten steps.

### 10. (Optional) Pause switching

Turn on **Pause switching** at the top of Flipx-rgr to flip the hinge without changing launchers. Home then keeps opening the launcher you had when you paused, whichever way the hinge is. Rotation, screen timeouts, brightness and button actions still follow the hinge. The pause lasts until you turn it off, also after a reboot; Flipx-rgr then goes to the right launcher if you're on the wrong one.

There is a quick settings tile for this too. To add it, swipe down twice from the top of the screen, tap the pencil, and drag **Flipx-rgr** up to the other tiles. Tap the tile to pause or resume; hold it to open Flipx-rgr.

### 11. Sleep fixes

The RG Rotate has two problems of its own when it sleeps with the hinge closed. **Fix sleep problems** under **Features** works around both. It's on from the start; turn it off if you'd rather have the device behave exactly as it came.

- **Apps get closed.** While asleep, the device can send the app you left open a false key press. Android then takes that app for frozen and closes it. Flipx-rgr turns off the device's own hinge handling while the hinge is closed and the screen is off, and back on when either changes.
- **The screen turns off right after you open the hinge.** Flipx-rgr turns it back on.

What you picked for sliding in the device's own settings, such as locking and unlocking, keeps working.

### 12. (Important) Turn off other "launcher mode" toggles

If ES-DE has its **launcher mode** Quick Settings tile enabled, **turn it off**. Flipx-rgr needs to be the only app holding the HOME role; otherwise ES-DE will re-grab it and you'll lose the routing.

## How it works

```
[hinge Hall sensor]
         │  (KEY_F12 press = closed, release = open;
         │   KEY_F9 press = wake-from-sleep open;
         │   KEY_F12 changes caused by the device sleeping are ignored)
         ▼
/dev/input/event2  (gpio-keys, kernel input device)
         │
         ▼  (getevent, running as shell uid via Shizuku UserService)
HingeUserService
         │  Explicit broadcast: am broadcast -n com.flipx.hinge/.HingeReceiver
         ▼
HingeReceiver  →  SharedPreferences  (hinge_is_open := true/false)

When you press home (or the auto-switch fires after a flip):
         ▼
HomeRouterActivity (Flipx-rgr is the HOME role holder)
         │  reads hinge state from SharedPreferences
         ▼  am start -n <target>/.MainActivity via Shizuku (shell uid)
[launcher or app for this hinge position]
```

The auto-switch on flip is the same path — when the UserService catches a transition, it also checks the current foreground app (via `dumpsys window`) and, if you're already sitting on either configured launcher or app (or in an app you've allowed flips to leave), fires a HOME intent so the new launcher takes over without you needing to press home manually.

Both launchers stay warm in their task stacks across flips — the second time you flip back to one, it resumes instantly instead of cold-starting.

The full reverse-engineering trail (how we figured out the hinge is wired to `KEY_F12` / `KEY_F9` on `/dev/input/event2`) is in [`hinge-findings.md`](./hinge-findings.md).

## Known limitations

**ES-DE renders at 648×720 instead of the full 720×720 panel.** The RG Rotate's Unisoc Android 12 build applies a framework-level letterbox to apps that declare `screenOrientation="userLandscape"` in their manifest (which ES-DE does), reserving 36 pixels of black on each side. This is enforced by the OEM framework overlay; no userspace lever exposed to shell uid overrides it. We tried every documented mechanism (`wm set-ignore-orientation-request`, `policy_control immersive.full=*`, per-app `am compat` overrides, alternative intent routing) — none take effect on this build. Fixing requires root + a Magisk module that patches the framework resources.

## Troubleshooting

**Flipx-rgr says "Shizuku not running" but I just started it.**
Open Shizuku, confirm it shows "Shizuku is running". If it's stopped, restart it via Wireless Debugging or ADB.

**The flip works but the launcher doesn't auto-switch when I'm on a home screen.**
Check `adb logcat -s FlipxHinge`. You should see, on every flip:
```
fired flipx.HINGE_OPEN; state := open
state := open via receiver
foreground=<pkg> onLauncher=true ...
launched via Shizuku: <component>
```
`onLauncher=true` also covers an ordinary app you picked for a hinge position.

If `state := ... via receiver` is missing, make sure you installed the latest APK and that the Shizuku daemon was restarted to pick up the new code (in Flipx-rgr, tap **Status**, then stop and start the watcher).

**Opening the hinge after a while sometimes shows the wrong launcher.**
The device's power saver may be stopping Flipx-rgr. Tap **Status** and check that it says "Excluded from battery optimization: yes". If it doesn't, use the button at the top of that screen.

**My launcher is under "Apps" in the picker, not under "Launchers".**
Pick it there; it works the same. Apps like ES-DE only count as a launcher for Android while their own "launcher mode" is on, and you should [leave that off](#12-important-turn-off-other-launcher-mode-toggles).

**The app I want isn't in the picker.**
The picker lists launchers and apps with an icon. An app that has neither can't be opened by Flipx-rgr.

**Flipx-rgr grabbed my home role and now I can't get back to my old launcher.**
Open Flipx-rgr, change **When closed → Launcher or app** to whatever you want, then close the hinge. Or uninstall Flipx-rgr — Android falls back to the next HOME-declaring app automatically.

**ES-DE reloads every time I flip back to it.**
That shouldn't happen in v0.7+ — both launchers stay warm and resume instantly. If you're seeing reloads, you might be on an older release; pull the latest from the [Releases](https://github.com/zehevi/flipx-rgr/releases) page.

**Logcat for general diagnostics:**
```
adb logcat -s FlipxHinge
```
Every important transition logs from a single tag.

## Build from source

Requires Android Studio (or just the Android SDK + JDK 17).

```
git clone https://github.com/zehevi/flipx-rgr
cd flipx-rgr
# Open in Android Studio → Run, OR from CLI:
./gradlew assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

The build is signed with your computer's own debug keystore, so it can't be installed over an APK from the Releases page, or the other way around, without uninstalling first.

### Publishing a release

Pushing a version tag on `main` makes [GitHub Actions](.github/workflows/release.yml) test, build, sign and publish the APK:

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts`, add a section for the version to [`CHANGELOG.md`](./CHANGELOG.md), and commit to `main`. That section becomes the release notes.
2. Tag that commit with the same version, for example `git tag v0.8`.
3. Push both: `git push origin main v0.8`.

The signing key comes from the repository secret `DEBUG_KEYSTORE_BASE64`.

## Credits

The original flipx and the reverse engineering are by [Jared Grimes](https://github.com/jlgrimes) with Claude. The trail is in [`hinge-findings.md`](./hinge-findings.md) — useful reading if you want to do something similar on a different OEM handheld.

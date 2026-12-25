# flipx

> Two home screens for the Anbernic RG Rotate. Flip the hinge open, you land on your gaming launcher. Flip it closed, you land on your everyday launcher. Automatic.

The RG Rotate has a swivel hinge with a built-in Hall sensor. flipx listens for that sensor's state changes and routes the system home button to a different launcher depending on whether the hinge is open or closed — turning the physical flip into a one-handed gaming-vs-everyday-use toggle. Optionally also locks the screen rotation to match each hinge state.

## Requirements

- **Anbernic RG Rotate** (Android 12, Unisoc T618). Other devices won't work — flipx is hard-coded to this device's specific hinge input event.
- **No root needed.** flipx runs as the `shell` user via Shizuku.
- **[Shizuku](https://shizuku.rikka.app)** installed and started. flipx will not function without it.
- Two launchers you actually want to switch between. flipx works with any app that declares `category.HOME` in its manifest (the stock Anbernic launcher, Pixel/AOSP launcher, Niagara, Lawnchair, hype, ES-DE in launcher mode, etc.). It won't list non-launcher apps.

## Install — from scratch

### 1. Install flipx

Grab the latest APK from the [Releases](https://github.com/jlgrimes/flipx/releases) page and sideload it (`adb install flipx-vX.Y.apk` or open the APK file on the device).

### 2. Set up Shizuku

Shizuku gives non-root apps shell-level access using ADB. Open flipx and tap **Set up Shizuku**; it walks you through these steps:

1. **Install Shizuku-Next.** flipx downloads the latest [Shizuku-Next](https://github.com/rushiranpise/Shizuku-Next) release from GitHub and checks that its developer signed it. Android asks before installing it.
2. **Turn on USB debugging** and leave it on. No cable is needed.
3. **Load flipx's settings for Shizuku.** flipx saves a settings file to Downloads; load it in Shizuku with **Settings › Tools › Restore settings**. flipx ticks this step once Shizuku has loaded it. Shizuku then starts on boot, restarts after a crash, and turns wireless debugging off once it is running.
4. **Pair and start Shizuku**, following its own instructions.
5. **Allow flipx** when Shizuku asks.

After each reboot, Shizuku needs Wi-Fi once to start.

With USB debugging on and TCP mode in use, other devices on your Wi-Fi can see the debugging port (5555). A new computer still needs your approval, so don't accept a debugging prompt you didn't expect.

If Shizuku is already installed, flipx uses it as it is and never touches its settings. The [original Shizuku](https://shizuku.rikka.app) works too.

### 3. Configure flipx

Open flipx. The top line shows whether it's running. While something is missing, a box below it says what and has a button to fix it; work through those until it says "flipx is running". Tap the line for details.

1. **Grant Shizuku permission** — flipx will prompt; allow it.
2. **Start the watcher** — this happens by itself; if not, tap *Start watcher*.
3. **Pick your launchers:**
   - **When open → Launcher:** your gaming launcher (e.g. ES-DE).
   - **When closed → Launcher:** your everyday launcher (e.g. the stock Anbernic launcher).
   - The picker shows every installed app that declares `category.HOME`. If an app you want isn't there, it doesn't qualify as a launcher and can't be routed to.
4. **Make flipx the default home** — tap **"Make flipx the home"**. Silent (no system chooser dialog) because it goes through Shizuku.

That's it. Press home or flip the hinge — flipx routes you to the right launcher based on hinge state.

### 4. (Optional) Lock orientation to hinge state

**Lock rotation to the hinge** hard-locks the display rotation based on hinge state:

| Toggle | Hinge close | Hinge open |
|--------|-------------|------------|
| ON  | locked landscape (rotation 1) | locked 90° CCW of close (rotation 0) |
| OFF | flipx doesn't touch rotation | flipx doesn't touch rotation |

The open rotation matches the device's physical pivoted orientation when the hinge is open. Default off — turn on if you want flipx to control rotation; leave off if you want apps + sensor to handle it.

### 5. (Optional) Switch from inside other apps

By default a flip only switches when you're already on one of your launchers. Turn on **Leave apps when flipping** and a flip will also leave whatever app you're in.

Tap **Games and apps to leave alone** to pick the exceptions. Common emulators are recognized and ticked for you, including ones you install later; untick any you don't want protected.

### 6. (Optional) Use the function key

Turn on **Use the function key** under **Features**, then choose what it does:

- **Short press**, separately for hinge open and closed: open an app, play/pause, stop music, next or previous track, forward or back 10 seconds, or go to your launcher. The 10-second jumps work in apps whose media notification has a progress bar you can drag.
- **Long press**: open an app, or go to your launcher.

Without this setting, a long press makes Android replace flipx as your default home with a stock launcher. With it on, flipx takes the role straight back; you may see that launcher for a moment.

### 7. (Optional) Remap L1, L2, R1 and R2 while closed

Turn on **Remap L1, L2, R1 and R2** under **Features**, then pick an action for each button under **When closed**: the same choices as a short press of the function key. It starts with L1 as previous track and R1 as next track. **Normal button** leaves a button as it is.

- With the hinge open, all four are always normal buttons.
- They also stay normal in anything on the **Games and apps to leave alone** list. Common emulators are already on it; add Android games you play with the hinge closed.
- They only work while the screen is on, because the device switches its gamepad off with the screen.
- Apps don't see the press of a remapped button. To hide it from them, flipx turns on its own accessibility service, listed in Android's accessibility settings; it can't see what is on your screen. A few apps, mostly banking ones, refuse to run while any such service is on. Turning the option off turns the service off too.

### 8. (Optional) Set the screen timeout by hinge state

Turn on **Set the screen timeout** under **Features** and pick a timeout under **When open** and **When closed**, for example 15 seconds closed and 10 minutes open. The choices are the ones Android's own display settings offer. Every flip then changes Android's screen timeout; turning the option off puts back the timeout you had before.

### 9. (Important) Turn off other "launcher mode" toggles

If ES-DE has its **launcher mode** Quick Settings tile enabled, **turn it off**. flipx needs to be the only app holding the HOME role; otherwise ES-DE will re-grab it and you'll lose the routing.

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
HomeRouterActivity (flipx is the HOME role holder)
         │  reads hinge state from SharedPreferences
         ▼  am start -n <target>/.MainActivity via Shizuku (shell uid)
[gaming launcher OR everyday launcher]
```

The auto-switch on flip is the same path — when the UserService catches a transition, it also checks the current foreground app (via `dumpsys window`) and, if you're already sitting on either configured launcher (or in an app you've allowed flips to leave), fires a HOME intent so the new launcher takes over without you needing to press home manually.

Both launchers stay warm in their task stacks across flips — the second time you flip back to one, it resumes instantly instead of cold-starting.

The full reverse-engineering trail (how we figured out the hinge is wired to `KEY_F12` / `KEY_F9` on `/dev/input/event2`) is in [`hinge-findings.md`](./hinge-findings.md).

## Known limitations

**ES-DE renders at 648×720 instead of the full 720×720 panel.** The RG Rotate's Unisoc Android 12 build applies a framework-level letterbox to apps that declare `screenOrientation="userLandscape"` in their manifest (which ES-DE does), reserving 36 pixels of black on each side. This is enforced by the OEM framework overlay; no userspace lever exposed to shell uid overrides it. We tried every documented mechanism (`wm set-ignore-orientation-request`, `policy_control immersive.full=*`, per-app `am compat` overrides, alternative intent routing) — none take effect on this build. Fixing requires root + a Magisk module that patches the framework resources.

## Troubleshooting

**flipx says "Shizuku not running" but I just started it.**
Open Shizuku, confirm it shows "Shizuku is running". If it's stopped, restart it via Wireless Debugging or ADB.

**The flip works but the launcher doesn't auto-switch when I'm on a home screen.**
Check `adb logcat -s FlipxHinge`. You should see, on every flip:
```
fired flipx.HINGE_OPEN; state := open
state := open via receiver
foreground=<pkg> onLauncher=true ...
launched via Shizuku: <component>
```
If `state := ... via receiver` is missing, make sure you installed the latest APK and that the Shizuku daemon was restarted to pick up the new code (in flipx, tap **Status**, then stop and start the watcher).

**I want to use a launcher that doesn't show up in the picker.**
flipx's picker only lists apps that declare `category.HOME`. Apps like ES-DE only declare it when their internal "launcher mode" is enabled — turn that on in ES-DE settings first, then reopen the picker.

**flipx grabbed my home role and now I can't get back to my old launcher.**
Open flipx, change the close-launcher pick to whatever you want, then close the hinge. Or uninstall flipx — Android falls back to the next HOME-declaring app automatically.

**ES-DE reloads every time I flip back to it.**
That shouldn't happen in v0.7+ — both launchers stay warm and resume instantly. If you're seeing reloads, you might be on an older release; pull the latest from the [Releases](https://github.com/jlgrimes/flipx/releases) page.

**Logcat for general diagnostics:**
```
adb logcat -s FlipxHinge
```
Every important transition logs from a single tag.

## Build from source

Requires Android Studio (or just the Android SDK + JDK 17 + Gradle 8.7).

```
git clone https://github.com/jlgrimes/flipx
cd flipx
# Open in Android Studio → Run, OR from CLI:
gradle assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

The release build is signed with the debug keystore for in-place upgrades from dev builds. For distribution beyond personal sideload, generate a dedicated release keystore and replace `signingConfig = signingConfigs.getByName("debug")` in `app/build.gradle.kts`.

## Credits

Reverse engineering by [Jared Grimes](https://github.com/jlgrimes) with Claude. The trail is in [`hinge-findings.md`](./hinge-findings.md) — useful reading if you want to do something similar on a different OEM handheld.

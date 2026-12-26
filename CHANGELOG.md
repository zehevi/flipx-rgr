# Changelog

## 0.9

Installs over 0.8 and keeps your settings.

### New
- **Any app, not only launchers.** Pick any app to open when you flip the hinge, such as a music player when closed. The picker lists launchers and apps separately.
- **Pause switching.** Flip the hinge without changing launchers. Use the switch in the app or the new quick settings tile; hold the tile to open Flipx-rgr.
- **Brightness for open and closed.** Each flip can bring back the brightness you last used in that position. Turn it on under **Features**.
- **Brightness buttons.** Brightness up and down are new actions for the function key and the shoulder buttons.
- **Function key as a hotkey.** Hold it to give the volume buttons, L1, L2, R1 and R2 a second action, also in games. Choose it as the long press of the function key.
- **Back to the previous app.** If the app your function key opens is already in front, the same press now takes you back to the game or app you were in.

### Fixed
- Apps and games no longer get closed while the device sleeps with the hinge closed.
- The screen no longer turns off again right after you open the hinge.
- Holding the function key no longer replaces Flipx-rgr with another home app.
- Leaving an app with Back no longer takes you to the device's own launcher instead of yours.
- Opening the hinge after a long sleep no longer shows the wrong launcher. The app may ask you to exclude it from battery optimization for this.

### Good to know
- The first two fixes work around problems of the device itself. If you'd rather not have them, turn off **Fix sleep problems** under **Features**.
- With the function key turned on, Flipx-rgr now uses its accessibility service, which can't see your screen. A few apps, mostly banking ones, refuse to run while any such service is on.

## 0.8

The first release of Flipx-rgr, a fork of [flipx](https://github.com/jlgrimes/flipx) for the Anbernic RG Rotate.

**Coming from the original flipx?** Uninstall it first. Android can't update one to the other, so you'll need to set up your launchers again.

### New
- **Leave apps when flipping.** A flip can now take you to your launcher from inside other apps too. You choose which games and apps to stay in, and common emulators are already on that list.
- **Function key actions.** Choose what a short press does with the hinge open and closed, and what a long press does: open an app, control your music or go to your launcher.
- **Shoulder buttons as media keys.** L1, L2, R1 and R2 can each run an action while the hinge is closed. They stay normal buttons with the hinge open and in your games.
- **Jump 10 seconds.** Skip forward or back in music, podcast and video apps that support it.
- **Screen timeout by hinge position.** For example, 15 seconds closed and 10 minutes open.
- **Guided Shizuku setup.** The app downloads Shizuku-Next for you and walks you through the rest.
- **Clearer settings.** Options are grouped by hinge open and closed, and if something needs fixing, the app tells you what and gives you a button for it.

### Fixed
- Flipping the hinge no longer pulls you out of an app when it shouldn't.
- Waking the device with the hinge closed no longer opens the wrong launcher.
- If you flip the hinge inside an app and then leave it with Back, you now get the right launcher.
- The screen no longer turns back to landscape after you open the hinge.
- Hinge switching starts about 10 seconds sooner after a reboot, and the right launcher opens even if you moved the hinge while the device was off.

### Good to know
- After each reboot, Android asks whether to allow wireless debugging. Tap **Allow**, and hinge switching starts a few seconds later.
- The function key and shoulder button actions only work while the screen is on.

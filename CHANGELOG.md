# Changelog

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

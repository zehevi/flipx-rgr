package com.flipx.hinge;

import com.flipx.hinge.IButtonBlocker;

interface IUserService {
    void destroy() = 16777114;
    void startWatch() = 1;
    void stopWatch() = 2;
    boolean isRunning() = 3;
    String lastEvent() = 4;
    boolean setHomeHolder(String pkg) = 5;
    String currentHomeHolder() = 6;
    void setLaunchers(String openPkg, String closePkg) = 7;

    /**
     * Lock display rotation to landscape on hinge close; free rotation on hinge open.
     * (Open is intentionally NOT forced — let the routed app, e.g. ES-DE, behave normally.)
     * Disabling restores free rotation system-wide.
     */
    void setOrientationLock(boolean enabled) = 8;

    /** Brings a launcher to the front without restarting it. For other apps, use openApp. */
    boolean launchComponent(String componentName) = 9;

    /** Whether a flip also leaves ordinary apps, plus the user's per-app exceptions. See SwitchRules. */
    void setSwitchRules(boolean switchFromApps, in List<String> stay, in List<String> leave) = 10;

    /** Function key actions, each encoded by KeyAction. */
    void setFunctionKey(boolean enabled, String shortOpen, String shortClosed, String longPress) = 11;

    /** Screen timeout per hinge position. Turning it off puts originalMs back. See ScreenTimeouts. */
    void setScreenTimeouts(boolean enabled, int openMs, int closedMs, int originalMs) = 12;

    /** Shoulder button actions while the hinge is closed, each encoded by KeyAction. */
    void setShoulderButtons(boolean enabled, String l1, String l2, String r1, String r2) = 13;

    /** The app's running accessibility service, or null. It hides remapped buttons from apps. */
    void setButtonBlocker(IButtonBlocker blocker) = 14;

    /** Keeps Shizuku able to restart by itself. Called once, when its setup is finished. */
    boolean prepareShizuku() = 15;

    /** Opens an app the way a launcher icon does, so a running app resumes where it was. */
    boolean openApp(String componentName) = 16;

    /** Stops flips from switching launchers. Home stays with the launcher for pausedOpen, which
     *  is ignored when not paused. See Pause. */
    void setPaused(boolean paused, boolean pausedOpen) = 17;

    /** Keeps a separate brightness for each hinge position. The levels, encoded by
     *  BrightnessMemory, only count when this turns it on: after that the daemon's are newer. */
    void rememberBrightness(boolean enabled, String levels) = 18;

    /** What other buttons do while the function key is held, encoded by HotkeyConfig. Only has an
     *  effect while its long press is set to HOTKEY. */
    void setHotkeys(in List<String> actions) = 19;

    /** Works around the device's own bugs while it sleeps closed, and when it's opened from sleep.
     *  See OemHinge and HingeUserService.wakeScreen. */
    void setSleepFixes(boolean enabled) = 20;
}

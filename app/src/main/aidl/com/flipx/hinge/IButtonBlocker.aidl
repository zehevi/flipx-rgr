package com.flipx.hinge;

/** Lets the daemon tell the app's accessibility service what to block. One-way, so neither
 *  side ever waits for the other. */
oneway interface IButtonBlocker {
    /** The shoulder buttons to hide from apps from now on, encoded by ShoulderButton.mask. */
    void block(int mask) = 1;

    /** Whether the function key is down. While it is, hides it from Android's own handler, and
     *  hides the buttons that have a hotkey action. */
    void holdFunctionKey(boolean down) = 2;
}

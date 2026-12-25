package com.flipx.hinge;

/** Lets the daemon tell the app's accessibility service what to block. One-way, so neither
 *  side ever waits for the other. */
oneway interface IButtonBlocker {
    /** The shoulder buttons to hide from apps from now on, encoded by ShoulderButton.mask. */
    void block(int mask) = 1;
}

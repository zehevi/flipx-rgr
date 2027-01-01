package com.flipx.hinge

/**
 * Remembers a flip that couldn't switch launchers because the user stayed in an app.
 *
 * Launchers run as ordinary tasks, so leaving an app with Back reveals whichever launcher
 * was underneath, without a HOME intent for flipx to route. If that's the launcher for the
 * previous hinge state, the switch is still owed and happens then.
 *
 * Not thread-safe; HingeUserService calls it under its lock.
 */
class OwedSwitch {
    var owed = false
        private set

    fun onFlip(switchedNow: Boolean) {
        owed = !switchedNow
    }

    /** Home now follows another position without a flip, because switching was paused or resumed.
     *  Flips made while paused show up here on resuming, so there and back owes nothing. */
    fun onHomeMoved(from: Boolean, to: Boolean) {
        if (from != to) owed = true
    }

    /** Call when [shown] comes to the front. True if it's the wrong launcher and a switch is
     *  owed. The switch stays owed until [settle] or the right launcher appears. */
    fun isDue(shown: String, target: String, other: String): Boolean {
        if (!owed) return false
        if (shown == target) owed = false
        return owed && target.isNotEmpty() && shown == other
    }

    fun settle() {
        owed = false
    }
}

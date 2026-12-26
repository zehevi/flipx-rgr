package com.flipx.hinge

/**
 * Remembers that the function key cost flipx the HOME role, until flipx is seen to have it back.
 *
 * Without this, a role that couldn't be taken back looks the same as one the user gave to
 * another launcher, and flipx would leave it there for good.
 */
class HomeClaim {
    @Volatile var lost = false
        private set

    /** Whether flipx should have the role, given whether it has it now. */
    fun shouldBeHome(isHome: Boolean): Boolean {
        if (isHome) lost = false
        return isHome || lost
    }

    /** Call after a long press, if flipx should have the role. True if it must be taken back. */
    fun isStolen(isHome: Boolean): Boolean {
        lost = !isHome
        return lost
    }
}

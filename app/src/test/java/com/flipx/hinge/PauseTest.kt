package com.flipx.hinge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PauseTest {
    private val open = "com.open.launcher"
    private val close = "com.close.launcher"
    private val game = "com.retroarch.aarch64"

    private val running = Pause()
    private val pausedOpen = Pause(pausedOpen = true)
    private val pausedClosed = Pause(pausedOpen = false)

    /** What the daemon does when the setting changes with the hinge at [hingeOpen]. */
    private fun OwedSwitch.change(from: Pause, to: Pause, hingeOpen: Boolean) =
        onHomeMoved(from.homePosition(hingeOpen), to.homePosition(hingeOpen))

    /** Whether [shown] is the wrong launcher for where Home leads, and a switch is owed. */
    private fun OwedSwitch.isDue(shown: String, pause: Pause, hingeOpen: Boolean): Boolean {
        val homeOpen = pause.homePosition(hingeOpen)
        return isDue(shown, if (homeOpen) open else close, if (homeOpen) close else open)
    }

    @Test fun running_homeFollowsTheHinge() {
        assertFalse(running.active)
        assertTrue(running.homePosition(hingeOpen = true))
        assertFalse(running.homePosition(hingeOpen = false))
    }

    @Test fun paused_homeKeepsThePositionOfPausing() {
        for (hingeOpen in listOf(true, false)) {
            assertEquals(true, pausedOpen.homePosition(hingeOpen))
            assertEquals(false, pausedClosed.homePosition(hingeOpen))
        }
        assertTrue(pausedOpen.active)
        assertTrue(pausedClosed.active)
    }

    @Test fun flipWhilePaused_resumeOnLauncher_isDueAtOnce() {
        val o = OwedSwitch()
        o.change(running, pausedOpen, hingeOpen = true)
        o.change(pausedOpen, running, hingeOpen = false)
        assertTrue(o.isDue(open, running, hingeOpen = false))
    }

    @Test fun flipWhilePaused_resumeInGame_isDueWhenLeavingIt() {
        val o = OwedSwitch()
        o.change(running, pausedOpen, hingeOpen = true)
        o.change(pausedOpen, running, hingeOpen = false)
        assertFalse(o.isDue(game, running, hingeOpen = false))
        assertTrue(o.isDue(open, running, hingeOpen = false))
    }

    @Test fun flipThereAndBackWhilePaused_owesNothing() {
        val o = OwedSwitch()
        o.change(running, pausedOpen, hingeOpen = true)
        o.change(pausedOpen, running, hingeOpen = true)
        assertFalse(o.owed)
        // Not even if the user opened the other launcher on purpose.
        assertFalse(o.isDue(close, running, hingeOpen = true))
    }

    @Test fun rightLauncherOpenedWhilePaused_thenHome_isStillDueOnResume() {
        val o = OwedSwitch()
        o.change(running, pausedOpen, hingeOpen = true)
        // Closed now. The user opens the closed launcher, then Home leads back to the open one.
        assertFalse(o.isDue(close, pausedOpen, hingeOpen = false))
        assertFalse(o.isDue(open, pausedOpen, hingeOpen = false))
        o.change(pausedOpen, running, hingeOpen = false)
        assertTrue(o.isDue(open, running, hingeOpen = false))
    }

    @Test fun switchOwedBeforePausing_isStillOwedAfterwards() {
        val o = OwedSwitch()
        o.onFlip(switchedNow = false) // closed, in a game started from the open launcher
        o.change(running, pausedClosed, hingeOpen = false)
        o.change(pausedClosed, running, hingeOpen = false)
        assertTrue(o.isDue(open, running, hingeOpen = false))
    }

    @Test fun switchOwedBeforePausing_isSettledByHomeWhilePaused() {
        val o = OwedSwitch()
        o.onFlip(switchedNow = false)
        o.change(running, pausedClosed, hingeOpen = false)
        assertFalse(o.isDue(close, pausedClosed, hingeOpen = false))
        o.change(pausedClosed, running, hingeOpen = false)
        assertFalse(o.owed)
    }

    @Test fun pausedAgainElsewhereBeforeTheDaemonHeard_isDueOnResume() {
        val o = OwedSwitch()
        o.change(pausedOpen, pausedClosed, hingeOpen = false)
        o.change(pausedClosed, running, hingeOpen = false)
        assertTrue(o.isDue(open, running, hingeOpen = false))
    }
}

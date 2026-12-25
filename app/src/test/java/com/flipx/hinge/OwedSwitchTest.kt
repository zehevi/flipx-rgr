package com.flipx.hinge

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OwedSwitchTest {
    private val open = "com.open.launcher"
    private val close = "com.close.launcher"
    private val game = "com.retroarch.aarch64"

    @Test fun flipInGame_thenBackToOldLauncher_isDueOnce() {
        val o = OwedSwitch()
        o.onFlip(switchedNow = false) // now closed
        assertFalse(o.isDue(game, target = close, other = open))
        assertTrue(o.isDue(open, target = close, other = open))
        o.settle()
        assertFalse(o.isDue(open, target = close, other = open))
    }

    @Test fun staysOwedUntilSettled() {
        val o = OwedSwitch()
        o.onFlip(switchedNow = false)
        assertTrue(o.isDue(open, close, open))
        assertTrue(o.isDue(open, close, open))
    }

    @Test fun homePressReachesRightLauncher_clearsIt() {
        val o = OwedSwitch()
        o.onFlip(switchedNow = false)
        assertFalse(o.isDue(close, target = close, other = open))
        // Opening the other launcher on purpose afterwards must not bounce.
        assertFalse(o.isDue(open, target = close, other = open))
    }

    @Test fun flipBackInGame_oldLauncherIsRightAgain() {
        val o = OwedSwitch()
        o.onFlip(switchedNow = false) // closed
        o.onFlip(switchedNow = false) // open again
        assertFalse(o.isDue(open, target = open, other = close))
        assertFalse(o.owed)
    }

    @Test fun nothingOwedWithoutASkippedFlip() {
        val o = OwedSwitch()
        assertFalse(o.isDue(open, close, open))
        o.onFlip(switchedNow = true)
        assertFalse(o.isDue(open, close, open))
    }

    @Test fun unsetOrIdenticalLaunchersNeverBounce() {
        val o = OwedSwitch()
        o.onFlip(switchedNow = false)
        assertFalse(o.isDue(open, target = "", other = open))
        assertFalse(o.isDue(open, target = open, other = open))
    }
}

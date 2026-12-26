package com.flipx.hinge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OemHingeTest {
    private val hinge = OemHinge.parse("1")!!

    @Test fun mutedOnlyWhileClosedWithTheScreenOff() {
        assertNull(hinge.wanted(enabled = true, hingeOpen = true, screenOn = true))
        assertNull(hinge.wanted(enabled = true, hingeOpen = true, screenOn = false))
        assertNull(hinge.wanted(enabled = true, hingeOpen = false, screenOn = true))
        assertEquals("2", hinge.wanted(enabled = true, hingeOpen = false, screenOn = false))
    }

    @Test fun backOnWhenTheScreenOrTheHingeWakesIt() {
        hinge.written("2", 0)
        assertNull(hinge.wanted(enabled = true, hingeOpen = false, screenOn = false))
        assertEquals("1", hinge.wanted(enabled = true, hingeOpen = false, screenOn = true))
        assertEquals("1", hinge.wanted(enabled = true, hingeOpen = true, screenOn = false))
    }

    @Test fun turnedOffItNeverMutes() {
        assertNull(hinge.wanted(enabled = false, hingeOpen = false, screenOn = false))
    }

    @Test fun turningItOffUndoesTheMuting() {
        hinge.written("2", 0)
        assertEquals("1", hinge.wanted(enabled = false, hingeOpen = false, screenOn = false))
    }

    @Test fun failedWriteIsTriedAgain() {
        assertEquals("2", hinge.wanted(enabled = true, hingeOpen = false, screenOn = false))
        assertEquals("2", hinge.wanted(enabled = true, hingeOpen = false, screenOn = false))
    }

    @Test fun openingWhileMutedWasMissed() {
        hinge.written("2", 0)
        hinge.written("1", 5000)
        assertTrue(hinge.missedOpening(5000))
        assertFalse("only once", hinge.missedOpening(5001))
    }

    @Test fun openingJustAfterTheScreenCameOnMayHaveBeenMissed() {
        hinge.written("2", 0)
        hinge.written("1", 5000)
        assertTrue(hinge.missedOpening(5400))
    }

    @Test fun laterOpeningWasNotMissed() {
        assertFalse(hinge.missedOpening(1000))
        hinge.written("2", 0)
        hinge.written("1", 5000)
        assertFalse(hinge.missedOpening(60_000))
    }

    @Test fun valueLeftByAnEarlierDaemonIsUndone() {
        val left = OemHinge.parse("2\n")!!
        assertEquals("1", left.wanted(enabled = true, hingeOpen = true, screenOn = true))
        left.written("1", 5000)
        assertFalse(left.missedOpening(5000))
        left.written("2", 6000)
        left.written("1", 7000)
        assertTrue("missed under this daemon", left.missedOpening(7000))
    }

    @Test fun handlingThatIsOffAnywayIsLeftAlone() {
        for (value in listOf("0", "null", "", null)) assertNull(OemHinge.parse(value))
    }
}

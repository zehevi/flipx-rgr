package com.flipx.hinge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HingeKeysTest {
    private fun closed() = HingeKeys().apply { reset(open = false) }

    @Test fun flipsWhileAwakeCount() {
        val h = closed()
        assertTrue(h.onReleased(screenWasOff = false))
        assertTrue(h.isOpen)
        assertTrue(h.onPressed())
        assertFalse(h.isOpen)
    }

    @Test fun suspendAndResumeWhileClosedChangeNothing() {
        val h = closed()
        repeat(3) {
            assertFalse(h.onReleased(screenWasOff = true))
            assertFalse(h.onPressed())
        }
        assertFalse(h.isOpen)
        assertFalse(h.stuck)
    }

    /** The recorded bug: resume, aborted suspend, then the power button turns the screen on. */
    @Test fun powerButtonWakeAfterAbortedSuspend_staysClosed() {
        val h = closed()
        h.onReleased(screenWasOff = true)
        h.onPressed()
        assertFalse(h.onReleased(screenWasOff = true))
        assertFalse(h.isOpen)
        assertTrue(h.stuck)
    }

    @Test fun openingWhileStuckIsSeenThroughTheSensor() {
        val h = closed()
        h.onReleased(screenWasOff = true)
        assertTrue(h.onMoved())
        assertTrue(h.isOpen)
        assertFalse(h.onMoved())
        assertTrue(h.onPressed())
    }

    @Test fun sensorIsIgnoredWhenKeyEventsWork() {
        assertFalse(closed().onMoved())
    }

    @Test fun openingFromSleepUsesTheWakeKey() {
        val h = closed()
        h.onReleased(screenWasOff = true)
        assertTrue(h.onWakeKey())
        assertTrue(h.isOpen)
        assertFalse(h.stuck)
    }

    @Test fun closingWhileAsleepCounts() {
        val h = HingeKeys().apply { reset(open = true) }
        assertTrue(h.onPressed())
    }

    @Test fun screenTimes_judgeTheMomentOfTheEvent() {
        val on = ScreenTimes(awake = true, lastWake = 2000, lastSleep = 1000)
        assertFalse(on.wasOff(900))
        assertTrue(on.wasOff(1990)) // read after the wake, but happened before it
        assertFalse(on.wasOff(2000))
        val off = ScreenTimes(awake = false, lastWake = 1000, lastSleep = 2000)
        assertFalse(off.wasOff(1500))
        assertTrue(off.wasOff(2500))
        assertFalse(ScreenTimes(awake = true, lastWake = 0, lastSleep = 0).wasOff(500)) // since boot
    }

    @Test fun parsesDeviceOutput() {
        assertEquals(RawKey(20011234, 0x58, 1), RawKey.parse("[   20011.234567] 0001 0058 00000001"))
        assertNull(RawKey.parse("[   20011.234567] 0000 0000 00000000"))
        assertNull(RawKey.parse("could not get driver version"))
        assertEquals(
            ScreenTimes(true, 19995647, 19983471),
            ScreenTimes.parse(
                "  mWakefulness=Awake\n  mWakefulnessChanging=false\n" +
                    "  mLastWakeTime=19995647 (189114 ms ago)\n  mLastSleepTime=19983471 (201290 ms ago)\n"
            )
        )
        assertNull(ScreenTimes.parse("Can't find service: power"))
        assertEquals(
            149L,
            HingeKeys.sensorCount(
                "           CPU0       CPU1       CPU2\n" +
                    " 83:          9          9          9  32020000.gpio  14 Edge      OTHER\n" +
                    " 84:        147          2          0  32020000.gpio  15 Edge      GPIO KEY HALL\n"
            )
        )
        assertNull(HingeKeys.sensorCount("nothing here"))
    }
}

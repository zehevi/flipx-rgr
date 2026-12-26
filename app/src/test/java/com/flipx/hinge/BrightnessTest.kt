package com.flipx.hinge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BrightnessTest {
    @Test fun stepsGoAllTheWayUpAndDown() {
        val up = generateSequence(0) { Brightness.step(it, up = true) }.toList()
        assertEquals(255, up.last())
        val down = generateSequence(255) { Brightness.step(it, up = false) }.toList()
        assertEquals(up.drop(1), down.reversed())
    }

    @Test fun stepsStartFromAnyLevel() {
        assertEquals(125, Brightness.step(98, up = true))
        assertEquals(92, Brightness.step(98, up = false))
        assertNull(Brightness.step(0, up = false))
    }

    @Test fun bothPositionsStartAtTheCurrentLevel() {
        val on = BrightnessMemory().moved(toOpen = false, current = 98)
        assertNull(on.level(open = false))
        val opened = on.moved(toOpen = true, current = 98)
        assertNull(opened.level(open = true)) // nothing to restore, so 98 stays
        assertEquals(98, opened.level(open = false))
    }

    @Test fun eachPositionGetsItsLastLevelBack() {
        var m = BrightnessMemory().moved(toOpen = false, current = 98)
        m = m.moved(toOpen = true, current = 20) // dimmed to 20 while closed
        m = m.moved(toOpen = false, current = 200) // raised to 200 while open
        assertEquals(20, m.level(open = false))
        m = m.moved(toOpen = true, current = 30)
        assertEquals(200, m.level(open = true))
        assertEquals(30, m.level(open = false))
    }

    @Test fun flipsMissedWhileNotRunningDoNotMixUpTheLevels() {
        // Saved while open, then the device was closed while switched off.
        val m = BrightnessMemory(open = 200, closed = 20, shownOpen = true)
        val closed = m.moved(toOpen = false, current = 180)
        assertEquals(180, closed.level(open = true))
        assertEquals(20, closed.level(open = false))
    }

    @Test fun reportingTheSamePositionAgainChangesNothingOnScreen() {
        val m = BrightnessMemory(open = 200, closed = 20, shownOpen = true)
        assertEquals(150, m.moved(toOpen = true, current = 150).level(open = true))
    }

    @Test fun survivesEncoding() {
        for (m in listOf(
            BrightnessMemory(), BrightnessMemory(200, 20, true),
            BrightnessMemory(null, 0, false), BrightnessMemory(shownOpen = true),
        )) assertEquals(m, BrightnessMemory.parse(m.encode()))
        for (bad in listOf(null, "", "nonsense", ",,", "999,-1,maybe")) {
            assertEquals(BrightnessMemory(), BrightnessMemory.parse(bad))
        }
    }
}

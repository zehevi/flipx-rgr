package com.flipx.hinge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenTimeoutsTest {
    @Test fun eachHingePositionHasItsOwnTimeout() {
        val t = ScreenTimeouts(enabled = true, openMs = 600_000, closedMs = 15_000)
        assertEquals(600_000, t.forHinge(open = true))
        assertEquals(15_000, t.forHinge(open = false))
    }

    @Test fun turningOnFirstTime_keepsTheCurrentTimeout() {
        assertEquals(ScreenTimeouts(true, 30_000, 30_000, 30_000), ScreenTimeouts().turnedOn(30_000))
    }

    @Test fun turningOnAgain_keepsChoicesAndRemembersTheNewOriginal() {
        val off = ScreenTimeouts(false, openMs = 600_000, closedMs = 15_000, originalMs = 30_000)
        assertEquals(ScreenTimeouts(true, 600_000, 15_000, 60_000), off.turnedOn(60_000))
    }

    @Test fun choicesComeFromMatchingLists() {
        assertEquals(
            listOf(TimeoutChoice(15_000, "15 seconds"), TimeoutChoice(60_000, "1 minute")),
            TimeoutChoices.pair(listOf("15000", "60000"), listOf("15 seconds", "1 minute"))
        )
        assertTrue(TimeoutChoices.pair(listOf("15000"), emptyList()).isEmpty())
    }

    @Test fun labels() {
        assertEquals(
            listOf("15 seconds", "30 seconds", "1 minute", "2 minutes", "5 minutes", "10 minutes", "30 minutes"),
            TimeoutChoices.STOCK.map { it.label }
        )
        assertEquals("quinze", TimeoutChoices.label(listOf(TimeoutChoice(15_000, "quinze")), 15_000))
        assertEquals("45 seconds", TimeoutChoices.label(TimeoutChoices.STOCK, 45_000))
    }
}

package com.flipx.hinge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShoulderButtonsTest {
    private val presses = ShoulderPresses()

    @Test fun eachButtonIsRecognizedOncePerPress() {
        for ((code, button) in listOf(
            "0136" to ShoulderButton.L1, "0137" to ShoulderButton.R1,
            "0138" to ShoulderButton.L2, "0139" to ShoulderButton.R2,
        )) repeat(2) {
            assertEquals(button, presses.onLine("0001 $code 00000001"))
            assertNull(presses.onLine("0001 $code 00000000"))
        }
    }

    @Test fun analogTriggerCountsOnceUntilReleased() {
        assertNull(presses.onLine("0003 0002 00000400"))
        assertEquals(ShoulderButton.L2, presses.onLine("0003 0002 00002100"))
        assertNull(presses.onLine("0003 0002 00001f00")) // wobbles around the threshold
        assertNull(presses.onLine("0003 0002 00004000"))
        assertNull(presses.onLine("0003 0002 00000000"))
        assertEquals(ShoulderButton.L2, presses.onLine("0003 0002 00004000"))
    }

    @Test fun keyAndAxisTogetherAreOnePress() {
        assertEquals(ShoulderButton.R2, presses.onLine("0003 0005 00004000"))
        assertNull(presses.onLine("0001 0139 00000001"))
        assertNull(presses.onLine("0003 0005 00000000"))
        assertNull(presses.onLine("0001 0139 00000000"))
        assertEquals(ShoulderButton.R2, presses.onLine("0001 0139 00000001"))
    }

    @Test fun otherInputIsIgnored() {
        for (line in listOf(
            "0003 0000 00004000", "0003 0001 ffffc000", "0001 0130 00000001",
            "0001 0044 00000001", "0000 0000 00000000", "", "could not get driver version",
        )) assertNull(presses.onLine(line))
    }

    @Test fun configMapsEveryButton() {
        val stop = KeyAction(KeyAction.Type.STOP)
        for (b in ShoulderButton.values()) {
            val changed = ShoulderConfig().with(b, stop)
            for (other in ShoulderButton.values()) {
                assertEquals(if (other == b) stop else ShoulderConfig().action(other), changed.action(other))
            }
        }
    }

    @Test fun onlyRemappedButtonsAreActive() {
        val config = ShoulderConfig(enabled = true)
        val rules = SwitchRules(stay = setOf("a.game"))
        val remapped = setOf(ShoulderButton.L1, ShoulderButton.R1)
        assertEquals(remapped, config.active(hingeOpen = false, "a.player", rules))
        val none = emptySet<ShoulderButton>()
        assertEquals(none, config.active(hingeOpen = true, "a.player", rules))
        assertEquals(none, config.active(hingeOpen = false, "a.game", rules))
        assertEquals(none, config.active(hingeOpen = false, null, rules))
        assertEquals(none, config.copy(enabled = false).active(hingeOpen = false, "a.player", rules))
    }

    @Test fun maskKeepsTheButtons() {
        for (mask in 0..15) assertEquals(mask, ShoulderButton.mask(ShoulderButton.fromMask(mask)))
    }

    @Test fun releaseFollowsItsPress() {
        val blocker = BlockedPresses<ShoulderButton>()
        blocker.blocked = setOf(ShoulderButton.L1)
        assertTrue(blocker.onKey(ShoulderButton.L1, down = true))
        assertFalse(blocker.onKey(ShoulderButton.R1, down = true))
        blocker.blocked = setOf(ShoulderButton.R1)
        assertTrue(blocker.onKey(ShoulderButton.L1, down = false))
        assertFalse(blocker.onKey(ShoulderButton.R1, down = false))
    }

    @Test fun missedReleaseDoesNotBlockTheNextPress() {
        val blocker = BlockedPresses<ShoulderButton>()
        blocker.blocked = setOf(ShoulderButton.L1)
        assertTrue(blocker.onKey(ShoulderButton.L1, down = true))
        blocker.blocked = emptySet()
        assertFalse(blocker.onKey(ShoulderButton.L1, down = true))
        assertFalse(blocker.onKey(ShoulderButton.L1, down = false))
    }

    @Test fun accessibilityListKeepsOtherServices() {
        val ours = AccessibilityList.BLOCKER
        assertEquals(ours, AccessibilityList.change("null", enable = true))
        assertEquals("a/.B:$ours", AccessibilityList.change("a/.B", enable = true))
        assertNull(AccessibilityList.change("a/.B:$ours", enable = true))
        assertNull(AccessibilityList.change("com.flipx.hinge/.ButtonBlocker", enable = true))
        assertEquals("a/.B:c/.D", AccessibilityList.change("a/.B:$ours:c/.D", enable = false))
        assertEquals("", AccessibilityList.change(ours, enable = false))
        assertNull(AccessibilityList.change("null", enable = false))
    }
}

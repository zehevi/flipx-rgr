package com.flipx.hinge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShizukuSetupTest {
    private val nothing = ShizukuSetupState(
        installed = false, isNext = false, usbDebugging = false,
        startsOnBoot = false, settingsSkipped = false, running = false, allowed = false,
    )
    private val next = nothing.copy(installed = true, isNext = true)

    @Test fun stepsFollowInOrder() {
        assertEquals(ShizukuStep.INSTALL, nothing.next)
        assertEquals(ShizukuStep.USB_DEBUGGING, next.next)
        assertEquals(ShizukuStep.SETTINGS, next.copy(usbDebugging = true).next)
        assertEquals(ShizukuStep.START, next.copy(usbDebugging = true, settingsSkipped = true).next)
        val running = next.copy(settingsSkipped = true, running = true)
        assertEquals(ShizukuStep.ALLOW, running.next)
        assertNull(running.copy(allowed = true).next)
    }

    @Test fun otherShizukuVersionsSkipTheSettingsFile() {
        val original = nothing.copy(installed = true, usbDebugging = true)
        assertEquals(ShizukuStep.START, original.next)
    }

    @Test fun settingsAreStillOfferedIfShizukuWasStartedFirst() {
        assertEquals(ShizukuStep.SETTINGS, next.copy(running = true, allowed = true).next)
    }

    @Test fun startingOnBootShowsTheSettingsWereLoaded() {
        assertEquals(ShizukuStep.START, next.copy(usbDebugging = true, startsOnBoot = true).next)
    }

    @Test fun existingInstallsKeepTheirSettings() {
        val existing = next.copy(usbDebugging = true, settingsSkipped = true)
        assertEquals(ShizukuStep.START, existing.next)
    }
}

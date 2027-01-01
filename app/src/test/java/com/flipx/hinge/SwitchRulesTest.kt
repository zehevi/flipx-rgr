package com.flipx.hinge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SwitchRulesTest {
    private val launchers = setOf("com.open.launcher", "com.close.launcher", "com.flipx.hinge")
    private val on = SwitchRules(switchFromApps = true)

    @Test fun launcherInFront_alwaysSwitches() {
        for (l in launchers) {
            assertTrue(SwitchRules().shouldSwitch(l, launchers))
            assertTrue(on.shouldSwitch(l, launchers))
        }
        // Even if the user marked it before making it a launcher.
        assertTrue(on.copy(stay = launchers).shouldSwitch("com.open.launcher", launchers))
    }

    @Test fun emulatorPickedAsTarget_stillSwitches() {
        val targets = launchers + "org.ppsspp.ppsspp"
        assertTrue(SwitchRules().shouldSwitch("org.ppsspp.ppsspp", targets))
        assertTrue(on.shouldSwitch("org.ppsspp.ppsspp", targets))
    }

    @Test fun featureOff_staysInEveryApp() {
        assertFalse(SwitchRules().shouldSwitch("com.spotify.music", launchers))
        assertFalse(SwitchRules().shouldSwitch("com.retroarch.aarch64", launchers))
    }

    @Test fun featureOn_leavesOrdinaryAppsButNotEmulators() {
        assertTrue(on.shouldSwitch("com.spotify.music", launchers))
        assertFalse(on.shouldSwitch("com.retroarch.aarch64", launchers))
        assertFalse(on.shouldSwitch("com.explusalpha.GbaEmu", launchers))
    }

    @Test fun userChoicesOverrideDefaults() {
        assertFalse(on.copy(stay = setOf("com.spotify.music")).shouldSwitch("com.spotify.music", launchers))
        assertTrue(on.copy(leave = setOf("com.limelight")).shouldSwitch("com.limelight", launchers))
    }

    @Test fun systemPromptsAreLeftAlone() {
        assertFalse(on.shouldSwitch("com.android.systemui", launchers))
        assertFalse(on.shouldSwitch("com.google.android.permissioncontroller", launchers))
    }

    @Test fun withMarks_storesOnlyNonDefaultChoices() {
        val shown = setOf("com.spotify.music", "com.android.chrome", "com.limelight", "org.ppsspp.ppsspp")
        val r = on.withMarks(shown, marked = setOf("com.spotify.music", "org.ppsspp.ppsspp"))
        assertEquals(setOf("com.spotify.music"), r.stay)
        assertEquals(setOf("com.limelight"), r.leave)
        assertTrue(r.switchFromApps)
        // Marking back to the defaults clears the overrides.
        val back = r.withMarks(shown, marked = setOf("com.limelight", "org.ppsspp.ppsspp"))
        assertEquals(on, back)
    }

    @Test fun withMarks_keepsChoicesForAppsNotShown() {
        val r = on.copy(stay = setOf("com.gone.app")).withMarks(setOf("com.android.chrome"), emptySet())
        assertEquals(setOf("com.gone.app"), r.stay)
    }
}

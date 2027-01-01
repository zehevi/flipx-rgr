package com.flipx.hinge

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The event sequences are the ones an RG Rotate logged. */
class UncoveredLauncherTest {
    private val stock = "com.ylm.launcher/.activity.Launcher"
    private val picked = "com.k2.consolelauncher/.MainActivity"
    private val game = "com.retroarch.aarch64/com.retroarch.browser.retroactivity.RetroActivityFuture"
    private val targets = setOf("com.k2.consolelauncher", "es.atrapandocucarachas.daplauncher")

    private val launcher = UncoveredLauncher().apply { startWith(picked) }

    private fun resumed(activity: String, reason: String) = launcher.onResumed(activity, reason, targets)
    private fun toFront(activity: String): Boolean =
        resumed(activity, "bringingFoundTaskToFront") or resumed(activity, TOP)

    @Test fun backFromAnApp_uncoversTheStockLauncher() {
        assertFalse(toFront(game))
        assertTrue(resumed(stock, TOP))
    }

    @Test fun uncovered_withItsProcessKilledBefore() {
        toFront(game)
        assertTrue(resumed(stock, COLD))
    }

    @Test fun openedByTheUser_isLeftAlone() {
        assertFalse(toFront(stock))
        assertFalse(resumed(stock, COLD))
    }

    @Test fun openedForTheFirstTime_isLeftAlone() {
        launcher.onCreated(stock)
        assertFalse(resumed(stock, COLD))
    }

    @Test fun openedFromItsOwnLayer_isLeftAlone() {
        assertFalse(resumed(stock, "positionChildAt"))
    }

    @Test fun backToALauncherTheUserOpened_isLeftAlone() {
        toFront(stock)
        toFront(game)
        assertFalse(resumed(stock, TOP))
    }

    @Test fun homeEndsWhatTheUserOpened() {
        toFront(stock)
        toFront(picked)
        toFront(game)
        assertTrue(resumed(stock, TOP))
    }

    @Test fun screenOffAndOn_isLeftAlone() {
        toFront(game)
        resumed(stock, TOP)
        assertFalse(resumed(stock, TOP))
    }

    @Test fun inFrontWhenTheDaemonStarts_isLeftAlone() {
        launcher.startWith(stock)
        assertFalse(resumed(stock, TOP))
        toFront(game)
        assertFalse(resumed(stock, TOP))
    }

    @Test fun anotherScreenOfTheSameApp_doesNotCount() {
        toFront("com.android.launcher3/com.android.quickstep.RecentsActivity")
        toFront(game)
        assertTrue(resumed("com.android.launcher3/.uioverrides.QuickstepLauncher", TOP))
    }

    @Test fun pickedLauncher_isNeverUnasked() {
        toFront(game)
        assertFalse(resumed(picked, TOP))
        assertFalse(resumed("es.atrapandocucarachas.daplauncher/.MainActivity", COLD))
    }

    private companion object {
        const val TOP = "resumeTopActivityInnerLocked"
        const val COLD = "minimalResumeActivityLocked"
    }
}

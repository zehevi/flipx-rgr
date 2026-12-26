package com.flipx.hinge

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeClaimTest {
    private val claim = HomeClaim()

    @Test fun otherLauncherChosenByUser_isLeftAlone() {
        assertFalse(claim.shouldBeHome(isHome = false))
    }

    @Test fun roleKeptAfterLongPress_nothingToTakeBack() {
        assertTrue(claim.shouldBeHome(isHome = true))
        assertFalse(claim.isStolen(isHome = true))
        assertFalse(claim.lost)
    }

    @Test fun roleNotTakenBack_nextPressStillClaimsIt() {
        assertTrue(claim.isStolen(isHome = false))
        assertTrue(claim.shouldBeHome(isHome = false))
    }

    @Test fun roleOverwrittenLate_isTakenBackAgain() {
        assertFalse(claim.isStolen(isHome = true))
        assertTrue(claim.isStolen(isHome = false))
    }

    @Test fun onceFlipxIsHomeAgain_laterChoicesCount() {
        claim.isStolen(isHome = false)
        assertTrue(claim.shouldBeHome(isHome = true))
        assertFalse(claim.shouldBeHome(isHome = false))
    }
}

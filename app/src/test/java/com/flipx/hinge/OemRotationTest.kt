package com.flipx.hinge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OemRotationTest {
    @Test fun staleOverrideIsCorrected() {
        assertEquals(3, OemRotation.correction("2", hingeOpen = true))
        assertEquals(2, OemRotation.correction("3\n", hingeOpen = false))
    }

    @Test fun rightOverrideIsLeftAlone() {
        assertNull(OemRotation.correction("3", hingeOpen = true))
        assertNull(OemRotation.correction("2", hingeOpen = false))
    }

    @Test fun unusedOverrideStaysUnused() {
        for (value in listOf("0", "1", "null", "", null)) {
            assertNull(OemRotation.correction(value, hingeOpen = true))
        }
    }
}

package com.flipx.hinge

import org.junit.Assert.assertEquals
import org.junit.Test

class KeyActionTest {
    @Test fun everyActionSurvivesEncoding() {
        for (t in KeyAction.Type.values()) {
            val a = KeyAction(t, if (t == KeyAction.Type.APP) "com.spotify.music" else "")
            assertEquals(a, KeyAction.parse(a.encode(), KeyAction.NONE))
        }
    }

    @Test fun badTextFallsBackToDefault() {
        for (bad in listOf(null, "", "nonsense", "app", "app:")) {
            assertEquals(KeyAction.HOME, KeyAction.parse(bad, KeyAction.HOME))
        }
    }

    @Test fun shortPressDependsOnHinge() {
        val c = FunctionKeyConfig(
            shortOpen = KeyAction(KeyAction.Type.APP, "com.retroarch"),
            shortClosed = KeyAction(KeyAction.Type.PLAY_PAUSE),
        )
        assertEquals("com.retroarch", c.short(hingeOpen = true).pkg)
        assertEquals(KeyAction.Type.PLAY_PAUSE, c.short(hingeOpen = false).type)
    }
}

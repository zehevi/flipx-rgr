package com.flipx.hinge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HotkeysTest {
    @Test fun survivesSendingToTheDaemon() {
        val config = HotkeyConfig()
            .with(ComboButton.L2, KeyAction(KeyAction.Type.APP, "a.player"))
            .with(ComboButton.R1, KeyAction.NONE)
        val sent = HotkeyConfig.parse(config.encode())
        for (b in ComboButton.values()) assertEquals(config.action(b), sent.action(b))
        assertEquals(config.used, sent.used)
    }

    @Test fun startsWithBrightnessOnVolumeAndL1R1() {
        val config = HotkeyConfig()
        assertEquals(KeyAction.Type.BRIGHTER, config.action(ComboButton.VOLUME_UP).type)
        assertEquals(KeyAction.Type.DIMMER, config.action(ComboButton.VOLUME_DOWN).type)
        assertEquals(
            setOf(ComboButton.L1, ComboButton.R1, ComboButton.VOLUME_UP, ComboButton.VOLUME_DOWN), config.used
        )
    }

    @Test fun onlyALongPressMakesTheKeyAHotkey() {
        val hotkey = FunctionKeyConfig(enabled = true, long = KeyAction(KeyAction.Type.HOTKEY))
        assertTrue(hotkey.isHotkey)
        assertFalse(hotkey.copy(enabled = false).isHotkey)
        assertFalse(hotkey.copy(long = KeyAction.HOME).isHotkey)
    }

    @Test fun badActionsLeaveTheButtonsAlone() {
        assertEquals(emptySet<ComboButton>(), HotkeyConfig.parse(null).used)
        assertEquals(setOf(ComboButton.L2), HotkeyConfig.parse(listOf("?", "stop")).used)
    }

    @Test fun everyShoulderButtonHasACombo() {
        for (b in ShoulderButton.values()) assertEquals(b, ComboButton.of(b).shoulder)
    }
}

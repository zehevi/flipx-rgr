package com.flipx.hinge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

/** Uses the real clock, with presses well away from the 600 ms of a long press. */
class FunctionKeyWatcherTest {
    private val done = CopyOnWriteArrayList<String>()
    private var canBlock = true
    private val watcher = FunctionKeyWatcher(object : FunctionKeyWatcher.Host {
        override fun isFlipxHome() = true
        override fun reclaimHome() { done += "reclaim" }
        override fun blockKey(down: Boolean) = canBlock
        override fun onShortPress() { done += "short" }
        override fun onLongPress() { done += "long" }
    }).apply { enabled = true }

    private fun down() = watcher.onLine("0001 0044 00000001")
    private fun up() = watcher.onLine("0001 0044 00000000")
    private fun press() = watcher.onButton { done += "combo" }
    private fun settle() = Thread.sleep(150)

    @Test fun asOrdinaryKey_longPressRunsWhileHeld() {
        down()
        assertFalse(press())
        Thread.sleep(900)
        assertEquals(listOf("long"), done)
        up(); settle()
        assertEquals(listOf("long"), done)
    }

    @Test fun asHotkey_holdingAloneDoesNothing() {
        watcher.isHotkey = true
        down()
        Thread.sleep(900)
        up(); settle()
        assertEquals(emptyList<String>(), done)
    }

    @Test fun asHotkey_shortPressStillWorks() {
        watcher.isHotkey = true
        down(); up(); settle()
        assertEquals(listOf("short"), done)
        assertFalse(press())
    }

    @Test fun aCombinationReplacesTheShortPress() {
        watcher.isHotkey = true
        down()
        assertTrue(press())
        up(); settle()
        assertEquals(listOf("combo"), done)
        down(); up(); settle() // and only that one
        assertEquals(listOf("combo", "short"), done)
    }

    @Test fun severalCombinationsInOneHold() {
        watcher.isHotkey = true
        down()
        Thread.sleep(700)
        assertTrue(press())
        assertTrue(press())
        up(); settle()
        assertEquals(listOf("combo", "combo"), done)
    }

    @Test fun pressingBothAtOnceIsACombinationToo() {
        watcher.isHotkey = true
        assertFalse(press())
        down(); up(); settle()
        assertEquals(listOf("combo"), done)
    }

    @Test fun anEarlierPressIsNotPartOfACombination() {
        watcher.isHotkey = true
        assertFalse(press())
        Thread.sleep(200)
        down(); up(); settle()
        assertEquals(listOf("short"), done)
    }

    /** The OEM opens its launcher then, and something has to replace that. */
    @Test fun withoutBlocking_theHotkeyIsAnOrdinaryLongPress() {
        watcher.isHotkey = true
        canBlock = false
        down()
        assertFalse(press())
        Thread.sleep(1200)
        assertEquals(listOf("long"), done)
        up()
    }
}

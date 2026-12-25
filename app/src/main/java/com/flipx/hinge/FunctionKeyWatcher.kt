package com.flipx.hinge

import android.util.Log
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Watches the RG Rotate's function key (KEY_F10 on the gamepad device) for the daemon.
 *
 * The OEM key handler can't be blocked. A short press only sends a broadcast, but a press
 * held for ~400 ms gives the HOME role to a stock launcher and opens it. So a long press
 * waits for that to happen, takes the role back for flipx, then runs the user's action.
 */
class FunctionKeyWatcher(private val host: Host) {

    interface Host {
        fun isFlipxHome(): Boolean
        fun reclaimHome()
        fun onShortPress()
        fun onLongPress()
    }

    @Volatile var enabled = false

    // Everything below is only touched on this single thread, in key order.
    private val keys = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "flipx-function-key").apply { isDaemon = true }
    }
    private var pressId = 0
    private var isDown = false
    private var wasHome = false
    private var longDone = false

    /** Takes every line from [JoypadReader]. */
    fun onLine(line: String) {
        if (!enabled || !line.startsWith(F10_PREFIX)) return
        val at = System.nanoTime()
        when (line.substring(F10_PREFIX.length).trim().toLongOrNull(16)) {
            1L -> keys.execute { guarded { onDown(at) } }
            0L -> keys.execute { guarded { onUp(at) } }
        }
    }

    private var downAt = 0L

    private fun onDown(at: Long) {
        downAt = at
        isDown = true
        longDone = false
        wasHome = host.isFlipxHome()
        val id = ++pressId
        keys.schedule({ guarded { if (isDown && id == pressId) longPress() } },
            LONG_PRESS_MS, TimeUnit.MILLISECONDS)
    }

    private fun onUp(at: Long) {
        if (!isDown) return
        isDown = false
        val heldMs = TimeUnit.NANOSECONDS.toMillis(at - downAt)
        when {
            longDone -> Unit
            heldMs >= LONG_PRESS_MS -> longPress()
            // Near the OEM's threshold, go by what the OEM actually did.
            heldMs >= OEM_MAYBE_MS && awaitHomeLost() -> longPress()
            else -> {
                Log.i(TAG, "function key: short press (${heldMs}ms)")
                host.onShortPress()
            }
        }
    }

    private fun longPress() {
        longDone = true
        val lost = awaitHomeLost()
        Log.i(TAG, "function key: long press, home role lost=$lost")
        if (lost) host.reclaimHome()
        host.onLongPress()
    }

    /** True once the OEM has taken the HOME role from flipx; false if it doesn't in time. */
    private fun awaitHomeLost(): Boolean {
        if (!wasHome) return false
        repeat(5) {
            if (!host.isFlipxHome()) return true
            Thread.sleep(60)
        }
        return false
    }

    /** An exception would otherwise vanish silently inside the executor. */
    private inline fun guarded(block: () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            Log.w(TAG, "function key failed: ${e.message}")
        }
    }

    private companion object {
        const val TAG = "FlipxHinge"
        const val F10_PREFIX = "0001 0044 "          // EV_KEY KEY_F10
        const val OEM_MAYBE_MS = 300L
        const val LONG_PRESS_MS = 600L
    }
}

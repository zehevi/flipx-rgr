package com.flipx.hinge

import android.util.Log
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Watches the RG Rotate's function key (KEY_F10 on the gamepad device) for the daemon.
 *
 * A press held for 500 ms makes the OEM key handler give the HOME role to a stock launcher and
 * open it. [Host.blockKey] hides the key from that handler in time. When it can't, a long press
 * waits for the role to go, takes it back for flipx, then runs the user's action.
 *
 * With [isHotkey] on, holding the key gives other buttons a second function instead, and there is
 * no long press. That needs the key to be hidden; otherwise a long press works as usual.
 *
 * Either way the role is checked for a few seconds afterwards: Android can apply the OEM's
 * change late, on top of flipx's.
 */
class FunctionKeyWatcher(private val host: Host) {

    interface Host {
        fun isFlipxHome(): Boolean
        fun reclaimHome()
        /** Called with true as the key goes down and false as it comes up. Must be quick.
         *  Returns whether the key is hidden from the OEM handler. */
        fun blockKey(down: Boolean): Boolean
        fun onShortPress()
        fun onLongPress()
    }

    @Volatile var enabled = false
    /** See [FunctionKeyConfig.isHotkey]. */
    @Volatile var isHotkey = false
    private val claim = HomeClaim()

    /** Guards [heldSince] and [early]. Buttons on the hinge's device come from another thread. */
    private val comboLock = Any()
    /** While the key is held as a hotkey: when it went down, or was last combined with a button. */
    private var heldSince: Long? = null
    /** The last button pressed without the key: when, and its hotkey action. */
    private var early: Pair<Long, () -> Unit>? = null

    // Everything below is only touched on this single thread, in key order.
    private val keys = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "flipx-function-key").apply { isDaemon = true }
    }
    private var pressId = 0
    private var isDown = false
    private var shouldBeHome = false
    private var blocked = false
    private var longDone = false
    private var asHotkey = false
    private var hotkeyUsed = false

    /** Takes every line from [JoypadReader]. */
    fun onLine(line: String) {
        if (!enabled || !line.startsWith(F10_PREFIX)) return
        val at = System.nanoTime()
        when (line.substring(F10_PREFIX.length).trim().toLongOrNull(16)) {
            1L -> {
                // Right here, not on the other thread: the OEM's 500 ms are already running.
                val hidden = host.blockKey(true)
                val asHotkey = hidden && isHotkey
                keys.execute { guarded { onDown(at, hidden, asHotkey) } }
                synchronized(comboLock) {
                    heldSince = if (asHotkey) at else null
                    early?.let { (pressedAt, action) ->
                        if (asHotkey && at - pressedAt < TimeUnit.MILLISECONDS.toNanos(EARLY_MS)) combine(action)
                    }
                    early = null
                }
            }
            0L -> {
                synchronized(comboLock) { heldSince = null }
                host.blockKey(false)
                keys.execute { guarded { onUp(at) } }
            }
        }
    }

    /** Call when a button that has a hotkey action is pressed, from any thread. If the function key
     *  is held, runs [hotkey] and returns true; the key's own press then counts as nothing else.
     *  Pressing both at once can put the button first, so [hotkey] also runs if the key follows
     *  right away. */
    fun onButton(hotkey: () -> Unit): Boolean = synchronized(comboLock) {
        if (!enabled || !isHotkey) return false
        val now = System.nanoTime()
        // As long as ButtonBlocker keeps blocking, in case the release got lost.
        val held = heldSince?.let { now - it < TimeUnit.MILLISECONDS.toNanos(MAX_HOLD_MS) } ?: false
        heldSince = if (held) now else null
        if (held) combine(hotkey) else early = now to hotkey
        held
    }

    private fun combine(hotkey: () -> Unit) {
        keys.execute { hotkeyUsed = true }
        hotkey()
    }

    /** Takes the HOME role back if an earlier long press cost flipx the role for good. */
    fun recoverHome() {
        if (!claim.lost || !claim.isStolen(host.isFlipxHome())) return
        Log.w(TAG, "function key: home role still lost")
        host.reclaimHome()
    }

    private var downAt = 0L

    private fun onDown(at: Long, hidden: Boolean, asHotkey: Boolean) {
        downAt = at
        blocked = hidden
        isDown = true
        longDone = false
        this.asHotkey = asHotkey
        hotkeyUsed = false
        shouldBeHome = claim.shouldBeHome(host.isFlipxHome())
        val id = ++pressId
        if (asHotkey) return
        keys.schedule({ guarded { if (isDown && id == pressId) longPress() } },
            LONG_PRESS_MS, TimeUnit.MILLISECONDS)
    }

    private fun onUp(at: Long) {
        if (!isDown) return
        isDown = false
        val heldMs = TimeUnit.NANOSECONDS.toMillis(at - downAt)
        when {
            longDone -> Unit
            hotkeyUsed || (asHotkey && heldMs >= LONG_PRESS_MS) -> {
                Log.i(TAG, "function key: held as hotkey (${heldMs}ms) used=$hotkeyUsed")
                if (shouldBeHome && heldMs >= OEM_MAYBE_MS) checkHome(0)
            }
            heldMs >= LONG_PRESS_MS -> longPress()
            // Near the OEM's threshold, go by what the OEM actually did.
            !blocked && heldMs >= OEM_MAYBE_MS && awaitHomeLost() -> longPress()
            else -> {
                Log.i(TAG, "function key: short press (${heldMs}ms)")
                host.onShortPress()
            }
        }
    }

    private fun longPress() {
        longDone = true
        val lost = !blocked && awaitHomeLost()
        Log.i(TAG, "function key: long press, blocked=$blocked home role lost=$lost")
        if (lost) host.reclaimHome()
        host.onLongPress()
        if (shouldBeHome) checkHome(0)
    }

    private fun checkHome(check: Int) {
        val delay = HOME_CHECKS_MS.getOrNull(check) ?: return
        keys.schedule({
            guarded {
                if (claim.isStolen(host.isFlipxHome())) {
                    Log.w(TAG, "function key: home role lost after check $check")
                    host.reclaimHome()
                    // The first try went to the stock launcher, or is behind it.
                    host.onLongPress()
                }
                checkHome(check + 1)
            }
        }, delay, TimeUnit.MILLISECONDS)
    }

    /** True once the OEM has taken the HOME role from flipx; false if it doesn't in time. */
    private fun awaitHomeLost(): Boolean {
        if (!shouldBeHome) return false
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

    companion object {
        /** Longer without a combination, and the key counts as released. */
        const val MAX_HOLD_MS = 30_000L

        private const val TAG = "FlipxHinge"
        private const val F10_PREFIX = "0001 0044 "          // EV_KEY KEY_F10
        private const val OEM_MAYBE_MS = 300L
        private const val EARLY_MS = 100L
        private const val LONG_PRESS_MS = 600L
        private val HOME_CHECKS_MS = listOf(300L, 500L, 1000L, 2000L) // each after the one before
    }
}

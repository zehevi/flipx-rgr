package com.flipx.hinge

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

/**
 * Hides remapped shoulder buttons from the app in front, and the function key from Android's
 * own handler, which would replace flipx as the home app (see [FunctionKeyWatcher]). While that
 * key is held, it also hides the buttons that have a hotkey action.
 *
 * It only blocks. The daemon decides which buttons are remapped right now, runs their actions,
 * and switches this service on and off. Without this service the actions still run, but the app
 * in front gets the press too.
 */
class ButtonBlocker : AccessibilityService() {

    private val main = Handler(Looper.getMainLooper())
    private val presses = BlockedPresses<ComboButton>()
    private var remapped = emptySet<ShoulderButton>()
    private var hotkeys = emptySet<ComboButton>() // empty unless the function key is down
    private var functionKeyDown = false
    private val functionKeyTimeout = Runnable { setFunctionKeyDown(false) }

    val binder: IButtonBlocker = object : IButtonBlocker.Stub() {
        override fun block(mask: Int) {
            main.post { setBlocked(ShoulderButton.fromMask(mask)) }
        }

        override fun holdFunctionKey(down: Boolean) {
            main.post { setFunctionKeyDown(down) }
        }
    }

    override fun onServiceConnected() {
        current = this
        Log.i(TAG, "button blocker started")
        ShizukuBridge.pushButtonBlocker()
    }

    override fun onDestroy() {
        if (current === this) {
            current = null
            ShizukuBridge.pushButtonBlocker()
        }
        Log.i(TAG, "button blocker stopped")
        super.onDestroy()
    }

    private fun setBlocked(buttons: Set<ShoulderButton>) {
        remapped = buttons
        updateFilter()
        Log.i(TAG, "blocking $buttons")
    }

    /** The filter only has to be on by the time the OEM handler reacts, half a second into the
     *  press. Android forgets held keys when the filter goes on, so the handler never sees that
     *  this one stayed down. */
    private fun setFunctionKeyDown(down: Boolean) {
        main.removeCallbacks(functionKeyTimeout)
        // In case the release never arrives. The handler has forgotten the press by then.
        if (down) main.postDelayed(functionKeyTimeout, FunctionKeyWatcher.MAX_HOLD_MS)
        if (down == functionKeyDown) return
        functionKeyDown = down
        hotkeys = if (down && Prefs.functionKey(this).isHotkey) Prefs.hotkeys(this).used else emptySet()
        updateFilter()
    }

    /** With nothing to block, the key filter is off and presses don't pass through flipx at all. */
    private fun updateFilter() {
        presses.blocked = remapped.map { ComboButton.of(it) }.toSet() + hotkeys
        val info = serviceInfo ?: return
        val filter = AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
        val wanted = functionKeyDown || presses.blocked.isNotEmpty()
        val flags = if (wanted) info.flags or filter else info.flags and filter.inv()
        if (flags == info.flags) return
        info.flags = flags
        serviceInfo = info
        Log.i(TAG, "key filter ${if (wanted) "on" else "off"}")
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val isFunctionKey = event.keyCode == KeyEvent.KEYCODE_F10
        val button = BUTTONS[event.keyCode]
        if (button == null && !isFunctionKey) return false
        // The daemon only listens to the built-in buttons, so leave other controllers and headsets alone.
        val device = event.device ?: return false
        val builtIn = if (button != null && button.shoulder == null) device.name == VOLUME_DEVICE
        else device.vendorId == VENDOR && device.productId == PRODUCT
        if (!builtIn) return false
        val down = event.action == KeyEvent.ACTION_DOWN
        if (button == null) {
            // Not only while functionKeyDown: if the filter was on already, the press gets here
            // before the daemon reports it.
            val block = Prefs.functionKey(this).enabled
            if (block) Log.d(TAG, "blocked function key ${if (down) "press" else "release"}")
            return block
        }
        val block = presses.onKey(button, down)
        if (block && down) {
            // Still in use, so keep it going. The daemon does the same.
            if (button in hotkeys) setFunctionKeyDown(true)
            Log.d(TAG, "blocked $button after ${SystemClock.uptimeMillis() - event.eventTime} ms")
        }
        return block
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    companion object {
        private const val TAG = "FlipxHinge"

        // "retrogame_joypad"
        private const val VENDOR = 0x484b
        private const val PRODUCT = 0x1101

        private const val VOLUME_DEVICE = "gpio-keys"

        private val BUTTONS = mapOf(
            KeyEvent.KEYCODE_BUTTON_L1 to ComboButton.L1,
            KeyEvent.KEYCODE_BUTTON_L2 to ComboButton.L2,
            KeyEvent.KEYCODE_BUTTON_R1 to ComboButton.R1,
            KeyEvent.KEYCODE_BUTTON_R2 to ComboButton.R2,
            KeyEvent.KEYCODE_VOLUME_UP to ComboButton.VOLUME_UP,
            KeyEvent.KEYCODE_VOLUME_DOWN to ComboButton.VOLUME_DOWN,
        )

        /** The running service. Android creates it in this process. */
        @Volatile var current: ButtonBlocker? = null
            private set
    }
}

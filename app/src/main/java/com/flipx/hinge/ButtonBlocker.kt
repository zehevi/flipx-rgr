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
 * Hides remapped shoulder buttons from the app in front.
 *
 * It only blocks. The daemon decides which buttons are remapped right now, runs their actions,
 * and switches this service on and off. Without this service the actions still run, but the app
 * in front gets the press too.
 */
class ButtonBlocker : AccessibilityService() {

    private val main = Handler(Looper.getMainLooper())
    private val presses = BlockedPresses()

    val binder: IButtonBlocker = object : IButtonBlocker.Stub() {
        override fun block(mask: Int) {
            main.post { setBlocked(ShoulderButton.fromMask(mask)) }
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

    /** With nothing to block, the key filter is off and presses don't pass through flipx at all. */
    private fun setBlocked(buttons: Set<ShoulderButton>) {
        presses.blocked = buttons
        val info = serviceInfo ?: return
        val filter = AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
        val flags = if (buttons.isEmpty()) info.flags and filter.inv() else info.flags or filter
        if (flags != info.flags) {
            info.flags = flags
            serviceInfo = info
        }
        Log.i(TAG, "blocking $buttons")
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val button = BUTTONS[event.keyCode] ?: return false
        // The daemon only listens to the built-in gamepad, so leave other controllers alone.
        val device = event.device
        if (device == null || device.vendorId != VENDOR || device.productId != PRODUCT) return false
        val down = event.action == KeyEvent.ACTION_DOWN
        val block = presses.onKey(button, down)
        if (block && down) {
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

        private val BUTTONS = mapOf(
            KeyEvent.KEYCODE_BUTTON_L1 to ShoulderButton.L1,
            KeyEvent.KEYCODE_BUTTON_L2 to ShoulderButton.L2,
            KeyEvent.KEYCODE_BUTTON_R1 to ShoulderButton.R1,
            KeyEvent.KEYCODE_BUTTON_R2 to ShoulderButton.R2,
        )

        /** The running service. Android creates it in this process. */
        @Volatile var current: ButtonBlocker? = null
            private set
    }
}

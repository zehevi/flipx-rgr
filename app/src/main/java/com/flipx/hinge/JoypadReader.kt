package com.flipx.hinge

import android.util.Log

/** Streams raw "getevent" lines from the gamepad, for the function key and shoulder buttons. */
class JoypadReader(private val onLine: (String) -> Unit) {

    /** One run of the reader thread. A new one per start, so a stopped run can't revive. */
    private class Run {
        @Volatile var active = true
        @Volatile var process: Process? = null
    }

    private var run: Run? = null

    @Synchronized fun setRunning(wanted: Boolean) {
        if (wanted) start() else stop()
    }

    private fun start() {
        if (run != null) return
        val r = Run()
        run = r
        Thread({ read(r) }, "flipx-joypad-reader").apply { isDaemon = true }.start()
        Log.i(TAG, "joypad reader started")
    }

    private fun stop() {
        val r = run ?: return
        run = null
        r.active = false
        r.process?.destroy()
        Log.i(TAG, "joypad reader stopped")
    }

    private fun read(r: Run) {
        while (r.active) {
            try {
                val proc = ProcessBuilder("/system/bin/getevent", EVENT_DEVICE)
                    .redirectErrorStream(true).start()
                r.process = proc
                if (!r.active) proc.destroy()
                proc.inputStream.bufferedReader().useLines { lines -> lines.forEach(onLine) }
                proc.waitFor()
            } catch (e: Exception) {
                if (r.active) Log.w(TAG, "joypad reader iter failed: ${e.message}")
            }
            if (r.active) Thread.sleep(2000)
        }
    }

    private companion object {
        const val TAG = "FlipxHinge"
        const val EVENT_DEVICE = "/dev/input/event3" // "retrogame_joypad"
    }
}

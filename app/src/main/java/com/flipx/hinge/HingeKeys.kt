package com.flipx.hinge

/** One key line from "getevent -t": `[   20011.234567] 0001 0058 00000001`. */
data class RawKey(val timeMs: Long, val code: Int, val value: Int) {
    companion object {
        private val LINE = Regex("""^\[\s*(\d+)\.(\d{3})\d*]\s+0001\s+([0-9a-f]+)\s+([0-9a-f]+)""")

        fun parse(line: String): RawKey? {
            val (sec, ms, code, value) = LINE.find(line.trim())?.destructured ?: return null
            return RawKey(
                sec.toLong() * 1000 + ms.toLong(),
                code.toIntOrNull(16) ?: return null,
                value.toLongOrNull(16)?.toInt() ?: return null,
            )
        }
    }
}

/** When the screen last went on and off, from "dumpsys power". Same clock as [RawKey.timeMs]. */
data class ScreenTimes(val awake: Boolean, val lastWake: Long, val lastSleep: Long) {
    /** Whether the screen was off at [timeMs]. Events are often read late, after the wake
     *  that followed them, so asking whether it's off right now isn't enough. */
    fun wasOff(timeMs: Long): Boolean =
        if (awake) timeMs in lastSleep until lastWake
        else timeMs >= lastSleep || timeMs < lastWake

    companion object {
        private val AWAKE = Regex("""mWakefulness=(\w+)""")
        private val WAKE = Regex("""mLastWakeTime=(\d+)""")
        private val SLEEP = Regex("""mLastSleepTime=(\d+)""")

        fun parse(dump: String): ScreenTimes? {
            return ScreenTimes(
                awake = (AWAKE.find(dump) ?: return null).groupValues[1] == "Awake",
                lastWake = (WAKE.find(dump) ?: return null).groupValues[1].toLong(),
                lastSleep = (SLEEP.find(dump) ?: return null).groupValues[1].toLong(),
            )
        }
    }
}

/**
 * Tells real hinge movements from the key events that sleeping produces.
 *
 * KEY_F12 is held while the hinge is closed, and Linux releases every held key when the
 * device suspends. So a closed hinge "opens" on each suspend and "closes" on each resume.
 * Worse, the release itself often aborts the suspend, and then no second press follows: the
 * key stays released while the hinge is closed ([stuck]). A real opening sends no event then,
 * so the caller has to watch the sensor's interrupt count and call [onMoved].
 *
 * A release while the screen is off is never a real opening: that arrives as KEY_F9.
 *
 * Each on... function returns whether the hinge position changed. Not thread-safe;
 * HingeUserService calls them under its lock.
 */
class HingeKeys {
    @Volatile var isOpen = true
        private set
    var stuck = false
        private set

    /** Sets the position read when the watcher starts. */
    fun reset(open: Boolean) {
        isOpen = open
        stuck = false
    }

    fun onPressed(): Boolean = moveTo(open = false)

    fun onWakeKey(): Boolean = moveTo(open = true)

    fun onReleased(screenWasOff: Boolean): Boolean {
        if (!isOpen && screenWasOff) {
            stuck = true
            return false
        }
        return moveTo(open = true)
    }

    /** The sensor fired while [stuck], when the hinge was known to be closed. */
    fun onMoved(): Boolean = stuck && moveTo(open = true)

    private fun moveTo(open: Boolean): Boolean {
        stuck = false
        val changed = isOpen != open
        isOpen = open
        return changed
    }

    companion object {
        /** How often the hinge sensor has fired, from /proc/interrupts, summed over all CPUs. */
        fun sensorCount(interrupts: String): Long? =
            interrupts.lineSequence().firstOrNull { it.trimEnd().endsWith("GPIO KEY HALL") }
                ?.substringAfter(':')?.trim()?.split(Regex("\\s+"))
                ?.map { it.toLongOrNull() }?.takeWhile { it != null }
                ?.sumOf { it ?: 0L }
    }
}

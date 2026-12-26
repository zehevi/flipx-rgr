package com.flipx.hinge

/**
 * Keeps the RG Rotate's own hinge handling quiet while the device sleeps closed.
 *
 * The hinge key flickers on every suspend then (see [HingeKeys]). When two flickers come close
 * together, the OEM sends the app in front a key press. With the screen off no window can take
 * it, so Android decides that the app hangs and kills it.
 *
 * The system setting [KEY] turns the handling off. It also does the lock on closing and the unlock
 * on opening, so it has to be on at all other times. Not thread-safe.
 */
class OemHinge private constructor(muted: Boolean) {
    var muted = muted
        private set
    private var unmutedAt: Long? = null

    /** Muted by an earlier daemon, so any opening since then is long over. */
    private var leftover = muted

    /** The value to write to [KEY], or null if it's right already. Call [written] once it is.
     *  With [enabled] off, this only undoes an earlier muting. */
    fun wanted(enabled: Boolean, hingeOpen: Boolean, screenOn: Boolean): String? {
        val mute = enabled && !hingeOpen && !screenOn
        return if (mute == muted) null else if (mute) MUTED else ON
    }

    fun written(value: String, nowMs: Long) {
        muted = value == MUTED
        unmutedAt = if (muted || leftover) null else nowMs
        leftover = false
    }

    /** Whether the OEM may have missed an opening that flipx has seen by [nowMs]. The screen can
     *  come on, which ends the muting, shortly before flipx hears about the hinge. Returns true
     *  only once for each time it was muted. */
    fun missedOpening(nowMs: Long): Boolean {
        val at = unmutedAt ?: return false
        unmutedAt = null
        return nowMs - at <= LATE_MS
    }

    companion object {
        const val KEY = "hall_slide_enable"
        const val ON = "1"

        /** The OEM treats everything but [ON] as off. This isn't its own 0, so that a new daemon
         *  can tell what flipx left behind from a device where the handling is off anyway. */
        const val MUTED = "2"
        private const val LATE_MS = 3000L

        /** Null if the handling is off or missing, and flipx should leave it alone. */
        fun parse(current: String?): OemHinge? = when (current?.trim()) {
            ON -> OemHinge(muted = false)
            MUTED -> OemHinge(muted = true)
            else -> null
        }
    }
}

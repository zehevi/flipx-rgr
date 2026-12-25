package com.flipx.hinge

/**
 * The RG Rotate's own rotation override, in the system setting [KEY].
 *
 * While it's [CLOSED] or [OPEN], the window manager forces landscape or portrait on every app
 * and "wm user-rotation" has no say. The OEM only updates it on hinge key events, so an
 * opening that sends none (see [HingeKeys.stuck]) leaves the screen in landscape.
 */
object OemRotation {
    const val KEY = "default_orientation"
    private const val CLOSED = 2
    private const val OPEN = 3

    /** The value to write, or null if [current] is already right or the override isn't in use. */
    fun correction(current: String?, hingeOpen: Boolean): Int? {
        val wanted = if (hingeOpen) OPEN else CLOSED
        val now = current?.trim()?.toIntOrNull()
        return wanted.takeIf { (now == CLOSED || now == OPEN) && now != wanted }
    }
}

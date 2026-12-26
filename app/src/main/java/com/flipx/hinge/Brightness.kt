package com.flipx.hinge

/** Screen brightness as Android's settings store it, from 0 to 255. */
object Brightness {
    const val KEY = "screen_brightness"

    // Further apart when bright, so that every step looks about the same size. The lowest one is
    // still readable; 0 is almost black.
    private val STEPS = listOf(3, 10, 23, 41, 64, 92, 125, 163, 207, 255)

    /** The next step up or down from [current], or null if there is none. */
    fun step(current: Int, up: Boolean): Int? =
        if (up) STEPS.firstOrNull { it > current } else STEPS.lastOrNull { it < current }
}

/**
 * The brightness last used in each hinge position, or null for a position not left yet.
 *
 * [shownOpen] is the position that the level on screen belongs to. The hinge's own position
 * won't do: it can be read wrong after sleep, or change while no daemon is running, and the
 * level would then be saved for the wrong one.
 */
data class BrightnessMemory(
    val open: Int? = null,
    val closed: Int? = null,
    val shownOpen: Boolean? = null,
) {
    /** The hinge is now at [toOpen], and the screen still shows [current] from before. */
    fun moved(toOpen: Boolean, current: Int): BrightnessMemory = when (shownOpen) {
        true -> copy(open = current, shownOpen = toOpen)
        false -> copy(closed = current, shownOpen = toOpen)
        null -> copy(shownOpen = toOpen)
    }

    fun level(open: Boolean): Int? = if (open) this.open else closed

    fun encode(): String = listOf(open, closed, shownOpen).joinToString(",") { it?.toString().orEmpty() }

    companion object {
        fun parse(text: String?): BrightnessMemory {
            val parts = text.orEmpty().split(',')
            fun level(i: Int) = parts.getOrNull(i)?.toIntOrNull()?.takeIf { it in 0..255 }
            return BrightnessMemory(level(0), level(1), parts.getOrNull(2)?.toBooleanStrictOrNull())
        }
    }
}

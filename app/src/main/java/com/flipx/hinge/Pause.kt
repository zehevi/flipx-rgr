package com.flipx.hinge

/**
 * Whether launcher switching is paused. [pausedOpen] is the hinge position at the moment of
 * pausing, which Home stays with until the user resumes, or null when switching is on.
 */
data class Pause(val pausedOpen: Boolean? = null) {
    val active get() = pausedOpen != null

    /** The position whose launcher Home opens, while the hinge really is at [hingeOpen]. */
    fun homePosition(hingeOpen: Boolean): Boolean = pausedOpen ?: hingeOpen
}

package com.flipx.hinge

/**
 * Spots a launcher that the user didn't open, but that came to light because an app closed.
 *
 * flipx shows the user's launchers as ordinary tasks. Android's own layer for home apps still holds
 * a stock launcher, and opening an app from the recent apps moves that layer right behind the app.
 * So leaving the app with Back shows the stock launcher, without a HOME intent for flipx to route.
 *
 * Fed from the system's events log. Activities are "package/.Activity", as they are there. Whether
 * one is a launcher at all is for the caller to check. Not thread-safe.
 */
class UncoveredLauncher {
    private var front: String? = null

    /** What the user opened since they were last in a launcher they picked. Going back to one of
     *  these is what they expect. */
    private val opened = mutableSetOf<String>()

    /** [activity] was in front before the log started. */
    fun startWith(activity: String?) {
        front = activity
        activity?.let { opened += it }
    }

    fun onCreated(activity: String) {
        opened += activity
    }

    /** Whether [activity] was only uncovered. [targets] are the packages the user picked. */
    fun onResumed(activity: String, reason: String, targets: Set<String>): Boolean {
        val stayed = activity == front // the screen went off and on, for example
        front = activity
        if (activity.substringBefore('/') in targets) {
            opened.clear()
            return false
        }
        if (reason !in UNCOVERED) opened += activity
        return !stayed && activity !in opened
    }

    companion object {
        /** Android's reasons when nobody asked for the activity: it was still running, or its
         *  process had to be started again. Opening one logs its creation or another reason first. */
        private val UNCOVERED = setOf("resumeTopActivityInnerLocked", "minimalResumeActivityLocked")
    }
}

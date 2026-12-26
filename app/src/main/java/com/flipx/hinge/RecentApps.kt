package com.flipx.hinge

/** An entry in Android's list of recent apps. [type] is "standard" for ordinary apps. */
data class RecentTask(val id: Int, val type: String, val pkg: String) {
    val isApp get() = type == "standard"
}

/** Reads "dumpsys activity recents", which lists tasks from the most to the least recently used. */
object RecentApps {
    private val TASK = Regex("""^\s*\* Recent #\d+: Task\{\S+ #(\d+) type=(\w+)""")
    private val ACTIVITY = Regex("""^\s*mActivityComponent=([^/\s]+)/""")

    fun parse(dump: String): List<RecentTask> {
        val tasks = mutableListOf<RecentTask>()
        var header: MatchResult? = null
        for (line in dump.lineSequence()) {
            TASK.find(line)?.let { header = it }
            val pkg = ACTIVITY.find(line)?.groupValues?.get(1) ?: continue
            val (id, type) = header?.destructured ?: continue
            tasks += RecentTask(id.toInt(), type, pkg)
            header = null
        }
        return tasks
    }

    /** What was used before [current], or null if nothing is left. The recent apps screen has an
     *  entry of its own, which doesn't count. */
    fun before(current: String, tasks: List<RecentTask>): RecentTask? =
        tasks.firstOrNull { it.pkg != current && it.type != "recents" }
}

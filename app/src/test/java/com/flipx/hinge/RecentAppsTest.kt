package com.flipx.hinge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class RecentAppsTest {
    // From an RG Rotate, shortened.
    private val dump = """
        ACTIVITY MANAGER RECENT TASKS (dumpsys activity recents)
        mRecentsComponent=ComponentInfo{com.android.launcher3/com.android.quickstep.RecentsActivity}
          Recent tasks:
          * Recent #0: Task{b84fa99 #16678 type=standard A=10182:com.unicornsonlsd.finamp U=0 visible=true sz=1}
            intent={act=android.intent.action.MAIN flg=0x10200000 cmp=com.unicornsonlsd.finamp/.MainActivity}
            mActivityComponent=com.unicornsonlsd.finamp/.MainActivity
            taskId=16678 rootTaskId=16678
          * Recent #1: Task{ad91458 #16453 type=recents I=com.android.launcher3/com.android.quickstep.RecentsActivity U=0 rootTaskId=16452 sz=1}
            mActivityComponent=com.android.launcher3/com.android.quickstep.RecentsActivity
          * Recent #2: Task{8de6b00 #16683 type=standard A=10178:com.retroarch.aarch64 U=0 visible=false sz=1}
            mActivityComponent=com.retroarch.aarch64/com.retroarch.browser.retroactivity.RetroActivityFuture
          * Recent #3: Task{15f6da1 #16598 type=home A=1000:com.ylm.launcher U=0 rootTaskId=16595 visible=false sz=1}
            mActivityComponent=com.ylm.launcher/.activity.Launcher
    """.trimIndent()

    @Test fun readsEveryTaskInOrder() {
        assertEquals(
            listOf(
                RecentTask(16678, "standard", "com.unicornsonlsd.finamp"),
                RecentTask(16453, "recents", "com.android.launcher3"),
                RecentTask(16683, "standard", "com.retroarch.aarch64"),
                RecentTask(16598, "home", "com.ylm.launcher"),
            ),
            RecentApps.parse(dump)
        )
        assertEquals(emptyList<RecentTask>(), RecentApps.parse("Can't find service: activity"))
    }

    @Test fun findsTheAppUsedBefore() {
        val tasks = RecentApps.parse(dump)
        assertEquals(16683, RecentApps.before("com.unicornsonlsd.finamp", tasks)?.id)
        assertEquals(16678, RecentApps.before("com.retroarch.aarch64", tasks)?.id)
    }

    @Test fun skipsOtherTasksOfTheSameApp() {
        val tasks = listOf(
            RecentTask(3, "standard", "a.player"), RecentTask(2, "standard", "a.player"),
            RecentTask(1, "standard", "a.game"),
        )
        assertEquals(1, RecentApps.before("a.player", tasks)?.id)
    }

    @Test fun aStockLauncherIsNotAnApp() {
        assertFalse(RecentApps.before("a.player", listOf(RecentTask(1, "home", "a.launcher")))!!.isApp)
    }

    @Test fun nothingBefore() = assertNull(RecentApps.before("a.player", listOf(RecentTask(1, "standard", "a.player"))))
}

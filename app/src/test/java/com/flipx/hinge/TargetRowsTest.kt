package com.flipx.hinge

import org.junit.Assert.assertEquals
import org.junit.Test

class TargetRowsTest {
    private val esde = LauncherInfo("org.es_de.frontend", "ES-DE")
    private val stock = LauncherInfo("com.android.launcher3", "Launcher")
    private val finamp = LauncherInfo("com.unicornsonlsd.finamp", "Finamp")
    private val none = TargetRow.Choice(LauncherInfo("", "None"))
    private val launchersHeader = TargetRow.Header(TargetRow.Group.LAUNCHERS)
    private val appsHeader = TargetRow.Header(TargetRow.Group.APPS)

    private fun choice(app: LauncherInfo) = TargetRow.Choice(app)

    @Test fun noneThenLaunchersThenApps() {
        assertEquals(
            listOf(none, launchersHeader, choice(esde), choice(stock), appsHeader, choice(finamp)),
            TargetRows.build("None", listOf(esde, stock), listOf(finamp)),
        )
    }

    @Test fun launcherWithAnIconIsListedOnce() {
        // Its icon can have another name than its home screen.
        val icon = esde.copy(label = "ES-DE Frontend")
        assertEquals(
            listOf(none, launchersHeader, choice(esde), appsHeader, choice(finamp)),
            TargetRows.build("None", listOf(esde), listOf(icon, finamp)),
        )
    }

    @Test fun emptyGroupsHaveNoHeader() {
        assertEquals(listOf(none), TargetRows.build("None", emptyList(), emptyList()))
        assertEquals(
            listOf(none, appsHeader, choice(finamp)),
            TargetRows.build("None", emptyList(), listOf(finamp)),
        )
        // Every app is already listed as a launcher.
        assertEquals(
            listOf(none, launchersHeader, choice(esde)),
            TargetRows.build("None", listOf(esde), listOf(esde)),
        )
    }

    @Test fun findsTheCurrentChoice() {
        val rows = TargetRows.build("None", listOf(esde), listOf(finamp))
        assertEquals(0, TargetRows.indexOf(rows, ""))
        assertEquals(2, TargetRows.indexOf(rows, esde.pkg))
        assertEquals(4, TargetRows.indexOf(rows, finamp.pkg))
        assertEquals(-1, TargetRows.indexOf(rows, "com.gone.app"))
    }
}

package com.flipx.hinge

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings

/** How long the screen stays on without input, separately for each hinge position. */
data class ScreenTimeouts(
    val enabled: Boolean = false,
    val openMs: Int = 0,
    val closedMs: Int = 0,
    /** The timeout from before the feature was turned on, put back when it's turned off. */
    val originalMs: Int = 0,
) {
    fun forHinge(open: Boolean): Int = if (open) openMs else closedMs

    /** Turning it on starts both positions at [currentMs], unless they were set before. */
    fun turnedOn(currentMs: Int): ScreenTimeouts = copy(
        enabled = true,
        openMs = if (openMs > 0) openMs else currentMs,
        closedMs = if (closedMs > 0) closedMs else currentMs,
        originalMs = currentMs,
    )
}

data class TimeoutChoice(val ms: Int, val label: String)

object TimeoutChoices {
    private const val SETTINGS_PKG = "com.android.settings"

    /** The choices Android's own Settings app offers, or the stock Android ones if its list
     *  can't be read. */
    fun load(ctx: Context): List<TimeoutChoice> = runCatching {
        val res = ctx.packageManager.getResourcesForApplication(SETTINGS_PKG)
        @SuppressLint("DiscouragedApi") // another app's resources have no R class here
        fun array(name: String) = res.getStringArray(res.getIdentifier(name, "array", SETTINGS_PKG))
        pair(array("screen_timeout_values").toList(), array("screen_timeout_entries").toList())
    }.getOrDefault(emptyList()).ifEmpty { STOCK }

    fun pair(values: List<String>, labels: List<String>): List<TimeoutChoice> =
        if (values.size != labels.size) emptyList()
        else values.zip(labels).mapNotNull { (v, label) ->
            v.toIntOrNull()?.takeIf { it > 0 }?.let { TimeoutChoice(it, label) }
        }

    /** Also names values outside the list, which other apps can set. */
    fun label(choices: List<TimeoutChoice>, ms: Int): String =
        choices.find { it.ms == ms }?.label ?: describe(ms)

    fun current(ctx: Context): Int =
        Settings.System.getInt(ctx.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, 60_000)

    private fun describe(ms: Int): String {
        val (n, unit) = if (ms % 60_000 == 0) ms / 60_000 to "minute" else ms / 1000 to "second"
        return if (n == 1) "1 $unit" else "$n ${unit}s"
    }

    val STOCK = listOf(15, 30, 60, 120, 300, 600, 1800).map { TimeoutChoice(it * 1000, describe(it * 1000)) }
}

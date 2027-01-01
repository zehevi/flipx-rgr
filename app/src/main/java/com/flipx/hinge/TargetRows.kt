package com.flipx.hinge

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible

/** A row in the picker for what a hinge position opens. */
sealed class TargetRow {
    enum class Group { LAUNCHERS, APPS }

    data class Header(val group: Group) : TargetRow()

    /** An empty package means that home opens flipx. */
    data class Choice(val app: LauncherInfo) : TargetRow()
}

object TargetRows {
    fun build(none: String, launchers: List<LauncherInfo>, apps: List<LauncherInfo>): List<TargetRow> {
        val launcherPkgs = launchers.map { it.pkg }.toSet()
        return listOf(TargetRow.Choice(LauncherInfo("", none))) +
            group(TargetRow.Group.LAUNCHERS, launchers) +
            group(TargetRow.Group.APPS, apps.filter { it.pkg !in launcherPkgs })
    }

    private fun group(group: TargetRow.Group, apps: List<LauncherInfo>): List<TargetRow> =
        if (apps.isEmpty()) emptyList()
        else listOf(TargetRow.Header(group)) + apps.map { TargetRow.Choice(it) }

    /** The row for [pkg], or -1 if it isn't listed, e.g. because it was uninstalled. */
    fun indexOf(rows: List<TargetRow>, pkg: String): Int =
        rows.indexOfFirst { it is TargetRow.Choice && it.app.pkg == pkg }
}

/** Disabled rows can't be clicked, and keyboard and gamepad focus skips them. */
class TargetAdapter(context: Context, private val rows: List<TargetRow>) : BaseAdapter() {
    private val inflater = LayoutInflater.from(context)

    override fun getCount() = rows.size
    override fun getItem(position: Int) = rows[position]
    override fun getItemId(position: Int) = position.toLong()
    override fun getViewTypeCount() = 2
    override fun getItemViewType(position: Int) = if (rows[position] is TargetRow.Header) 0 else 1
    override fun areAllItemsEnabled() = false
    override fun isEnabled(position: Int) = rows[position] is TargetRow.Choice

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
        when (val row = rows[position]) {
            is TargetRow.Header -> {
                val view = convertView ?: inflater.inflate(R.layout.target_header, parent, false)
                val isApps = row.group == TargetRow.Group.APPS
                view.findViewById<TextView>(R.id.label)
                    .setText(if (isApps) R.string.target_apps else R.string.target_launchers)
                view.findViewById<View>(R.id.note).isVisible = isApps
                ViewCompat.setAccessibilityHeading(view, true)
                view
            }
            is TargetRow.Choice -> {
                val view = convertView ?: inflater.inflate(R.layout.target_choice, parent, false)
                (view as TextView).text = row.app.label
                view
            }
        }
}

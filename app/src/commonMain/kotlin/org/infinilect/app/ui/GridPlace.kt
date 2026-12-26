// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.ui

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout

/** Keeps the place of a grid while the window changes its number of columns. The grid starts
 * at the first item of a row, and with other columns that is an earlier item: maximizing and
 * restoring the window moved the list up, and more each time. Until somebody scrolls, every
 * change of columns starts again from the place that was chosen, not from where the last one left it. */
internal class GridPlace(private val grid: LazyGridState) {
    private var chosen = 0 to 0
    private var shown: Pair<Int, Int>? = null
    private var changing = false

    /** Call it after composing [count] columns and before the grid is measured with them. */
    fun columns(count: Int) {
        val before = grid.layoutInfo.maxSpan
        if (before == 0 || before == count) return
        val current = current()
        if (current != shown) chosen = current
        shown = null
        changing = true
        grid.requestScrollToItem(chosen.first, chosen.second)
    }

    val modifier = Modifier.layout { measurable, constraints ->
        val content = measurable.measure(constraints)
        if (changing) {
            changing = false
            shown = Snapshot.withoutReadObservation { current() }
        }
        layout(content.width, content.height) { content.place(0, 0) }
    }

    private fun current() = grid.firstVisibleItemIndex to grid.firstVisibleItemScrollOffset
}

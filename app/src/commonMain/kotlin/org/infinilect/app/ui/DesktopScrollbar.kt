// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.ui

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Which part of a longer list is loaded: its first item and the length of the whole list. */
internal data class ScrollWindow(val start: Int, val total: Int)

/** On Desktop, [content] with a scrollbar over its right edge while the mouse is close to it or
 * something moves. On Android, only [content].
 *
 * [content] scrolls with [state], which is a ScrollState, LazyListState or LazyGridState, and
 * applies the modifier it gets. With [maxWidth] it keeps that measure, at the start or [centered],
 * and the scrollbar stays at the edge of the whole width. [gutter] is the padding at the right of
 * this area where the scrollbar goes, so that it does not cover the content. */
@Composable
internal expect fun DesktopScrollbar(state: ScrollableState, modifier: Modifier = Modifier, maxWidth: Dp = Dp.Unspecified,
    centered: Boolean = false, gutter: Dp = 0.dp, window: ScrollWindow? = null, content: @Composable (Modifier) -> Unit)

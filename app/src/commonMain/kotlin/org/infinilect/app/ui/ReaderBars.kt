// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/* Plain-text and PDF readers: one bar above and one below, with nothing over the page. */

/** The way back is always named. A long title takes its own line in narrow windows. */
@Composable
internal fun ReaderTopBar(back: () -> Unit, backLabel: String, title: String?, action: (@Composable () -> Unit)?) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val beside = maxWidth >= 600.dp
        val heading: @Composable (Modifier) -> Unit = { modifier ->
            if (title != null) Text(title, modifier.semantics { heading() }, style = MaterialTheme.typography.h6, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column {
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                val exit: @Composable () -> Unit = { TextButton(back, Modifier.heightIn(min = 48.dp)) { BackArrow(); Spacer(Modifier.width(8.dp)); Text(backLabel) } }
                if (beside && title != null) { exit(); heading(Modifier.weight(1f).padding(horizontal = 16.dp)) }
                else Box(Modifier.weight(1f)) { exit() }
                action?.invoke()
            }
            if (!beside) heading(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp))
        }
    }
}

/** Position in words and as the yellow measure along the lower edge. */
@Composable
internal fun ReaderBottomBar(progress: Float?, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), content = content)
        if (progress != null) ReadingPlace(progress, Modifier.fillMaxWidth().height(4.dp))
    }
}

@Composable
private fun BackArrow() {
    val color = LocalContentColor.current
    Canvas(Modifier.size(20.dp).clearAndSetSemantics {}) {
        val s = size.minDimension / 24f
        fun line(x: Float, y: Float, endX: Float, endY: Float) = drawLine(color, Offset(x * s, y * s), Offset(endX * s, endY * s), 2f * s, StrokeCap.Round)
        line(20f, 12f, 4f, 12f); line(4f, 12f, 10.5f, 5.5f); line(4f, 12f, 10.5f, 18.5f)
    }
}

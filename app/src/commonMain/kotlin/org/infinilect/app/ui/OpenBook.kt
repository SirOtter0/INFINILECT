// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp

/* Two pages leaning into a fold: the launcher geometry, reused at three scales.
 * As a mark it names the application, as a measure it shows where reading stopped,
 * and repeated downwards it is the cover of a publication without artwork. */

/** Same proportions as `ic_book`: 52×48 units, 23-unit pages and a 5-unit lean. */
@Composable
internal fun OpenBookMark(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.clearAndSetSemantics {}) {
        val unit = size.width / 52f
        val top = (size.height - 48f * unit) / 2f
        fun page(outer: Float, inner: Float) = Path().apply {
            moveTo(outer * unit, top); lineTo(inner * unit, top + 5f * unit)
            lineTo(inner * unit, top + 48f * unit); lineTo(outer * unit, top + 43f * unit); close()
        }
        drawPath(page(0f, 23f), color); drawPath(page(52f, 29f), color)
    }
}

/** Width of the pages already read, leaving a visible sliver on each side unless the
 * publication is untouched or finished: 1% must not look like 0%, nor 99% like 100%. */
internal fun readingFold(progress: Float, width: Float, sliver: Float): Float {
    val place = if (progress.isNaN()) 0f else progress.coerceIn(0f, 1f)
    if (place == 0f || place == 1f || width <= sliver * 2) return width * place
    return (width * place).coerceIn(sliver, width - sliver)
}

/** Known progress as an open book whose fold sits at the saved place. Callers omit it
 * when progress is unknown. Keeps the progress semantics of the indicator it replaces. */
@Composable
internal fun ReadingPlace(progress: Float, modifier: Modifier = Modifier,
    read: Color = if (MaterialTheme.colors.isLight) ReadingPalette.placeOnPaper else ReadingPalette.place,
    rest: Color = MaterialTheme.colors.onSurface.copy(alpha = .22f)) {
    Spacer(modifier.progressSemantics(progress).drawWithCache {
        val fold = readingFold(progress, size.width, 4.dp.toPx())
        val half = 1.dp.toPx()
        val lean = size.height * .3f
        fun page(outer: Float, inner: Float) = Path().apply {
            moveTo(outer, 0f); lineTo(inner, lean); lineTo(inner, size.height); lineTo(outer, size.height - lean); close()
        }
        val left = if (fold > 0f) page(0f, if (fold < size.width) fold - half else fold) else null
        val right = if (fold < size.width) page(size.width, if (fold > 0f) fold + half else 0f) else null
        onDrawBehind { left?.let { drawPath(it, read) }; right?.let { drawPath(it, rest) } }
    })
}

/** Bound on the left, cut on the right. */
internal val CoverShape = RoundedCornerShape(topStart = 2.dp, bottomStart = 2.dp, topEnd = 7.dp, bottomEnd = 7.dp)

/** Cloth and one lighter ink, like a two-colour cover. White text passes 4.5:1 on every cloth. */
internal class CoverInk(val cloth: Color, val line: Color)
internal val coverInks = listOf(
    CoverInk(Color(0xFF1C4C60), Color(0xFF7DB4C9)),
    CoverInk(Color(0xFF41406F), Color(0xFFA3A6DE)),
    CoverInk(Color(0xFF6B2D3E), Color(0xFFD9929F)),
    CoverInk(Color(0xFF3A573D), Color(0xFF9DC091)),
)

/** Five fold positions. The seed is mixed first: consecutive identities must not share one. */
internal fun coverFold(seed: Int): Float = .26f + ((seed * -1640531527) ushr 16) % 5 * .12f

/** Drawn once per size and seed; no bitmap, cache entry or request. */
internal fun Modifier.foldedPages(seed: Int, ink: CoverInk): Modifier = drawWithCache {
    val fold = size.width * coverFold(seed)
    val lean = .26f
    val pages = Path()
    var y = size.height * .67f // The outermost edge stays below the lettering in the upper half.
    var thickness = size.width * .010f
    while (y - size.width * lean < size.height) {
        val gap = size.width * .018f
        fun page(outer: Float, inner: Float) {
            val rise = (if (outer > inner) outer - inner else inner - outer) * lean
            pages.moveTo(outer, y - rise); pages.lineTo(inner, y)
            pages.lineTo(inner, y + thickness); pages.lineTo(outer, y - rise + thickness); pages.close()
        }
        page(0f, fold - gap); page(size.width, fold + gap)
        y += size.width * .035f + thickness * 1.9f
        thickness *= 1.32f
    }
    val hinge = Size(size.width * .045f, size.height)
    onDrawBehind {
        drawRect(ink.cloth); drawPath(pages, ink.line)
        drawRect(Color.Black.copy(alpha = .22f), size = hinge)
    }
}

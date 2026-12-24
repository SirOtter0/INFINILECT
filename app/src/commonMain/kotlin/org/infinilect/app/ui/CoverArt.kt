// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.dp
import kotlin.math.sqrt

/* Printed covers: the measure along their lower edge, and the two-ink cover of a
 * publication without artwork. Comics get halftone, books and documents engraved lines. */

/** Width already read, leaving a visible sliver on each side unless the publication is
 * untouched or finished: 1% must not look like 0%, nor 99% like 100%. */
internal fun readingFold(progress: Float, width: Float, sliver: Float): Float {
    val place = if (progress.isNaN()) 0f else progress.coerceIn(0f, 1f)
    if (place == 0f || place == 1f || width <= sliver * 2) return width * place
    return (width * place).coerceIn(sliver, width - sliver)
}

/** Known progress as a flat measure. Callers omit it when progress is unknown. Keeps the
 * progress semantics of the indicator it replaces. */
@Composable
internal fun ReadingPlace(progress: Float, modifier: Modifier = Modifier,
    read: Color = if (MaterialTheme.colors.isLight) ReadingPalette.placeOnPaper else ReadingPalette.place,
    rest: Color = MaterialTheme.colors.onSurface.copy(alpha = .22f)) {
    Spacer(modifier.progressSemantics(progress).drawWithCache {
        val place = readingFold(progress, size.width, 4.dp.toPx())
        onDrawBehind {
            drawRect(rest)
            drawRect(read, size = Size(place, size.height))
        }
    })
}

/** A printed cover has crisp corners; controls are the rounded things in this interface. */
internal val CoverShape = RoundedCornerShape(3.dp)

/** Ground and default second ink. White lettering passes 4.5:1 on every ground. */
internal class CoverInk(val cloth: Color, val line: Color)
internal val coverInks = listOf(
    CoverInk(Color(0xFF00607F), Color(0xFF6FD0EC)),
    CoverInk(Color(0xFFA1004B), Color(0xFFFF9CC4)),
    CoverInk(Color(0xFFAF3A12), Color(0xFFFFB59A)),
    CoverInk(Color(0xFF47308A), Color(0xFFBBA8FF)),
)
/** Any other ink of the set may print over the ground, so covers of one ground still differ. */
internal fun coverSecondInk(seed: Int): Color {
    val ground = seed % coverInks.size
    return coverInks[(ground + 1 + (seed / coverInks.size) % (coverInks.size - 1)) % coverInks.size].line
}

/** Five focus positions. The seed is mixed first: consecutive identities must not share one. */
internal fun coverFold(seed: Int): Float = .26f + ((seed * -1640531527) ushr 16) % 5 * .12f

/** Drawn once per size and seed; no bitmap, cache entry or request. The art stays in the
 * lower half, below the lettering. */
internal fun Modifier.printedCover(seed: Int, comic: Boolean): Modifier = drawWithCache {
    val ground = coverInks[seed % coverInks.size].cloth
    val second = coverSecondInk(seed)
    val focus = Offset(size.width * coverFold(seed), size.height * .80f)
    val radius = size.width * .36f
    val art = if (comic) halftone(size, focus, radius) else engraving(size, focus, radius)
    onDrawBehind { drawRect(ground); drawPath(art, second) }
}

/** Dots on a 45° screen that shrink away from the focus, like the shading of a printed panel. */
private fun halftone(size: Size, focus: Offset, radius: Float) = Path().apply {
    val pitch = size.width / 17f
    val top = size.height * .55f
    var row = 0
    var y = top
    while (y < size.height + pitch) {
        var x = if (row % 2 == 0) 0f else pitch / 2
        while (x < size.width + pitch) {
            val distance = (Offset(x, y) - focus).getDistance() / radius
            // Solid disc, then a fast fall-off that never disappears before the edge.
            val dot = pitch * (if (distance < 1f) .50f else (.40f / (distance * distance)).coerceAtLeast(.05f))
            // Fade the first rows so that the art never touches the lettering.
            val fade = ((y - top) / (size.height * .10f)).coerceIn(0f, 1f)
            if (dot * fade > pitch * .03f) addOval(Rect(Offset(x, y), dot * fade))
            x += pitch
        }
        y += pitch / 2
        row++
    }
}

/** Parallel lines that swell where they cross the focus, as an engraver shades a sphere. */
private fun engraving(size: Size, focus: Offset, radius: Float) = Path().apply {
    val pitch = size.width / 19f
    val steps = 36
    var y = size.height * .57f
    while (y < size.height + pitch) {
        val upper = ArrayList<Offset>(steps + 1)
        val lower = ArrayList<Offset>(steps + 1)
        for (i in 0..steps) {
            val x = size.width * i / steps
            val dx = (x - focus.x) / radius
            val dy = (y - focus.y) / radius
            val inside = (1f - dx * dx - dy * dy).coerceAtLeast(0f)
            val bulge = sqrt(inside)
            val line = y - bulge * pitch * .9f
            val half = pitch * (.055f + .34f * bulge)
            upper += Offset(x, line - half); lower += Offset(x, line + half)
        }
        moveTo(upper[0].x, upper[0].y)
        for (i in 1..steps) lineTo(upper[i].x, upper[i].y)
        for (i in steps downTo 0) lineTo(lower[i].x, lower[i].y)
        close()
        y += pitch
    }
}

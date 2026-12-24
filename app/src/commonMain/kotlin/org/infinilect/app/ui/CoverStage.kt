// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material.LocalContentAlpha
import androidx.compose.material.LocalContentColor
import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.infinilect.core.Publication
import org.infinilect.core.PublicationType

/* The cover being read lights the wall behind it. The light is a 6 by 9 average of the
 * bitmap that is already on screen: no request, decode, cache entry or platform blur. */

internal const val LIGHT_COLUMNS = 6
internal const val LIGHT_ROWS = 9
/** White text needs a backdrop below .183; the margin covers translucent text and filtering. */
private const val LIGHT_LUMINANCE = .09f

/** A cover colour dimmed until white text is legible over it, and otherwise unchanged. */
internal fun stageColor(red: Float, green: Float, blue: Float): Color {
    // Averages lose saturation; restoring a little keeps the light recognisable.
    val grey = red * .2126f + green * .7152f + blue * .0722f
    fun vivid(value: Float) = (grey + (value - grey) * 1.3f).coerceIn(0f, 1f)
    val color = Color(vivid(red), vivid(green), vivid(blue))
    if (color.luminance() <= LIGHT_LUMINANCE) return color
    var low = 0f; var high = 1f
    repeat(12) {
        val middle = (low + high) / 2
        if (Color(color.red * middle, color.green * middle, color.blue * middle).luminance() > LIGHT_LUMINANCE) high = middle else low = middle
    }
    return Color(color.red * low, color.green * low, color.blue * low)
}

private fun lightBitmap(color: (column: Int, row: Int) -> Color): ImageBitmap {
    val light = ImageBitmap(LIGHT_COLUMNS, LIGHT_ROWS)
    val canvas = Canvas(light)
    val paint = Paint().apply { isAntiAlias = false }
    for (row in 0 until LIGHT_ROWS) for (column in 0 until LIGHT_COLUMNS) {
        paint.color = color(column, row)
        canvas.drawRect(Rect(column.toFloat(), row.toFloat(), column + 1f, row + 1f), paint)
    }
    return light
}

/** Reads the shared bitmap once per publication; callers run it away from the UI thread. */
internal fun coverLight(image: ImageBitmap): ImageBitmap {
    val pixels = IntArray(image.width * image.height)
    image.readPixels(pixels)
    val light = stageColors(coverCells(image, pixels))
    return lightBitmap { column, row -> light[row * LIGHT_COLUMNS + column] }
}

/** Dimming alone turns paper and pale yellows into mud. Bright cells lean instead on the
 * colour that dominates the cover, weighted towards its saturated and darker parts. */
internal fun stageColors(cells: List<Color>): List<Color> {
    var red = 0f; var green = 0f; var blue = 0f; var total = 0f
    for (cell in cells) {
        val saturation = maxOf(cell.red, cell.green, cell.blue) - minOf(cell.red, cell.green, cell.blue)
        val weight = saturation * (1f - cell.luminance()) + .02f
        red += cell.red * weight; green += cell.green * weight; blue += cell.blue * weight; total += weight
    }
    val dominant = stageColor(red / total, green / total, blue / total)
    return cells.map { cell ->
        val kept = (LIGHT_LUMINANCE / cell.luminance().coerceAtLeast(.001f)).coerceAtMost(1f)
        lerp(dominant, stageColor(cell.red, cell.green, cell.blue), kept)
    }
}

private fun coverCells(image: ImageBitmap, pixels: IntArray): List<Color> =
    (0 until LIGHT_ROWS * LIGHT_COLUMNS).map { index ->
        val column = index % LIGHT_COLUMNS; val row = index / LIGHT_COLUMNS
        val left = column * image.width / LIGHT_COLUMNS
        val right = ((column + 1) * image.width / LIGHT_COLUMNS).coerceIn(left + 1, maxOf(left + 1, image.width))
        val top = row * image.height / LIGHT_ROWS
        val bottom = ((row + 1) * image.height / LIGHT_ROWS).coerceIn(top + 1, maxOf(top + 1, image.height))
        var red = 0L; var green = 0L; var blue = 0L; var count = 0L
        for (y in top until minOf(bottom, image.height)) for (x in left until minOf(right, image.width)) {
            val color = pixels[y * image.width + x]
            red += color shr 16 and 255; green += color shr 8 and 255; blue += color and 255; count++
        }
        if (count == 0L) ReadingPalette.slate
        else Color(red / 255f / count, green / 255f / count, blue / 255f / count)
    }

/** The same light for a printed cover: its ground, touched by the second ink near the focus. */
internal fun printedLight(seed: Int): ImageBitmap {
    val ground = coverInks[seed % coverInks.size].cloth
    val second = coverSecondInk(seed)
    val focus = coverFold(seed) * LIGHT_COLUMNS
    return lightBitmap { column, row ->
        val x = column + .5f - focus; val y = (row + .5f - LIGHT_ROWS * .8f) / 1.5f
        val color = lerp(ground, second, (.5f - (x * x + y * y) * .07f).coerceIn(0f, .5f))
        // Darker than the ground itself, so that the cover still stands out from its light.
        stageColor(color.red * .62f, color.green * .62f, color.blue * .62f)
    }
}

@Stable
internal class CoverStageState(val coverWidth: Dp) { var light by mutableStateOf<ImageBitmap?>(null) }
/** Null outside a stage, where covers light nothing. */
internal val LocalCoverStage = staticCompositionLocalOf<CoverStageState?> { null }

/** Called by the cover that lights the stage it stands on. */
@Composable
internal fun LightStage(publication: Publication, image: ImageBitmap?) {
    val stage = LocalCoverStage.current ?: return
    LaunchedEffect(stage, publication.id, image) {
        stage.light = if (image == null) printedLight(coverSeed(publication.id)) else withContext(Dispatchers.Default) { coverLight(image) }
    }
}

/** Full light, or with [edge] only its first row: a fixed bar above the stage continues it. */
internal fun Modifier.stageLight(stage: CoverStageState, edge: Boolean = false): Modifier = drawBehind {
    val light = stage.light
    if (light == null) drawRect(ReadingPalette.slate) else drawImage(light, IntOffset.Zero, IntSize(LIGHT_COLUMNS, if (edge) 1 else LIGHT_ROWS),
        IntOffset.Zero, IntSize(size.width.roundToInt(), size.height.roundToInt()), filterQuality = FilterQuality.High)
}

/** Dark roles in both themes, because the light is always dimmed for white text. */
@Composable
internal fun StageTheme(stage: CoverStageState, content: @Composable () -> Unit) {
    val dark = applicationColors(true)
    MaterialTheme(colors = dark, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes) {
        CompositionLocalProvider(LocalCoverStage provides stage, LocalContentColor provides Color.White, LocalContentAlpha provides 1f, content = content)
    }
}

@Composable
internal fun CoverStage(modifier: Modifier = Modifier, coverWidth: Dp = 144.dp, content: @Composable () -> Unit) {
    val stage = remember(coverWidth) { CoverStageState(coverWidth) }
    Box(modifier.stageLight(stage)) { StageTheme(stage, content) }
}

internal val Publication.printsHalftone get() = type == PublicationType.COMIC

// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.covers

import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO
import javax.imageio.stream.MemoryCacheImageInputStream
import kotlinx.coroutines.*
import org.infinilect.app.media.rasterDimensions

import org.infinilect.app.media.Raster

/** At most 96 x 192 x 288 ARGB pixels, 20.25 MiB. */
internal actual val coverEntries: Int = 96

/** Decodes the bounded source once and averages it. ImageIO subsampling keeps one pixel of
 * each block and drops the rest, which turned lettering and halftone into jagged noise. */
internal actual suspend fun decodeCoverThumbnail(bytes: ByteArray, mediaType: String): Raster = withContext(Dispatchers.IO) {
        val (width, height) = rasterDimensions(bytes, mediaType, currentCoroutineContext().job)
        val (outputWidth, outputHeight) = CoverPolicy.size(width, height)
        MemoryCacheImageInputStream(ByteArrayInputStream(bytes)).use { input ->
            val candidates = ImageIO.getImageReadersByFormatName(if (mediaType == "image/png") "PNG" else "JPEG")
            check(candidates.hasNext())
            val reader = candidates.next()
            try {
                reader.setInput(input, true, true) // no metadata tree or filesystem-backed ImageIO cache
                require(reader.getWidth(0) == width && reader.getHeight(0) == height)
                currentCoroutineContext().ensureActive()
                val image = reader.read(0)
                try {
                    currentCoroutineContext().ensureActive()
                    require(image.width == width && image.height == height)
                    averaged(image, outputWidth, outputHeight)
                } finally { image.flush() }
            } finally { reader.dispose() }
        }
}

/** Area average with premultiplied alpha: one source row and one row of sums, no second bitmap. */
private suspend fun averaged(image: BufferedImage, width: Int, height: Int): Raster {
    if (width == image.width && height == image.height)
        return Raster(width, height, image.getRGB(0, 0, width, height, null, 0, width))
    val row = IntArray(image.width)
    val sums = DoubleArray(width * 4)
    val output = IntArray(width * height)
    val stepX = image.width.toDouble() / width
    val stepY = image.height.toDouble() / height
    for (y in 0 until height) {
        currentCoroutineContext().ensureActive()
        sums.fill(0.0)
        val top = y * stepY
        val bottom = minOf(top + stepY, image.height.toDouble())
        var sourceY = top.toInt()
        while (sourceY < bottom) {
            val weightY = minOf(bottom, sourceY + 1.0) - maxOf(top, sourceY.toDouble())
            if (weightY > 0) {
                image.getRGB(0, sourceY, image.width, 1, row, 0, image.width)
                for (x in 0 until width) {
                    val left = x * stepX
                    val right = minOf(left + stepX, image.width.toDouble())
                    var sourceX = left.toInt()
                    while (sourceX < right) {
                        val weight = weightY * (minOf(right, sourceX + 1.0) - maxOf(left, sourceX.toDouble()))
                        if (weight > 0) {
                            val color = row[sourceX]
                            val alpha = (color ushr 24) * weight
                            sums[x * 4] += alpha
                            sums[x * 4 + 1] += (color shr 16 and 255) * alpha
                            sums[x * 4 + 2] += (color shr 8 and 255) * alpha
                            sums[x * 4 + 3] += (color and 255) * alpha
                        }
                        sourceX++
                    }
                }
            }
            sourceY++
        }
        for (x in 0 until width) {
            val alpha = sums[x * 4]
            if (alpha <= 0) continue
            fun channel(value: Double) = (value + .5).toInt().coerceIn(0, 255)
            output[y * width + x] = (channel(alpha / (stepX * stepY)) shl 24) or (channel(sums[x * 4 + 1] / alpha) shl 16) or
                (channel(sums[x * 4 + 2] / alpha) shl 8) or channel(sums[x * 4 + 3] / alpha)
        }
    }
    return Raster(width, height, output)
}

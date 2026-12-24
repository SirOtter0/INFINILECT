// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.reader.pdf

import java.nio.file.Path
import javax.imageio.ImageIO
import org.apache.pdfbox.io.RandomAccessReadBufferedFile
import org.apache.pdfbox.pdfparser.PDFParser
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException
import org.apache.pdfbox.pdmodel.graphics.image.PDImage
import org.apache.pdfbox.pdmodel.graphics.image.PDInlineImage
import org.apache.pdfbox.cos.*
import org.apache.pdfbox.rendering.*
import org.apache.pdfbox.contentstream.operator.Operator
import org.infinilect.core.*

/** File-backed buffered random access, strict parsing, no mapping or full-source byte array.
 * All PDFBox/Java2D state lives here and is used under FilePdfPreparer's IO gate. */
internal actual fun platformPdfEngine(): PdfEngine = PdfEngine { path -> DesktopPdfEngineDocument(path) }

private class DesktopPdfEngineDocument(path: Path) : PdfEngineDocument {
    private val document: PDDocument
    private val renderer: PDFRenderer
    override val pages: List<PdfPageGeometry>
    init {
        val input = RandomAccessReadBufferedFile(path.toFile())
        val opened = try { PDFParser(input).parse(false) }
        catch (error: Throwable) {
            input.close()
            if (error is LinkageError && error.message?.contains("bouncycastle",ignoreCase=true) == true) throw PdfException(PdfFailure.ENCRYPTED)
            if (error is Error) throw error
            throw PdfException(if (error is InvalidPasswordException) PdfFailure.ENCRYPTED else PdfFailure.MALFORMED)
        }
        try {
            // No password UI, including documents decryptable with an empty password.
            if (opened.isEncrypted) throw PdfException(PdfFailure.ENCRYPTED)
            PdfLimits.pageCount(opened.numberOfPages)
            pages = List(opened.numberOfPages) { index ->
                val page = opened.getPage(index)
                val box = page.cropBox
                val width = box.width.toDouble(); val height = box.height.toDouble()
                PdfLimits.geometry(width,height)
                val unit = page.userUnit.toDouble()
                if (!unit.isFinite() || unit <= 0) throw PdfException(PdfFailure.GEOMETRY)
                PdfLimits.geometry(width * unit,height * unit)
                if (!box.lowerLeftX.isFinite() || !box.lowerLeftY.isFinite() ||
                    !box.upperRightX.isFinite() || !box.upperRightY.isFinite()) throw PdfException(PdfFailure.GEOMETRY)
                val rotated = page.rotation == 90 || page.rotation == 270
                PdfPageGeometry((if (rotated) height else width) * unit,(if (rotated) width else height) * unit)
            }
            renderer = object : PDFRenderer(opened) {
                override fun createPageDrawer(parameters: PageDrawerParameters): PageDrawer =
                    object : PageDrawer(parameters) {
                        init { setAnnotationFilter { false } }
                        override fun processOperator(operator: Operator, operands: MutableList<COSBase>) {
                            if (operator.name == "BI") operator.imageParameters?.let { checkImageCodecs(it, inline = true) }
                            super.processOperator(operator,operands)
                        }
                        override fun drawImage(image: PDImage) {
                            // PDFBox otherwise logs absent optional codecs and can omit an image.
                            val inline = image is PDInlineImage
                            checkImageCodecs(image.cosObject, inline)
                            val width = image.width.toLong()
                            val height = image.height.toLong()
                            checkImageDimensions(width, height, sourcePixelLimit(image.cosObject, inline))
                            // Default color spaces and embedded ICC profiles can replace the declared
                            // components. An XObject's samples are still encoded at this point.
                            if (width * height > PDF_IMAGE_MAX_PIXELS && !image.isStencil &&
                                image.colorSpace.numberOfComponents > 3) throw PdfException(PdfFailure.LIMIT)
                            super.drawImage(image)
                        }
                    }
            }.apply { isSubsamplingAllowed = true; setAnnotationsFilter { false } }
            document = opened
        } catch (error: Throwable) {
            opened.close()
            if (error is PdfException || error is Error) throw error
            throw PdfException(PdfFailure.MALFORMED)
        }
    }
    override fun render(index: Int, size: PdfRenderSize): PdfRaster {
        if (index !in pages.indices) throw PdfException(PdfFailure.PAGE_INDEX)
        PdfLimits.output(size.width,size.height)
        val geometry = pages[index]
        // Round scale down; PDFBox floors width*scale and height*scale before allocation.
        val page = document.getPage(index)
        checkResourceCodecs(page.resources?.cosObject)
        val requestedScale = (minOf(size.width / geometry.widthPoints,size.height / geometry.heightPoints) * page.userUnit).toFloat()
        if (!requestedScale.isFinite() || requestedScale <= 0) throw PdfException(PdfFailure.GEOMETRY)
        val scale = Math.nextDown(requestedScale)
        val width = maxOf(1,kotlin.math.floor((page.cropBox.width * scale).toDouble()).toInt())
        val height = maxOf(1,kotlin.math.floor((page.cropBox.height * scale).toDouble()).toInt())
        PdfLimits.output(width,height) // Match PDFBox's allocation arithmetic before calling it.
        val image = try { renderer.renderImage(index,scale,ImageType.RGB,RenderDestination.VIEW) }
        catch (error: PdfException) { throw error }
        catch (_: Exception) { throw PdfException(PdfFailure.RENDER) }
        try {
            PdfLimits.output(image.width,image.height)
            if (image.width > size.width || image.height > size.height) throw PdfException(PdfFailure.RENDER)
            val actual = PdfRenderSize(image.width,image.height)
            return PdfRaster(actual,image.getRGB(0,0,image.width,image.height,null,0,image.width))
        } finally { image.flush() }
    }
    override fun close() { document.close() }
}

// Source image limits are independent of the much smaller page raster. A 25 MP
// image accommodates ordinary 300 dpi A3 scans while bounding declared geometry.
private const val PDF_IMAGE_MAX_SIDE = 16_384L
private const val PDF_IMAGE_MAX_PIXELS = 25_000_000L
// A4 and Letter scans at 600 dpi need up to 34.8 MP. Only simple images get this allowance.
private const val PDF_SCAN_MAX_PIXELS = 36_000_000L
private val scanFilters = setOf(COSName.FLATE_DECODE, COSName.LZW_DECODE, COSName.CCITTFAX_DECODE, COSName.DCT_DECODE)

/** Chosen from the dictionary alone, before decoding. Missing, invalid or unusual values keep
 * the ordinary limit, and so do inline images: PDFBox decodes those while constructing them.
 * This bounds declared geometry only. It does not bound decompressed bytes or process memory. */
private fun sourcePixelLimit(image: COSDictionary, inline: Boolean, mask: Boolean = false): Long =
    if (!inline && isSimpleScan(image, mask)) PDF_SCAN_MAX_PIXELS else PDF_IMAGE_MAX_PIXELS

private fun isSimpleScan(image: COSDictionary, mask: Boolean): Boolean {
    val filter = image.getDictionaryObject(COSName.FILTER)
    val filters = if (filter is COSArray) (0 until filter.size()).map { filter.getObject(it) } else listOfNotNull(filter)
    if (filters.size > 1 || filters.any { it !in scanFilters }) return false
    val bits = image.getDictionaryObject(COSName.BITS_PER_COMPONENT)
    val space = image.getDictionaryObject(COSName.COLORSPACE, COSName.CS)
    if (image.getDictionaryObject(COSName.IMAGE_MASK) == COSBoolean.TRUE)
        return (bits == null || (bits as? COSInteger)?.longValue() == 1L) && (space == null || space == COSName.DEVICEGRAY)
    if ((bits as? COSInteger)?.longValue() !in setOf(1L, 2L, 4L, 8L)) return false
    // PDFBox decodes masks without calling drawImage, and an ICC profile can override /N. It also
    // resolves masks without page resources, so only DeviceGray is certain to stay at one component.
    if (mask) return space == COSName.DEVICEGRAY
    // A color-key mask selects PDFBox's slower path with additional full-size buffers.
    if (image.getDictionaryObject(COSName.MASK) is COSArray) return false
    return space == COSName.DEVICEGRAY || space == COSName.DEVICERGB || isSimpleIccSpace(space)
}

/** Other array color spaces carry operands this check does not validate, so they are not accepted. */
private fun isSimpleIccSpace(space: COSBase?): Boolean {
    if (space !is COSArray || space.size() != 2 || space.getObject(0) != COSName.ICCBASED) return false
    val components = (space.getObject(1) as? COSStream)?.getDictionaryObject(COSName.N) as? COSInteger
    return components?.longValue() == 1L || components?.longValue() == 3L
}

private fun checkImageDimensions(width: Long?, height: Long?, maxPixels: Long) {
    if (width != null && width !in 1..PDF_IMAGE_MAX_SIDE ||
        height != null && height !in 1..PDF_IMAGE_MAX_SIDE ||
        width != null && height != null && width * height > maxPixels
    ) throw PdfException(PdfFailure.LIMIT)
}

/** Include image masks: PDFBox can decode them inside getImage without drawImage callbacks. */
private fun checkImageCodecs(image: COSDictionary, inline: Boolean = false) {
    val visited = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<COSDictionary,Boolean>())
    fun inspect(dictionary:COSDictionary,depth:Int) {
        if (depth > 16 || visited.size >= 32) throw PdfException(PdfFailure.LIMIT)
        if (!visited.add(dictionary)) throw PdfException(PdfFailure.MALFORMED)
        fun dimension(full: COSName, short: COSName): Long? {
            val value = dictionary.getDictionaryObject(full, short) ?: return null
            return (value as? COSInteger)?.longValue() ?: throw PdfException(PdfFailure.MALFORMED)
        }
        checkImageDimensions(dimension(COSName.WIDTH, COSName.W), dimension(COSName.HEIGHT, COSName.H),
            sourcePixelLimit(dictionary, inline, mask = depth > 0))
        val filter=dictionary.getDictionaryObject(COSName.FILTER)
        val names=when(filter) {
            is COSName -> listOf(filter)
            is COSArray -> {
                if (filter.size() > 16) throw PdfException(PdfFailure.LIMIT)
                (0 until filter.size()).map { filter.getObject(it) }
            }
            else -> emptyList()
        }
        if (COSName.JBIG2_DECODE in names && !ImageIO.getImageReadersByFormatName("JBIG2").hasNext() ||
            COSName.JPX_DECODE in names && !ImageIO.getImageReadersByFormatName("JPEG2000").hasNext())
            throw PdfException(PdfFailure.CODEC)
        for (key in listOf(COSName.MASK,COSName.SMASK))
            (dictionary.getDictionaryObject(key) as? COSDictionary)?.let { inspect(it,depth+1) }
    }
    inspect(image,0)
}

/** Preflight before PDImageXObject construction: JPX without an explicit color space
 * may request its decoder during construction, before drawImage is called. Check
 * reachable resource dictionaries conservatively, including forms/patterns/soft masks. */
private fun checkResourceCodecs(resources: COSDictionary?) {
    val visited=java.util.Collections.newSetFromMap(java.util.IdentityHashMap<COSDictionary,Boolean>())
    var entries=0
    fun inspect(resource:COSDictionary?,depth:Int) {
        if (resource == null || !visited.add(resource)) return
        if (depth > 16 || visited.size > 1024) throw PdfException(PdfFailure.LIMIT)
        for (category in listOf(COSName.XOBJECT,COSName.PATTERN,COSName.EXT_G_STATE)) {
            val values=resource.getDictionaryObject(category) as? COSDictionary ?: continue
            for (key in values.keySet()) {
                if (++entries > 4096) throw PdfException(PdfFailure.LIMIT)
                val value=values.getDictionaryObject(key) as? COSDictionary ?: continue
                if (value.getCOSName(COSName.SUBTYPE) == COSName.IMAGE) checkImageCodecs(value)
                inspect(value.getDictionaryObject(COSName.RESOURCES) as? COSDictionary,depth+1)
                val mask=value.getDictionaryObject(COSName.SMASK) as? COSDictionary
                val group=mask?.getDictionaryObject(COSName.G) as? COSDictionary
                inspect(group?.getDictionaryObject(COSName.RESOURCES) as? COSDictionary,depth+1)
            }
        }
    }
    inspect(resources,0)
}

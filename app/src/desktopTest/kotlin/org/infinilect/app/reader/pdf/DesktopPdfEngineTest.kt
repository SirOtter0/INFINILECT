// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.reader.pdf

import java.awt.color.ColorSpace
import java.awt.color.ICC_Profile
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.util.zip.DeflaterOutputStream
import java.nio.file.Files
import javax.imageio.ImageIO
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.cos.*
import org.apache.pdfbox.pdmodel.PDResources
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.common.PDRectangle
import org.apache.pdfbox.pdmodel.common.PDStream
import org.apache.pdfbox.pdmodel.graphics.image.CCITTFactory
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject
import org.apache.pdfbox.pdmodel.encryption.AccessPermission
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import org.infinilect.core.*
import kotlin.test.*

class DesktopPdfEngineTest {
    private fun <T> withPdf(bytes:ByteArray,action:(PdfEngineDocument)->T):T {
        val directory=Files.createTempDirectory("pdf-engine-test")
        val file=Files.write(directory.resolve("owned.pdf"),bytes)
        try {
            val document=platformPdfEngine().open(file)
            try { return action(document) } finally { document.close() }
        } finally { Files.deleteIfExists(file);Files.deleteIfExists(directory) }
    }
    @Test fun realSingleAndMultiPageRenderWithoutNativeDependencies() {
        for (count in listOf(1,3)) repeat(3) {
            withPdf(smallPdf(count)) { document ->
                assertEquals(count,document.pages.size)
                val raster=document.render(count-1,document.pages.last().fit(256,256))
                try {
                    PdfLimits.output(raster.size.width,raster.size.height)
                    assertTrue(raster.argb.any { it != -1 }) // Real page content, not a blank placeholder.
                } finally { raster.close() }
            }
        }
    }
    @Test fun fakeMalformedAndTruncatedInputIsControlled() {
        for (bytes in listOf("%PDF definitely not a document".encodeToByteArray(),smallPdf().copyOf(80),byteArrayOf(0,1,2)))
            assertEquals(PdfFailure.MALFORMED,assertFailsWith<PdfException>{withPdf(bytes){}}.failure)
    }
    @Test fun rejectsPageCountAndGeometryBeforeRendering() {
        assertEquals(PdfFailure.LIMIT,assertFailsWith<PdfException>{withPdf(smallPdf(2049)){}}.failure)
        for ((w,h) in listOf(0 to 792,14401 to 792,900 to 100))
            assertEquals(PdfFailure.GEOMETRY,assertFailsWith<PdfException>{withPdf(smallPdf(width=w,height=h)){}}.failure)
        assertFailsWith<PdfException>{withPdf(smallPdf(0)){}}
    }
    @Test fun invalidIndexAndExtremeOutputAreControlled() {
        withPdf(smallPdf()) { document ->
            assertEquals(PdfFailure.PAGE_INDEX,assertFailsWith<PdfException>{document.render(-1,PdfRenderSize(1,1))}.failure)
            assertEquals(PdfFailure.PAGE_INDEX,assertFailsWith<PdfException>{document.render(1,PdfRenderSize(1,1))}.failure)
            val raster=document.render(0,document.pages[0].fit())
            try { assertTrue(raster.argb.size <= PdfLimits.PIXELS) } finally { raster.close() }
        }
    }
    @Test fun passwordsAndEmptyPasswordEncryptionAreRejected() {
        for(password in listOf("secret","")) {
            val file=Files.createTempFile("pdf-password-test",".pdf")
            try {
                PDDocument().use { pdf ->
                    pdf.addPage(PDPage())
                    pdf.protect(StandardProtectionPolicy("owner",password,AccessPermission()))
                    pdf.save(file.toFile())
                }
                assertEquals(PdfFailure.ENCRYPTED,assertFailsWith<PdfException>{platformPdfEngine().open(file)}.failure)
            } finally { Files.deleteIfExists(file) }
        }
    }
    @Test fun declaresBoundedImageGeometryBeforeDecodingResources() {
        fun pdfWithImageResource(width: Int, height: Int): ByteArray = ByteArrayOutputStream().use { output ->
            PDDocument().use { pdf ->
                val page = PDPage()
                val image = LosslessFactory.createFromImage(pdf, BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB))
                image.cosObject.setInt(COSName.WIDTH, width)
                image.cosObject.setInt(COSName.HEIGHT, height)
                // No page operation draws this resource. The fixture only exercises metadata preflight.
                page.resources = PDResources().also { it.add(image) }
                pdf.addPage(page)
                pdf.save(output)
            }
            output.toByteArray()
        }
        withPdf(pdfWithImageResource(1, 1)) { document ->
            document.render(0, PdfRenderSize(128, 128)).close()
        }
        // 5000 x 5001 is within the scan allowance; imagesOutsideTheScanAllowanceKeepTheOrdinaryLimit covers it.
        for ((width, height) in listOf(6_000 to 6_001, 16_385 to 1, 0 to 1)) {
            withPdf(pdfWithImageResource(width, height)) { document ->
                assertEquals(PdfFailure.LIMIT, assertFailsWith<PdfException> {
                    document.render(0, PdfRenderSize(128, 128)).close()
                }.failure)
            }
        }
    }

    @Test fun boundsInlineImagesAndSoftMasksBeforeDecoding() {
        for (width in listOf(1, 16_385)) {
            for (inline in listOf(true, false)) {
                val output = ByteArrayOutputStream()
                PDDocument().use { pdf ->
                    val page = PDPage()
                    pdf.addPage(page)
                    if (inline) {
                        val contents = PDStream(pdf)
                        contents.createOutputStream().use {
                            it.write("q 64 0 0 64 32 32 cm BI /W $width /H 1 /BPC 8 /CS /G ID\nX\nEI Q\n".encodeToByteArray())
                        }
                        page.setContents(contents)
                    } else {
                        val image = LosslessFactory.createFromImage(pdf, BufferedImage(1, 1, BufferedImage.TYPE_BYTE_GRAY))
                        val mask = LosslessFactory.createFromImage(pdf, BufferedImage(1, 1, BufferedImage.TYPE_BYTE_GRAY))
                        mask.cosObject.setInt(COSName.WIDTH, width)
                        image.cosObject.setItem(COSName.SMASK, mask.cosObject)
                        PDPageContentStream(pdf, page).use { it.drawImage(image, 32f, 32f, 64f, 64f) }
                    }
                    pdf.save(output)
                }
                withPdf(output.toByteArray()) { document ->
                    val render = { document.render(0, PdfRenderSize(128, 128)).close() }
                    if (width == 1) render()
                    else assertEquals(PdfFailure.LIMIT, assertFailsWith<PdfException> { render() }.failure)
                }
            }
        }
    }

    /** Declares geometry on a 1 x 1 stream that no page operation draws: only the preflight sees it. */
    private fun preflight(width: Int, height: Int, asMask: Boolean = false, edit: (PDDocument, COSStream) -> Unit): PdfFailure? {
        val output = ByteArrayOutputStream()
        PDDocument().use { pdf ->
            val page = PDPage()
            val image = LosslessFactory.createFromImage(pdf, BufferedImage(1, 1, BufferedImage.TYPE_BYTE_GRAY))
            val owner = LosslessFactory.createFromImage(pdf, BufferedImage(1, 1, BufferedImage.TYPE_BYTE_GRAY))
            image.cosObject.setInt(COSName.WIDTH, width)
            image.cosObject.setInt(COSName.HEIGHT, height)
            edit(pdf, image.cosObject)
            if (asMask) owner.cosObject.setItem(COSName.SMASK, image.cosObject)
            page.resources = PDResources().also { it.add(if (asMask) owner else image) }
            pdf.addPage(page)
            pdf.save(output)
        }
        return withPdf(output.toByteArray()) { document ->
            try { document.render(0, PdfRenderSize(64, 64)).close(); null } catch (error: PdfException) { error.failure }
        }
    }
    private fun array(vararg items: COSBase) = COSArray().also { array -> items.forEach(array::add) }
    private fun iccBased(pdf: PDDocument, components: COSBase?) =
        array(COSName.ICCBASED, pdf.document.createCOSStream().also { it.setItem(COSName.N, components) })
    private fun space(value: COSBase): (PDDocument, COSStream) -> Unit = { _, image -> image.setItem(COSName.COLORSPACE, value) }
    private fun bits(value: COSBase?): (PDDocument, COSStream) -> Unit = { _, image -> image.setItem(COSName.BITS_PER_COMPONENT, value) }

    @Test fun simpleImagesUseTheScanAllowanceUpToItsBoundary() {
        val simple = mapOf<String, (PDDocument, COSStream) -> Unit>(
            "gray 8" to { _, _ -> },
            "gray 1" to bits(COSInteger.get(1)),
            "rgb 8" to space(COSName.DEVICERGB),
            "icc rgb" to { pdf, image -> image.setItem(COSName.COLORSPACE, iccBased(pdf, COSInteger.get(3))) },
            "icc gray" to { pdf, image -> image.setItem(COSName.COLORSPACE, iccBased(pdf, COSInteger.get(1))) },
            "indirect color space" to space(COSObject(COSName.DEVICERGB, COSObjectKey(900, 0))),
            "indirect bits" to bits(COSObject(COSInteger.get(8), COSObjectKey(901, 0))),
            "filter array" to { _, image -> image.setItem(COSName.FILTER, array(COSName.FLATE_DECODE)) },
            "indirect filter in array" to { _, image ->
                image.setItem(COSName.FILTER, array(COSObject(COSName.FLATE_DECODE, COSObjectKey(902, 0))))
            },
            "stencil without bits" to { _, image ->
                image.setBoolean(COSName.IMAGE_MASK, true)
                image.removeItem(COSName.BITS_PER_COMPONENT)
                image.removeItem(COSName.COLORSPACE)
            },
        )
        for ((name, edit) in simple) {
            assertNull(preflight(6_000, 6_000, edit = edit), name)
            assertEquals(PdfFailure.LIMIT, preflight(6_000, 6_001, edit = edit), name)
            assertEquals(PdfFailure.LIMIT, preflight(16_385, 1, edit = edit), name)
        }
    }

    @Test fun imagesOutsideTheScanAllowanceKeepTheOrdinaryLimit() {
        val ordinary = mapOf<String, (PDDocument, COSStream) -> Unit>(
            "cmyk" to space(COSName.DEVICECMYK),
            "separation" to space(array(COSName.SEPARATION, COSName.getPDFName("Spot"), COSName.DEVICERGB, COSDictionary())),
            "icc cmyk" to { pdf, image -> image.setItem(COSName.COLORSPACE, iccBased(pdf, COSInteger.get(4))) },
            "icc without components" to { pdf, image -> image.setItem(COSName.COLORSPACE, iccBased(pdf, null)) },
            "icc without stream" to space(array(COSName.ICCBASED)),
            "icc with a dictionary" to space(array(COSName.ICCBASED, COSDictionary().also { it.setInt(COSName.N, 3) })),
            "icc with extra operands" to { pdf, image ->
                image.setItem(COSName.COLORSPACE, iccBased(pdf, COSInteger.get(3)).also { it.add(COSInteger.get(0)) })
            },
            "indexed" to space(array(COSName.INDEXED, COSName.DEVICERGB, COSInteger.get(0), COSString(ByteArray(3)))),
            "indexed without operands" to space(array(COSName.INDEXED)),
            "indexed over cmyk" to space(array(COSName.INDEXED, COSName.DEVICECMYK, COSInteger.get(0), COSString(ByteArray(4)))),
            "calibrated gray" to space(array(COSName.CALGRAY, COSDictionary())),
            "calibrated rgb" to space(array(COSName.CALRGB, COSDictionary())),
            "device name in an array" to space(array(COSName.DEVICERGB)),
            "missing color space" to { _, image -> image.removeItem(COSName.COLORSPACE) },
            "unresolved color space" to space(COSName.getPDFName("Named")),
            "empty color space" to space(array()),
            "wrong type of color space" to space(COSInteger.get(3)),
            "16 bits" to bits(COSInteger.get(16)),
            "missing bits" to { _, image -> image.removeItem(COSName.BITS_PER_COMPONENT) },
            "real bits" to bits(COSFloat(8f)),
            "undefined bits" to bits(COSInteger.get(3)),
            "color key" to { _, image -> image.setItem(COSName.MASK, array(COSInteger.get(0), COSInteger.get(0))) },
            "filter chain" to { _, image -> image.setItem(COSName.FILTER, array(COSName.FLATE_DECODE, COSName.ASCII_HEX_DECODE)) },
            "unlisted filter" to { _, image -> image.setItem(COSName.FILTER, COSName.RUN_LENGTH_DECODE) },
            "indirect unlisted filter" to { _, image ->
                image.setItem(COSName.FILTER, array(COSObject(COSName.RUN_LENGTH_DECODE, COSObjectKey(903, 0))))
            },
            "stencil with 8 bits" to { _, image -> image.setBoolean(COSName.IMAGE_MASK, true) },
            "stencil with a color space" to { _, image ->
                image.setBoolean(COSName.IMAGE_MASK, true)
                image.removeItem(COSName.BITS_PER_COMPONENT)
                image.setItem(COSName.COLORSPACE, COSName.DEVICECMYK)
            },
        )
        for ((name, edit) in ordinary) {
            assertNull(preflight(5_000, 5_000, edit = edit), name)
            assertEquals(PdfFailure.LIMIT, preflight(5_000, 5_001, edit = edit), name)
        }
    }

    @Test fun masksUseTheScanAllowanceOnlyWhenTheyMustStayGray() {
        val stencil = { space: COSBase? -> { _: PDDocument, image: COSStream ->
            image.setBoolean(COSName.IMAGE_MASK, true)
            image.setInt(COSName.BITS_PER_COMPONENT, 1)
            image.setItem(COSName.COLORSPACE, space)
        } }
        for (edit in listOf<(PDDocument, COSStream) -> Unit>({ _, _ -> }, stencil(null))) {
            assertNull(preflight(6_000, 6_000, asMask = true, edit = edit))
            assertEquals(PdfFailure.LIMIT, preflight(6_000, 6_001, asMask = true, edit = edit))
        }
        val uncertain = mapOf<String, (PDDocument, COSStream) -> Unit>(
            "rgb" to space(COSName.DEVICERGB),
            "16 bits" to bits(COSInteger.get(16)),
            "icc gray" to { pdf, image -> image.setItem(COSName.COLORSPACE, iccBased(pdf, COSInteger.get(1))) },
            "calibrated gray" to space(array(COSName.CALGRAY, COSDictionary())),
            "stencil with cmyk" to stencil(COSName.DEVICECMYK),
        )
        for ((name, edit) in uncertain) {
            assertNull(preflight(5_000, 5_000, asMask = true, edit = edit), name)
            assertEquals(PdfFailure.LIMIT, preflight(5_000, 5_001, asMask = true, edit = edit), name)
        }
    }

    /** The PDFBox behavior the mask rule depends on. A library update that changes it must fail here. */
    @Test fun pdfBoxResolvesMaskColorSpacesAsTheScanAllowanceAssumes() {
        PDDocument().use { pdf ->
            val resources = PDResources().also { it.cosObject.setItem(COSName.COLORSPACE,
                COSDictionary().also { spaces -> spaces.setItem(COSName.DEFAULT_GRAY, COSName.DEVICECMYK) }) }
            fun image(space: COSBase) = LosslessFactory.createFromImage(pdf, BufferedImage(1, 1, BufferedImage.TYPE_BYTE_GRAY))
                .cosObject.also { it.setItem(COSName.COLORSPACE, space) }
            fun owner(space: COSBase) = PDImageXObject(PDStream(image(COSName.DEVICEGRAY).also { it.setItem(COSName.SMASK, image(space)) }), resources)
            val gray = owner(COSName.DEVICEGRAY)
            assertEquals(4, gray.colorSpace.numberOfComponents) // The substitution applies to the image...
            assertEquals(1, gray.softMask.colorSpace.numberOfComponents) // ...but not to its mask.
            val profile = pdf.document.createCOSStream().also { stream ->
                stream.setInt(COSName.N, 1)
                stream.createOutputStream().use { it.write(ICC_Profile.getInstance(ColorSpace.CS_sRGB).data) }
            }
            // The embedded profile overrides /N 1, which is why ICC masks keep the ordinary limit.
            assertEquals(3, owner(array(COSName.ICCBASED, profile)).softMask.colorSpace.numberOfComponents)
        }
    }

    private fun drawnPage(content: String, resources: (PDDocument, PDResources) -> Unit = { _, _ -> }): ByteArray {
        val output = ByteArrayOutputStream()
        PDDocument().use { pdf ->
            val page = PDPage(PDRectangle.A4)
            page.resources = PDResources().also { resources(pdf, it) }
            page.setContents(PDStream(pdf).also { stream -> stream.createOutputStream().use { it.write(content.encodeToByteArray()) } })
            pdf.addPage(page)
            pdf.save(output)
        }
        return output.toByteArray()
    }
    /** Encodes rows directly, so the fixture never holds the decoded scan. Alternate bands of rows are black. */
    private fun scan(pdf: PDDocument, width: Int, height: Int, components: Int, colorSpace: COSName): COSStream =
        pdf.document.createCOSStream().also { image ->
            val black = ByteArray(width * components)
            val white = ByteArray(width * components) { -1 }
            image.createRawOutputStream().use { raw ->
                DeflaterOutputStream(raw).use { for (y in 0 until height) it.write(if (y / 64 % 2 == 0) black else white) }
            }
            image.setItem(COSName.TYPE, COSName.XOBJECT)
            image.setItem(COSName.SUBTYPE, COSName.IMAGE)
            image.setItem(COSName.FILTER, COSName.FLATE_DECODE)
            image.setInt(COSName.WIDTH, width)
            image.setInt(COSName.HEIGHT, height)
            image.setInt(COSName.BITS_PER_COMPONENT, 8)
            image.setItem(COSName.COLORSPACE, colorSpace)
        }
    private fun PDResources.image(image: COSStream) = cosObject.setItem(COSName.XOBJECT, COSDictionary().also { it.setItem("Im", image) })
    private fun assertDrawsInk(bytes: ByteArray) = withPdf(bytes) { document ->
        val raster = document.render(0, PdfRenderSize(256, 256))
        try { assertTrue(raster.argb.count { it and 0xff < 128 } > raster.argb.size / 20) } finally { raster.close() }
    }

    @Test fun inlineImagesNeverUseTheScanAllowance() {
        // Unabbreviated keys are also read by PDFBox and would otherwise match the allowance.
        for (keys in listOf("/W 5000 /BPC 1 /CS /G /H", "/Width 5000 /BitsPerComponent 1 /ColorSpace /DeviceGray /Height")) {
            fun inline(height: Int) = drawnPage("q 64 0 0 64 32 32 cm BI $keys $height ID\nX\nEI Q\n")
            withPdf(inline(5_000)) { it.render(0, PdfRenderSize(64, 64)).close() }
            withPdf(inline(5_001)) { document ->
                assertEquals(PdfFailure.LIMIT, assertFailsWith<PdfException> { document.render(0, PdfRenderSize(64, 64)) }.failure)
            }
        }
    }

    @Test fun resolvedComponentsOverrideTheDeclaredColorSpace() {
        fun page(height: Int) = drawnPage("q 64 0 0 64 32 32 cm /Im Do Q\n") { pdf, resources ->
            resources.cosObject.setItem(COSName.COLORSPACE, COSDictionary().also { it.setItem(COSName.DEFAULT_RGB, COSName.DEVICECMYK) })
            resources.image(scan(pdf, 1, 1, 3, COSName.DEVICERGB).also {
                it.setInt(COSName.WIDTH, 5_000)
                it.setInt(COSName.HEIGHT, height)
            })
        }
        withPdf(page(5_000)) { it.render(0, PdfRenderSize(64, 64)).close() }
        withPdf(page(5_001)) { document ->
            assertEquals(PdfFailure.LIMIT, assertFailsWith<PdfException> { document.render(0, PdfRenderSize(64, 64)) }.failure)
        }
    }

    @Test fun rendersA4ScansAt600Dpi() {
        val place = "q 595 0 0 842 0 0 cm /Im Do Q\n"
        for (stencil in listOf(false, true)) assertDrawsInk(drawnPage(place) { pdf, resources ->
            val page = BufferedImage(4_961, 7_016, BufferedImage.TYPE_BYTE_BINARY)
            val image = try { CCITTFactory.createFromImage(pdf, page) } finally { page.flush() }
            if (stencil) {
                image.cosObject.setBoolean(COSName.IMAGE_MASK, true)
                image.cosObject.removeItem(COSName.COLORSPACE)
            }
            resources.image(image.cosObject)
        })
        assertDrawsInk(drawnPage(place) { pdf, resources ->
            resources.image(scan(pdf, 4_961, 7_016, 3, COSName.DEVICERGB))
        })
        assertDrawsInk(drawnPage(place) { pdf, resources ->
            resources.image(scan(pdf, 4_961, 7_016, 1, COSName.DEVICEGRAY).also { image ->
                image.setItem(COSName.SMASK, scan(pdf, 4_961, 7_016, 1, COSName.DEVICEGRAY).also {
                    it.setItem(COSName.DECODE, array(COSInteger.get(1), COSInteger.get(0)))
                })
            })
        })
    }

    @Test fun rendersAnA3ScanAt300DpiWithinTheDisplayBudget() {
        val output = ByteArrayOutputStream()
        PDDocument().use { pdf ->
            val page = PDPage(PDRectangle.A3)
            pdf.addPage(page)
            val scan = BufferedImage(3508, 4961, BufferedImage.TYPE_BYTE_BINARY)
            val image = try { CCITTFactory.createFromImage(pdf, scan) } finally { scan.flush() }
            PDPageContentStream(pdf, page).use { it.drawImage(image, 0f, 0f, page.mediaBox.width, page.mediaBox.height) }
            pdf.save(output)
        }
        withPdf(output.toByteArray()) { document ->
            val raster = document.render(0, PdfRenderSize(256, 256))
            try {
                assertTrue(raster.argb.any { it != -1 })
                assertTrue(raster.argb.size <= 256 * 256)
            } finally { raster.close() }
        }
    }

    @Test fun missingOptionalCodecsFailInsteadOfDroppingDrawnImages() {
        for((filter,format) in listOf("JBIG2Decode" to "JBIG2","JPXDecode" to "JPEG2000")) {
            if(ImageIO.getImageReadersByFormatName(format).hasNext()) continue
            for(explicitColor in listOf(true,false)) withPdf(smallPdf(imageFilter=filter,explicitImageColor=explicitColor)) { document ->
                assertEquals(PdfFailure.CODEC,assertFailsWith<PdfException>{document.render(0,PdfRenderSize(128,128))}.failure)
            }
        }
    }
}

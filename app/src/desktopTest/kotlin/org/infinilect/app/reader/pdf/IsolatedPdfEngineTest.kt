// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.reader.pdf

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.zip.DeflaterOutputStream
import kotlin.concurrent.thread
import kotlinx.coroutines.*
import org.apache.pdfbox.cos.*
import org.apache.pdfbox.pdmodel.*
import org.apache.pdfbox.pdmodel.common.*
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject
import org.infinilect.core.*
import kotlin.test.*

/** Uses real child processes. The waits are generous bounds for slow hosts, not expected times. */
class IsolatedPdfEngineTest {
    private val directory = Files.createTempDirectory("pdf-isolated-test")
    private val started = CopyOnWriteArrayList<ProcessHandle>()
    private val size = PdfRenderSize(128,128)
    @AfterTest fun nothingIsLeftBehind() {
        try { started.forEach { assertFalse(it.isAlive,"A PDF process outlived its document") } }
        finally { started.forEach { it.destroyForcibly() }; directory.toFile().deleteRecursively() }
    }

    private fun engine(heap: Int = 1024, renderMillis: Long = 120_000, cancelMillis: Long = 1_000) =
        IsolatedPdfEngine(heap,renderMillis = renderMillis,cancelMillis = cancelMillis) { started.add(it) }
    private fun <T> IsolatedPdfEngine.use(bytes: ByteArray, action: (PdfEngineDocument) -> T): T {
        val document = open(Files.write(Files.createTempFile(directory,"owned",".pdf"),bytes))
        try { return action(document) } finally { document.close() }
    }
    private fun PdfEngineDocument.renders(index: Int) {
        val raster = render(index,size)
        try { assertTrue(raster.argb.any { it != -1 },"Real page content") } finally { raster.close() }
    }
    private fun failure(action: () -> Unit) = assertFailsWith<PdfException> { action() }.failure
    private fun ProcessHandle.ends() = onExit().get(30,TimeUnit.SECONDS)

    private fun pdf(vararg pages: (PDDocument, PDPage) -> Unit): ByteArray = ByteArrayOutputStream().use { output ->
        PDDocument().use { pdf -> pages.forEach { draw -> draw(pdf,PDPage().also(pdf::addPage)) }; pdf.save(output) }
        output.toByteArray()
    }
    private fun content(pdf: PDDocument, commands: String) =
        PDStream(pdf).also { stream -> stream.createOutputStream().use { it.write(commands.encodeToByteArray()) } }
    private val ordinary = { pdf: PDDocument, page: PDPage -> page.setContents(content(pdf,"0.1 0.3 0.7 rg 36 36 300 300 re f")) }

    /** An image whose compressed stream holds [bytes] bytes, whatever its dictionary declares. */
    private fun image(pdf: PDDocument, width: Int, height: Int, color: COSName, bytes: Long): COSStream {
        val packed = ByteArrayOutputStream()
        DeflaterOutputStream(packed).use { output ->
            val block = ByteArray(1 shl 20)
            var left = bytes
            while (left > 0) { val n = minOf(left,block.size.toLong()).toInt(); output.write(block,0,n); left -= n }
        }
        return pdf.document.createCOSStream().also { stream ->
            stream.createRawOutputStream().use(packed::writeTo)
            stream.setItem(COSName.TYPE,COSName.XOBJECT); stream.setItem(COSName.SUBTYPE,COSName.IMAGE)
            stream.setItem(COSName.FILTER,COSName.FLATE_DECODE); stream.setItem(COSName.COLORSPACE,color)
            stream.setInt(COSName.WIDTH,width); stream.setInt(COSName.HEIGHT,height); stream.setInt(COSName.BITS_PER_COMPONENT,8)
        }
    }
    private fun draw(pdf: PDDocument, page: PDPage, image: COSStream) {
        page.resources = PDResources(COSDictionary().also { resources ->
            resources.setItem(COSName.XOBJECT,COSDictionary().also { it.setItem(COSName.getPDFName("I"),image) })
        })
        page.setContents(content(pdf,"q 500 0 0 500 10 10 cm /I Do Q"))
    }
    /** Declares one megapixel, so geometry checks accept it, but expands to 256 MiB. */
    private val expanding = { pdf: PDDocument, page: PDPage -> draw(pdf,page,image(pdf,1000,1000,COSName.DEVICEGRAY,256L shl 20)) }
    /** Ten levels of forms that each draw the next one ten times: two KiB, years of work. */
    private val endless = { pdf: PDDocument, page: PDPage ->
        val name = COSName.getPDFName("F")
        var form: PDFormXObject? = null
        repeat(11) {
            val next = PDFormXObject(content(pdf,if (form == null) "0 0 50 50 re f" else "/F Do ".repeat(10)))
            next.bBox = PDRectangle(600f,700f); next.resources = PDResources()
            form?.let { next.resources.put(name,it) }
            form = next
        }
        page.resources = PDResources().also { it.put(name,form) }
        page.setContents(content(pdf,"/F Do"))
    }

    @Test fun aPageThatExhaustsMemoryFailsAloneAndTheDocumentGoesOn() {
        val engine = engine(heap = 128)
        engine.use(pdf(ordinary)) { other ->
            engine.use(pdf(expanding,ordinary)) { document ->
                assertEquals(PdfFailure.LIMIT,failure { document.render(0,size) })
                assertEquals(listOf(true,false),started.map { it.isAlive })
                other.renders(0)
                document.renders(1)
                assertEquals(PdfFailure.LIMIT,failure { document.render(0,size) })
                assertEquals(3,started.size,"One for the other document and two for this one")
            }
        }
    }
    @Test fun theLargestAcceptedScanFitsTheDefaultHeap() {
        val pixels = 36_000_000L
        val scan = pdf({ pdf, page ->
            val image = image(pdf,6000,6000,COSName.DEVICERGB,pixels * 3)
            image.setItem(COSName.SMASK,image(pdf,6000,6000,COSName.DEVICEGRAY,pixels))
            draw(pdf,page,image)
        })
        engine().use(scan) { it.render(0,PdfRenderSize(791,1024)).close() }
    }
    @Test fun aPageThatNeverEndsStopsAtTheDeadline() {
        engine(renderMillis = 1_500).use(pdf(endless,ordinary)) { document ->
            assertEquals(PdfFailure.LIMIT,failure { document.render(0,size) })
            assertFalse(started.single().isAlive)
        }
    }
    @Test fun aCancelledRequestLeavesTheProcessReadyForTheNextOne() {
        engine(cancelMillis = 60_000).use(smallPdf(2)) { document ->
            document.renders(0)
            Thread.currentThread().interrupt()
            assertFailsWith<InterruptedException> { document.render(0,PdfRenderSize(32,32)) }
            val raster = document.render(1,size)
            assertTrue(raster.size.height > 32,"The abandoned answer must not be taken for this one")
            raster.close()
            assertTrue(started.single().isAlive)
        }
    }
    @Test fun aProcessEndedFromOutsideIsReplaced() {
        engine().use(pdf(endless,ordinary)) { document ->
            document.renders(1)
            started.last().run { destroyForcibly(); ends() }
            document.renders(1)
            assertEquals(2,started.size)
            val killer = thread { Thread.sleep(500); started.last().destroyForcibly() }
            assertEquals(PdfFailure.RENDER,failure { document.render(0,size) })
            killer.join()
            document.renders(1)
        }
    }

    private val id = PublicationId(SourceId("owned-test"),"document")
    private val resource = PublicationResource(id,"content",PublicationFormat.PDF,"application/pdf")
    private val publication = Publication(id,"PDF",PublicationType.DOCUMENT,resources = listOf(resource))
    private fun loader(bytes: ByteArray) = object : ResourceLoader {
        override suspend fun load(resource: PublicationResource) = object : ResourceContent {
            private val input = bytes.inputStream()
            override val sizeBytes = bytes.size.toLong()
            override suspend fun read(buffer: ByteArray, offset: Int, length: Int) = input.read(buffer,offset,length)
            override fun close() = Unit
        }
    }
    private fun spools() = Files.list(directory).use { paths -> paths.filter { it.fileName.toString().endsWith(".part") }.count() }
    /** The endless page never returns, so finishing at all proves that the work was stopped. */
    private fun duringAnEndlessPage(action: suspend CoroutineScope.(FilePdfPreparer, PdfDocument, Deferred<Result<PdfRaster>>) -> Unit) = runBlocking<Unit> {
        val owner = FilePdfPreparer(directory,engine())
        try {
            withTimeout(60_000) {
                val document = owner.prepare(publication,resource,loader(pdf(endless,ordinary)))
                val rendering = async(Dispatchers.IO) { runCatching { document.renderPage(0,size) } }
                delay(500)
                assertTrue(rendering.isActive)
                action(owner,document,rendering)
            }
        } finally { owner.close(); withTimeout(60_000) { owner.awaitClosed() } }
        assertEquals(0L,spools())
    }
    @Test fun leavingAnEndlessPageShowsTheNextOne() = duringAnEndlessPage { _,document,rendering ->
        rendering.cancelAndJoin()
        document.renderPage(1,size).close()
    }
    @Test fun closingDuringAnEndlessPageReleasesEverything() = duringAnEndlessPage { owner,document,rendering ->
        document.close()
        assertEquals(PdfFailure.CLOSED,assertIs<PdfException>(rendering.await().exceptionOrNull()).failure)
        owner.awaitClosed()
        assertFalse(started.single().isAlive)
        assertEquals(0L,spools())
    }
    @Test fun closingTheApplicationDoesNotWaitForAnEndlessPage() = duringAnEndlessPage { owner,_,rendering ->
        owner.close(); owner.awaitClosed()
        assertEquals(PdfFailure.CLOSED,assertIs<PdfException>(rendering.await().exceptionOrNull()).failure)
    }

    @Test fun aBusyProcessEndsWhenTheApplicationDisappears() {
        val file = Files.write(directory.resolve("endless.pdf"),pdf(endless))
        val process = pdfWorkerProcess(256).start().also { started.add(it.toHandle()) }
        val output = DataOutputStream(process.outputStream)
        PdfWorkerProtocol.write(output,PdfWorkerProtocol.OPEN,file.toString().encodeToByteArray())
        PdfWorkerProtocol.write(output,PdfWorkerProtocol.RENDER,ByteBuffer.allocate(12).putInt(0).putInt(128).putInt(128).array())
        assertFalse(process.waitFor(2,TimeUnit.SECONDS),"Still busy with the page")
        output.close() // What the operating system does when the application is gone.
        assertTrue(process.waitFor(30,TimeUnit.SECONDS))
        assertEquals(PdfWorkerProtocol.EXIT_ORPHAN,process.exitValue())
    }
    @Test fun aProcessWithoutItsMemoryLimitRefusesToWork() {
        val builder = pdfWorkerProcess(256)
        builder.environment()["JAVA_TOOL_OPTIONS"] = "-Xmx512m -D$PDF_WORKER_HEAP_PROPERTY=256"
        val process = builder.start().also { started.add(it.toHandle()) }
        assertTrue(process.waitFor(30,TimeUnit.SECONDS))
        assertEquals(PdfWorkerProtocol.EXIT_HEAP,process.exitValue())
    }
    @Test fun onlyTheExactArgumentStartsAWorker() {
        assertTrue(isPdfWorker(arrayOf(PDF_WORKER_ARGUMENT)))
        for (arguments in listOf(emptyArray(),arrayOf("book.pdf"),arrayOf(PDF_WORKER_ARGUMENT,"book.pdf"))) assertFalse(isPdfWorker(arguments))
    }
}

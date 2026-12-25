// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app

import androidx.compose.foundation.layout.Box
import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.infinilect.app.progress.ProgressPersistence
import org.infinilect.app.reader.*
import org.infinilect.app.reader.epub.*
import org.infinilect.app.reader.page.*
import org.infinilect.core.*
import kotlin.test.*
import org.junit.Rule

/** The desktop scrollbar, moved with a real mouse in the screens and readers that use it. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class DesktopScrollbarTest {
    @get:Rule val uiThread = UiThread()
    private class Scene(val scope: TestScope, val width: Int = 1000, val height: Int = 600, body: @Composable () -> Unit) : AutoCloseable {
        val scene = ImageComposeScene(width, height, Density(1f), coroutineContext = StandardTestDispatcher(scope.testScheduler))
        init { scene.setContent { MaterialTheme { body() } }; pump() }
        fun frame() = scene.render(scope.testScheduler.currentTime * 1_000_000)
        fun pump() { repeat(10) { scope.runCurrent(); frame().close() }; scope.runCurrent() }
        fun advance(millis: Long) { repeat((millis / 50).toInt()) { scope.advanceTimeBy(50); scope.runCurrent(); frame().close() }; pump() }
        fun nodes(): List<SemanticsNode> {
            fun walk(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }
        }
        fun scroller() = nodes().filter { it.verticalScroll != null }.maxBy { it.boundsInRoot.height }
        fun position() = scroller().verticalScroll!!.value()
        val edge get() = width - 4f
        val top get() = scroller().boundsInRoot.top + 20
        /** Whether anything stands out from the plain margin at the right edge of the window. */
        fun barVisible(): Boolean {
            val bounds = scroller().boundsInRoot
            return frame().use { image ->
                val bitmap = org.jetbrains.skia.Bitmap.makeFromImage(image)
                (bounds.top.toInt() + 2 until bounds.bottom.toInt() - 2).map { bitmap.getColor(edge.toInt(), it) }.distinct().size > 1
            }
        }
        private fun now() = scope.testScheduler.currentTime
        fun move(to: Offset) = scene.moveMouse(to, now())
        fun wheel(at: Offset, notches: Float) = scene.turnWheel(at, notches, now())
        fun drag(from: Offset, to: Offset) = scene.dragMouse(from, to, ::now, ::pump)
        fun drag(by: Float) { val from = Offset(edge, top); drag(from, from + Offset(0f, by)) }
        fun touch(type: PointerEventType, at: Offset) = scene.sendPointerEvent(type, at, timeMillis = now(), type = PointerType.Touch)
        fun text(value: String) = nodes().any { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == value } == true }
        override fun close() { scene.close(); scope.runCurrent() }
    }
    private class Store : ReadingProgressStore {
        val values = mutableMapOf<ReadingProgressId, ReadingProgress>()
        override suspend fun get(id: ReadingProgressId) = values[id]
        override suspend fun save(progress: ReadingProgress): Boolean { values[progress.id] = progress; return true }
        override suspend fun remove(id: ReadingProgressId) = values.remove(id) != null
    }
    private val publication = PublicationId(SourceId("fixture"), "original")
    private fun document(passages: Int) = TextDocument(publication, "Original",
        (0 until passages).joinToString(" ") { "Original passage $it describes a blue circle and a green square." },
        ReadingProgressId(publication, "text", PublicationFormat.TEXT))

    @Test fun textBarAppearsForTheMouseAndForScrollingAndThenHides() = runTest {
        document(300).let { doc -> Scene(this) { TextReader(doc, null, false, {}) }.use { f ->
            f.advance(3000); assertFalse(f.barVisible(), "Nobody is scrolling")
            f.move(Offset(500f, 300f)); f.advance(500); assertFalse(f.barVisible(), "The mouse is over the text")
            f.move(Offset(f.width - 20f, 300f)); f.advance(500); assertTrue(f.barVisible(), "The mouse is next to the edge")
            f.move(Offset(500f, 300f)); f.advance(3000); assertFalse(f.barVisible(), "The mouse went away")
            f.wheel(Offset(500f, 300f), 3f); f.advance(300)
            assertTrue(f.position() > 0); assertTrue(f.barVisible(), "Scrolling shows it")
            f.advance(3000); assertFalse(f.barVisible(), "It hides by itself")
        } }
    }
    @Test fun contentThatFitsHasNoBar() = runTest {
        document(2).let { doc -> Scene(this) { TextReader(doc, null, false, {}) }.use { f ->
            f.move(Offset(f.edge, 300f)); f.advance(500)
            assertFalse(f.barVisible())
        } }
    }
    @Test fun theWheelStillWorksOverTheBar() = runTest {
        document(300).let { doc -> Scene(this) { TextReader(doc, null, false, {}) }.use { f ->
            f.move(Offset(f.edge, 300f)); f.advance(500); assertTrue(f.barVisible())
            f.wheel(Offset(f.edge, 300f), 3f); f.advance(300)
            assertTrue(f.position() > 0)
        } }
    }
    @Test fun draggingTheTextBarSavesTheNewReadingPosition() = runTest {
        val doc = document(300); val store = Store()
        val writer = ProgressPersistence(store, StandardTestDispatcher(testScheduler)) { 10 }
        val reading = TextReadingProgress(doc, null, writer, backgroundScope)
        try { Scene(this) { TextReader(doc, reading, false, {}) }.use { f ->
            f.drag(200f)
            val middle = reading.codePointOffset.value
            assertTrue(middle in 1..doc.codePoints - 1, "A drag must report the passage it reaches: $middle")
            f.drag(Offset(f.edge, f.top + 200), Offset(f.edge, f.height.toFloat()))
            assertFalse(f.scroller().verticalScroll!!.let { it.maxValue() > it.value() }, "The end of the bar is the end of the text")
            assertTrue(reading.codePointOffset.value > middle)
        } } finally { reading.close(); writer.close(); writer.awaitClosed(); doc.close() }
    }
    @Test fun draggingTheComicBarMovesTheSavedPage() = runTest {
        val doc = TestPageDocument(40)
        val reader = PageReaderController(doc, backgroundScope, decoder = TestRasterDecoder(), decodeDispatcher = StandardTestDispatcher(testScheduler))
        try {
            reader.initialize(null); reader.mode(PageReadingMode.VERTICAL); runCurrent()
            val bitmap = ImageBitmap(2, 2)
            Scene(this) {
                val state by reader.state.collectAsState()
                ContinuousPages(reader, state, state.frames.filterValues { it is PageFrame.Ready }.mapValues { bitmap }, Modifier)
            }.use { f ->
                f.drag(300f)
                assertTrue(reader.state.value.position.index in 5..35, "page ${reader.state.value.position.index}")
                assertFalse(reader.state.value.controlsVisible, "Taking the bar is not a tap on the page")
            }
        } finally { reader.close() }
    }

    private val chapter = EpubEntryPath("OPS/chapter.xhtml")
    private fun epub(blocks: Int): Pair<EpubDocument, EpubParser> = object : EpubDocument {
        override val publicationId = publication
        override val packagePath = EpubEntryPath("OPS/package.opf")
        override val metadata = EpubMetadata("original", "Original publication", listOf("en"), null)
        override val manifest = listOf(EpubManifestItem("chapter", chapter, "application/xhtml+xml"))
        override val spine = listOf(EpubSpineItem("chapter"))
        override val navigationItemId = "nav"
        override suspend fun openResource(path: EpubEntryPath): ResourceContent = error("No external acquisition")
        override fun close() {}
    } to object : EpubParser {
        override suspend fun chapter(document: EpubDocument, path: EpubEntryPath): EpubChapter = error("Window API required")
        override suspend fun window(document: EpubDocument, path: EpubEntryPath, request: EpubWindowRequest): EpubChapter {
            val index = when (request) { is EpubWindowRequest.Block -> request.index; is EpubWindowRequest.Anchor -> request.value.toInt()
                is EpubWindowRequest.Locator -> request.value.elementPath.last(); EpubWindowRequest.End -> blocks - 1 }
            val start = index / 128 * 128; val points = passage(0).epubCodePoints()
            return EpubChapter(path, (start until minOf(start + 128, blocks)).map { EpubBlock(listOf(0, it), 0, EpubBlockKind.PARAGRAPH, listOf(EpubRun(passage(it))), it * points) },
                emptyMap(), start, blocks, blocks * points)
        }
        override suspend fun toc(document: EpubDocument) = emptyList<EpubTocEntry>()
    }
    private fun passage(index: Int) = "Original page ${index.toString().padStart(4, '0')} — A simple original reading passage."
    private suspend fun TestScope.epubReader(blocks: Int, events: MutableList<String> = mutableListOf(), test: suspend (Scene, EpubReaderController, Store) -> Unit) {
        val (doc, parser) = epub(blocks); val store = Store()
        val writer = ProgressPersistence(store, StandardTestDispatcher(testScheduler)) { 10 }
        val reader = EpubReaderController(doc, ReadingProgressId(publication, "epub", PublicationFormat.EPUB), backgroundScope, parser, writer)
        try {
            reader.initialize(null)
            Scene(this) {
                Box(Modifier.pointerInput(Unit) { awaitPointerEventScope { while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Final)
                    events += "${event.type} " + event.changes.joinToString { "${it.type} ${it.position} at ${it.uptimeMillis} pressed ${it.pressed} consumed ${it.isConsumed}" }
                } } }) { EpubReader(reader, false, {}, "Back") }
            }.use { test(it, reader, store) }
        } finally { reader.close(); writer.close(); writer.awaitClosed() }
    }
    @Test fun draggingTheEpubBarSavesTheNewReadingPosition() = runTest {
        epubReader(100) { f, reader, store ->
            f.drag(200f); reader.flush(); runCurrent()
            val saved = assertIs<ReadingLocator.Epub>(assertNotNull(store.values.values.singleOrNull()).locator)
            assertTrue(saved.elementPath.last() in 10..90, "$saved")
        }
    }
    @Test fun clickingTheEpubBarDoesNotTurnThePage() = runTest {
        epubReader(100) { f, _, _ ->
            f.move(Offset(f.edge, f.top)); f.advance(500); assertTrue(f.barVisible())
            f.drag(Offset(f.edge, f.top), Offset(f.edge, f.top)); f.advance(500)
            assertEquals(0f, f.position(), "The right side of the page is also the tap that turns it")
        }
    }
    @Test fun touchingTheEdgeTurnsThePageAlthoughTheBarIsStillVisible() = runTest {
        val report = StringBuilder()
        if (!edgeTap("wheel", report) { it.wheel(Offset(500f, 300f), 1f); it.advance(300); assertTrue(it.barVisible()) }) fail(buildString {
            append("A tap at the right side goes on reading")
            // Only Windows fails here. Until its cause is known, say which other taps work.
            edgeTap("again", report) { it.wheel(Offset(500f, 300f), 1f); it.advance(300) }
            edgeTap("still", report) {}
            edgeTap("later", report) { it.wheel(Offset(500f, 300f), 1f); it.advance(5000) }
            edgeTap("inside", report, x = 900f) { it.wheel(Offset(500f, 300f), 1f); it.advance(300) }
            edgeTap("moved", report) { it.move(Offset(500f, 300f)); it.advance(300) }
            edgeTap("scrolled", report) { it.scroller().config[SemanticsActions.ScrollBy].action!!.invoke(0f, 30f); it.advance(300) }
            append(report)
        })
    }
    private suspend fun TestScope.edgeTap(name: String, report: StringBuilder, x: Float = 996f, prepare: (Scene) -> Unit): Boolean {
        var turned = false
        val events = mutableListOf<String>()
        epubReader(100, events) { f, reader, _ ->
            prepare(f)
            events.clear()
            val before = f.position(); val at = Offset(x, 300f)
            val items = f.scroller().children.map { it.boundsInRoot }.filter { it.height > 0 }.take(2)
            f.touch(PointerEventType.Press, at); f.advance(50)
            val loading = reader.loading.value
            f.touch(PointerEventType.Release, at); f.advance(500)
            turned = f.position() > before + 300
            val labels = f.nodes().flatMap { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
            report.append("\n$name: $before -> ${f.position()}, loading $loading, items $items, labels $labels, events $events")
        }
        return turned
    }
    @Test fun theEpubBarCoversTheWholeChapterAndNotOnlyItsLoadedParagraphs() = runTest {
        epubReader(3001) { f, reader, _ ->
            f.drag(280f); f.advance(1000)
            val block = assertIs<EpubReaderState.Ready>(reader.state.value).chapter.startBlock
            assertTrue(block in 1000..2000, "Half of the bar is half of the chapter: $block")
            f.drag(Offset(f.edge, f.top + 280), Offset(f.edge, f.height + 50f)); f.advance(1000)
            assertTrue(f.text(passage(3000)), "The end of the bar is the end of the chapter")
            assertTrue(reader.retainedBlocks <= 256)
        }
    }
}

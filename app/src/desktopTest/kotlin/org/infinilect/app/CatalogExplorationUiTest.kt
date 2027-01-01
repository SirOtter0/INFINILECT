// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.*
import java.util.Locale
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.infinilect.app.discovery.*
import org.infinilect.app.ui.*
import org.infinilect.core.*
import org.jetbrains.compose.resources.*
import org.junit.Rule
import kotlin.test.*

/** Lists published by a catalog, in the real Search screen with synthetic works. Not a physical Android test. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class CatalogExplorationUiTest {
    @get:Rule val uiThread = UiThread()
    private val name = "Project Gutenberg"
    private val tables by lazy {
        deviceInterfaceLanguage(); val previous = Locale.getDefault()
        try { interfaceLanguages.associateWith { applyInterfaceLanguage(it); runBlocking { loadInterfaceStrings(getSystemResourceEnvironment()) } } } finally { Locale.setDefault(previous) }
    }
    private class Lists(val works: CatalogFixture = CatalogFixture(SourceId("gutenberg"))) : PublicationSource by works, DiscoverySource {
        private fun section(key: String, title: String, kind: CatalogSectionKind = CatalogSectionKind.PUBLISHED) = CatalogSection(works.id, key, title, kind)
        override val catalogRoot = section("catalog", "Project Gutenberg", CatalogSectionKind.ROOT)
        override val marksAvailability = true
        private val popular = section("popular", "Most Popular", CatalogSectionKind.POPULAR)
        private val shelves = section("shelves", "Browse all Reading Lists", CatalogSectionKind.SHELVES)
        private val arts = section("shelf-1", "Art, architecture & music of a surprisingly long published name")
        init { works.respond = { request, _ -> when (request.section) {
            null -> DiscoveryPage(listOf(works.entry("found"), works.entry("web").copy(readability = CatalogReadability.WEB_ONLY), works.entry("large").copy(readability = CatalogReadability.UNAVAILABLE)))
            catalogRoot -> DiscoveryPage(listOf(works.entry("first"), works.entry("second")), sections = listOf(popular, section("recent", "Recently Added", CatalogSectionKind.RECENT), shelves, section("classes", "Browse Library Classifications", CatalogSectionKind.CLASSES), section("seasonal", "Seasonal: New Year")))
            shelves -> DiscoveryPage(emptyList(), sections = listOf(arts))
            else -> DiscoveryPage(listOf(works.entry("in-${request.section.key}")))
        } } }
        override suspend fun discover(request: DiscoveryRequest, token: String?) = works.discover(request, token)
    }
    private inner class Screen(private val test: TestScope, val strings: LocalizedStrings, private val width: Int = 390, height: Int = 800, font: Float = 1f) : AutoCloseable {
        private val dispatcher = StandardTestDispatcher(test.testScheduler)
        val lists = Lists(); val other = CatalogFixture(SourceId("internet-archive"))
        private val owner = ApplicationSources(listOf(SourceOption("Internet Archive", other, textReadingEnabled = true), SourceOption(name, lists, epubReadingEnabled = true)), sessionDispatcher = dispatcher) {}
        val app = owner.applicationSession()
        val scene = ImageComposeScene(width, height, Density(1f, font), coroutineContext = dispatcher)
        private var frame = 0L
        init {
            app.navigate(Destination.SEARCH); val position = LazyGridState(); val viewport = DiscoverySearchViewport()
            scene.setContent { CompositionLocalProvider(LocalAppStrings provides strings) { ApplicationTheme(ApplicationThemeMode.LIGHT) { UnifiedSearchScreen(app, position, viewport) } } }
            draw()
        }
        fun draw() { repeat(10) { test.runCurrent(); scene.render(++frame * 16_666_667L).close() }; test.runCurrent() }
        private fun nodes(): List<SemanticsNode> {
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }
        }
        fun texts() = nodes().flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.map { it.text }
        fun headings() = nodes().filter { it.config.contains(SemanticsProperties.Heading) }.flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.map { it.text }
        private fun SemanticsNode.says(label: String): Boolean = config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true ||
            config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true || children.any { it.says(label) }
        private fun grid() = nodes().first { it.config.contains(SemanticsActions.ScrollToIndex) }
        /** Lazy rows below the viewport only exist once scrolled to. */
        fun control(label: String): SemanticsNode {
            fun found() = nodes().lastOrNull { it.config.contains(SemanticsActions.OnClick) && it.says(label) }?.takeIf { it.boundsInRoot.height >= 48f }
            for (index in 0 until 24) { found()?.let { return it }; try { grid().config[SemanticsActions.ScrollToIndex].action!!.invoke(index) } catch (_: IllegalArgumentException) { break }; draw() }
            return assertNotNull(found(), "$label in ${texts()}")
        }
        fun absent(label: String) = nodes().none { it.config.contains(SemanticsActions.OnClick) && it.says(label) }
        /** Where the lines of [label] end when its room is too narrow for one of its words. */
        fun splitWords(label: String): List<String> {
            val layout = mutableListOf<TextLayoutResult>()
            val node = nodes().first { node -> node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true }
            assertTrue(node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layout))
            return (0 until layout.single().lineCount - 1).map { label.substring(0, layout.single().getLineEnd(it)) }.filterNot { it.last().isWhitespace() }
        }
        fun open(label: String) {
            val bounds = control(label).boundsInRoot
            assertTrue(bounds.left >= 0 && bounds.right <= width, "$label is not reachable: $bounds")
            assertTrue(control(label).config[SemanticsActions.OnClick].action!!.invoke()); draw()
        }
        override fun close() { scene.close(); owner.close(); test.runCurrent() }
    }

    @Test fun aCatalogIsExploredFromAnEmptySearchAndLeftStepByStep() = runTest {
        for (strings in tables.values) for ((width, font) in listOf(320 to 1.8f, 1280 to 1f)) Screen(this, strings, width, 720, font).use { screen ->
            val explore = strings.format(UiText.EXPLORE_CATALOG, name)
            assertTrue(strings[UiText.DISCOVERY_SEARCH_PROMPT] in screen.texts())
            assertTrue(screen.absent(strings.format(UiText.EXPLORE_CATALOG, "Internet Archive")), "That catalog publishes no lists")
            assertEquals(0, screen.lists.works.calls); screen.open(explore)
            assertTrue(explore in screen.headings())
            for (label in listOf(UiText.EXPLORE_RECENT, UiText.EXPLORE_SHELVES, UiText.EXPLORE_CLASSES).map { strings[it] } + "Seasonal: New Year") screen.control(label)
            assertTrue(screen.absent("Most Popular")); assertTrue(screen.absent("Recently Added"))

            screen.open(strings[UiText.EXPLORE_SHELVES]); assertTrue(strings[UiText.EXPLORE_SHELVES] in screen.headings())
            assertTrue(strings[UiText.DISCOVERY_NO_RESULTS] !in screen.texts())
            screen.open("Art, architecture & music of a surprisingly long published name")
            screen.control(strings.format(UiText.UI_DETAILS_FOR_1_S, "Original publication in-shelf-1"))
            val calls = screen.lists.works.calls; assertEquals(3, calls)

            screen.open(strings[UiText.EXPLORE_BACK]); screen.control("Art, architecture & music of a surprisingly long published name")
            screen.open(strings[UiText.EXPLORE_BACK]); screen.control(strings[UiText.EXPLORE_SHELVES])
            screen.open(strings[UiText.EXPLORE_BACK]); assertTrue(strings[UiText.DISCOVERY_SEARCH_PROMPT] in screen.texts()); assertTrue(screen.absent(strings[UiText.EXPLORE_BACK]))
            assertEquals(calls, screen.lists.works.calls, "The way back asks for nothing again"); assertEquals(0, screen.other.calls)
        }
    }
    @Test fun theMostReadWorksLeadToTheirWholeList() = runTest {
        for (strings in tables.values) Screen(this, strings, 320, 720, 1.5f).use { screen ->
            screen.open(strings.format(UiText.EXPLORE_CATALOG, name))
            screen.control(strings.format(UiText.UI_DETAILS_FOR_1_S, "Original publication first")); assertTrue(strings[UiText.EXPLORE_POPULAR] in screen.headings())
            screen.open(strings[UiText.UI_VIEW_ALL]); assertTrue(strings[UiText.EXPLORE_POPULAR] in screen.headings())
            screen.control(strings.format(UiText.UI_DETAILS_FOR_1_S, "Original publication in-popular"))
        }
    }
    @Test fun worksWithoutAReadableFileAreHiddenUntilAskedFor() = runTest {
        for (strings in tables.values) Screen(this, strings).use { screen ->
            fun works() = screen.texts().filter { it.startsWith("Original publication") }.toSet()
            screen.app.discovery.filter(screen.other.id); screen.app.discovery.edit("books"); screen.app.discovery.submit(); screen.draw()
            assertEquals(setOf("Original publication found"), works()); assertTrue(strings[UiText.WIKI_FILTER_EMPTY] !in screen.texts())
            screen.open(strings[UiText.WIKI_FILTER_ALL])
            assertEquals(setOf("Original publication found", "Original publication web", "Original publication large"), works())
            assertTrue(strings[UiText.WIKI_FILTER_WEB] in screen.texts()); assertTrue(strings[UiText.WIKI_FILTER_UNAVAILABLE] in screen.texts())
            assertEquals(1, screen.lists.works.calls)

            screen.open(strings[UiText.WIKI_FILTER_READABLE])
            screen.lists.works.respond = { _, _ -> DiscoveryPage(listOf(screen.lists.works.entry("web").copy(readability = CatalogReadability.WEB_ONLY))) }
            screen.app.discovery.edit("only web"); screen.app.discovery.submit(); screen.draw()
            assertTrue(works().isEmpty()); assertEquals(1, screen.texts().count { it == strings[UiText.WIKI_FILTER_EMPTY] })
            screen.open(strings[UiText.WIKI_FILTER_SHOW_ALL]); assertEquals(setOf("Original publication web"), works()); assertEquals(2, screen.lists.works.calls)
        }
    }
    @Test fun largeTextKeepsTheAvailabilityWordsWhole() = runTest {
        for (strings in tables.values) Screen(this, strings, 320, 720, 1.8f).use { screen ->
            for (label in listOf(UiText.WIKI_FILTER_LABEL, UiText.WIKI_FILTER_READABLE, UiText.WIKI_FILTER_ALL)) assertEquals(emptyList(), screen.splitWords(strings[label]))
        }
    }
    @Test fun resizingTheWindowKeepsTheListWithoutAskingAgain() = runTest {
        Screen(this, tables.getValue("es"), 1280, 800).use { screen ->
            screen.open(screen.strings.format(UiText.EXPLORE_CATALOG, name)); screen.open(screen.strings[UiText.EXPLORE_SHELVES])
            assertEquals(16f, screen.control("Art, architecture & music of a surprisingly long published name").boundsInRoot.top - screen.control(screen.strings[UiText.EXPLORE_BACK]).boundsInRoot.bottom, "One gap under the heading")
            for ((width, height) in listOf(320 to 480, 700 to 300, 1280 to 800)) {
                screen.scene.constraints = Constraints.fixed(width, height); screen.draw()
                assertTrue(screen.control("Art, architecture & music of a surprisingly long published name").boundsInRoot.right <= width)
            }
            assertEquals(2, screen.lists.works.calls)
        }
    }
}

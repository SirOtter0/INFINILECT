// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
package org.infinilect.app.discovery

import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.infinilect.app.*
import org.infinilect.core.*
import kotlin.test.*

/** Browsing the lists a catalog publishes, its stated availability and its typing pause. */
class CatalogSectionTest {
    /** A catalog with lists. [answers] replaces the reply of one of them. */
    private class Lists(val fixture: CatalogFixture = CatalogFixture(SourceId("lists")), pause: Long = 0) : PublicationSource by fixture, DiscoverySource {
        override val catalogRoot = section("catalog", CatalogSectionKind.ROOT)
        override val marksAvailability = true
        override val typingPauseMillis = pause
        val shelves = section("shelves", CatalogSectionKind.SHELVES)
        val shelf = section("shelf-1")
        val answers = mutableMapOf<String?, suspend (DiscoveryRequest, String?) -> DiscoveryPage>()
        init {
            fixture.respond = { request, token -> answers[request.section?.key]?.invoke(request, token) ?: when (request.section) {
                catalogRoot -> DiscoveryPage(listOf(fixture.entry("popular")), sections = listOf(shelves))
                shelves -> DiscoveryPage(emptyList(), sections = listOf(shelf))
                else -> DiscoveryPage(listOf(fixture.entry(request.section?.key ?: request.query)))
            } }
        }
        fun section(key: String, kind: CatalogSectionKind = CatalogSectionKind.PUBLISHED) = CatalogSection(fixture.id, key, "List $key", kind)
        override suspend fun discover(request: DiscoveryRequest, token: String?) = fixture.discover(request, token)
        val asked get() = fixture.requests.map { it.first.section?.key ?: it.first.query }
    }
    private class Screen(test: TestScope, val lists: Lists = Lists()) : AutoCloseable {
        val other = CatalogFixture(SourceId("other"))
        private val catalog = DiscoveryCatalog(listOf(lists, other), test.backgroundScope) { test.testScheduler.currentTime }
        val controller = DiscoveryController(listOf(SourceOption("Lists", lists, epubReadingEnabled = true), SourceOption("Other", other, textReadingEnabled = true)), catalog, test.backgroundScope)
        val state get() = controller.state.value
        override fun close() { controller.close(); catalog.close() }
    }
    private fun DiscoveryEntry.marked(value: CatalogReadability) = copy(readability = value)

    @Test fun exploringShowsListsAndWorksOfThatCatalogOnly() = runTest { Screen(this).use { screen ->
        screen.controller.explore(screen.lists.catalogRoot); runCurrent()
        assertEquals(listOf(screen.lists.shelves), screen.state.sections)
        assertEquals(listOf("popular"), screen.state.entries.map { it.publication.id.localId })
        assertEquals(listOf(screen.lists.fixture.id), screen.state.catalogs.map { it.id })
        assertEquals(0, screen.other.calls)
        assertEquals(DiscoveryRequest("", section = screen.lists.catalogRoot), screen.state.request)
    } }
    @Test fun aListOfListsIsNotAnEmptyResult() = runTest { Screen(this).use { screen ->
        screen.controller.explore(screen.lists.shelves); runCurrent()
        assertTrue(screen.state.entries.isEmpty()); assertNull(screen.state.resultStatus())
    } }
    @Test fun goingBackUpUsesTheAnswersAlreadyReceived() = runTest { Screen(this).use { screen ->
        val lists = screen.lists
        for (section in listOf(lists.catalogRoot, lists.shelves, lists.shelf)) { screen.controller.explore(section); runCurrent() }
        assertEquals(listOf("shelf-1"), screen.state.entries.map { it.publication.id.localId })
        screen.controller.leaveSection(); runCurrent(); assertEquals(lists.shelves, screen.state.section)
        screen.controller.leaveSection(); runCurrent(); assertEquals(listOf("popular"), screen.state.entries.map { it.publication.id.localId })
        screen.controller.leaveSection(); runCurrent(); assertNull(screen.state.request); assertEquals(DiscoveryStatus.IDLE, screen.state.resultStatus())
        assertEquals(listOf("catalog", "shelves", "shelf-1"), lists.asked)
    } }
    @Test fun aListReachedAgainDoesNotLengthenTheWayBack() = runTest { Screen(this).use { screen ->
        for (section in listOf(screen.lists.catalogRoot, screen.lists.shelves, screen.lists.shelf, screen.lists.shelves)) { screen.controller.explore(section); runCurrent() }
        assertEquals(listOf(screen.lists.catalogRoot, screen.lists.shelves), screen.state.trail)
    } }
    @Test fun typingOrChoosingASubjectLeavesTheListsAndALanguageStays() = runTest { Screen(this).use { screen ->
        screen.controller.explore(screen.lists.shelf); screen.controller.language("es"); runCurrent()
        assertEquals(DiscoveryRequest("", language = "es", section = screen.lists.shelf), screen.state.request)
        screen.controller.genre(Genre.HISTORY); runCurrent()
        assertNull(screen.state.section); assertEquals(DiscoveryRequest("", Genre.HISTORY, "es"), screen.state.request)
        screen.controller.explore(screen.lists.shelf); runCurrent()
        assertNull(screen.state.genre); assertEquals(screen.lists.shelf, screen.state.section)
        screen.controller.edit("book"); assertNull(screen.state.section); assertTrue(screen.state.sections.isEmpty())
        screen.controller.explore(screen.lists.shelf); runCurrent(); assertEquals("", screen.state.query)
        screen.controller.browse(Genre.FANTASY); runCurrent(); assertNull(screen.state.section)
    } }
    @Test fun aDeselectedOrHiddenCatalogIsNoLongerBrowsed() = runTest {
        Screen(this).use { screen ->
            screen.controller.explore(screen.lists.shelf); runCurrent()
            screen.controller.filter(screen.other.id); runCurrent(); assertEquals(screen.lists.shelf, screen.state.section)
            screen.controller.filter(screen.lists.fixture.id); runCurrent()
            assertNull(screen.state.section); assertNull(screen.state.request)
            screen.controller.explore(screen.lists.shelf); runCurrent(); assertNull(screen.state.section)
        }
        val lists = Lists(); val catalog = DiscoveryCatalog(listOf(lists), backgroundScope) { 0 }
        val controller = DiscoveryController(listOf(SourceOption("Lists", lists)), catalog, backgroundScope)
        controller.catalogOnlyVisibility(true); controller.explore(lists.catalogRoot); runCurrent()
        assertEquals(1, controller.state.value.entries.size)
        controller.catalogOnlyVisibility(false); runCurrent()
        assertNull(controller.state.value.section); assertNull(controller.state.value.request)
        controller.close(); catalog.close()
    }
    @Test fun aListHasFurtherPagesAndSurvivesLeavingTheScreen() = runTest { Screen(this).use { screen ->
        val source = screen.lists.fixture; val gate = CompletableDeferred<Unit>()
        screen.lists.answers["shelf-1"] = { _, token -> if (token == null) DiscoveryPage(listOf(source.entry("1")), "2") else { gate.await(); DiscoveryPage(listOf(source.entry("1"), source.entry("2"))) } }
        screen.controller.explore(screen.lists.shelf); runCurrent()
        screen.controller.more(source.id); runCurrent(); screen.controller.pause(); gate.complete(Unit); runCurrent()
        screen.controller.resume(); runCurrent()
        assertEquals(listOf("1", "2"), screen.state.entries.map { it.publication.id.localId }); assertEquals(screen.lists.shelf, screen.state.section)
    } }
    @Test fun listsOfAnotherSourceOrTooManyAreRejected() = runTest { Screen(this).use { screen ->
        for (sections in listOf(listOf(CatalogSection(SourceId("other"), "a", "A")), List(1025) { screen.lists.section("$it") })) {
            screen.lists.answers["shelf-1"] = { _, _ -> DiscoveryPage(emptyList(), sections = sections) }
            screen.controller.explore(screen.lists.shelf); runCurrent()
            assertTrue(screen.state.catalogs.single().failed); screen.controller.leaveSection()
        }
    } }

    @Test fun aLanguageAppliedByTheServiceIsNotFilteredAgain() = runTest {
        val source = CatalogFixture(); val catalog = DiscoveryCatalog(listOf(source), backgroundScope) { 0 }
        // The service filters by every language of a work, but lists only the first one.
        source.respond = { _, _ -> DiscoveryPage(listOf(source.entry("bilingual", languages = listOf("en"))), languageFiltered = true) }
        assertEquals(1, catalog.load(source.id, DiscoveryRequest("q", language = "es")).entries.size)
        source.respond = { _, _ -> DiscoveryPage(listOf(source.entry("english", languages = listOf("en")))) }
        assertTrue(catalog.load(source.id, DiscoveryRequest("other", language = "es")).entries.isEmpty())
        catalog.close()
    }

    @Test fun worksWithoutAFileToReadAppearOnlyAmongAllWorks() = runTest { Screen(this).use { screen ->
        val source = screen.lists.fixture
        screen.lists.answers[null] = { _, _ -> DiscoveryPage(listOf(source.entry("web").marked(CatalogReadability.WEB_ONLY),
            source.entry("large").marked(CatalogReadability.UNAVAILABLE), source.entry("epub"))) }
        screen.controller.filter(screen.other.id); screen.controller.edit("q"); screen.controller.submit(); runCurrent()
        assertTrue(screen.controller.filtersAvailability)
        assertEquals(listOf("epub"), screen.state.entries.map { it.publication.id.localId })
        screen.controller.readabilityMode(ReadabilityMode.ALL); runCurrent()
        assertEquals(listOf("web", "large", "epub"), screen.state.entries.map { it.publication.id.localId })
        assertEquals(1, source.calls, "Nothing new has to be asked to show them")
    } }
    @Test fun aResultWithNothingToReadSaysSoInsteadOfNoMatches() = runTest { Screen(this).use { screen ->
        screen.lists.answers[null] = { _, _ -> DiscoveryPage(listOf(screen.lists.fixture.entry("web").marked(CatalogReadability.WEB_ONLY)), "next") }
        screen.controller.filter(screen.other.id); screen.controller.edit("q"); screen.controller.submit(); runCurrent()
        assertTrue(screen.state.entries.isEmpty()); assertEquals(DiscoveryStatus.UNCONFIRMED, screen.state.resultStatus())
        screen.controller.filter(screen.lists.fixture.id); screen.controller.filter(screen.other.id); runCurrent()
        assertFalse(screen.controller.filtersAvailability)
    } }

    @Test fun typingWaitsLongerForACatalogThatAsksForItAndEnterDoesNot() = runTest { Screen(this, Lists(pause = 1_200)).use { screen ->
        val calls = { screen.lists.fixture.calls }
        screen.controller.edit("f"); advanceTimeBy(351)
        assertEquals(0, calls()); assertEquals(1, screen.other.calls); assertTrue(screen.state.loading)
        advanceTimeBy(1_198); assertEquals(0, calls())
        screen.controller.edit("frank"); advanceTimeBy(1_549); assertEquals(0, calls(), "A new word restarts the pause")
        advanceTimeBy(2); assertEquals(listOf("frank"), screen.lists.asked); assertFalse(screen.state.loading)
        screen.controller.edit("frankenstein"); advanceTimeBy(351); assertEquals(1, calls())
        screen.controller.submit(); runCurrent(); assertEquals(listOf("frank", "frankenstein"), screen.lists.asked)
        screen.controller.edit("shelley"); screen.controller.submit(); runCurrent(); assertEquals(3, calls())
        assertEquals(4, screen.other.calls); advanceTimeBy(5_000); assertEquals(3, calls())
    } }
    @Test fun aDeliberateChoiceNeverWaits() = runTest { Screen(this, Lists(pause = 1_200)).use { screen ->
        screen.controller.edit("q"); screen.controller.submit(); runCurrent()
        screen.controller.language("es"); runCurrent(); assertEquals(2, screen.lists.fixture.calls)
        screen.controller.explore(screen.lists.catalogRoot); runCurrent(); assertEquals(3, screen.lists.fixture.calls)
    } }

    @Test fun homeShowsTheStartOfTheCatalogAndHidesWhatCannotBeRead() = runTest {
        val lists = Lists(); val catalog = DiscoveryCatalog(listOf(lists), backgroundScope) { 0 }
        val home = HomeDiscovery(listOf(SourceOption("Lists", lists, epubReadingEnabled = true)), catalog, backgroundScope) { 0 }
        lists.answers["catalog"] = { _, _ -> DiscoveryPage(listOf(lists.fixture.entry("web").marked(CatalogReadability.WEB_ONLY), lists.fixture.entry("epub")), sections = listOf(lists.shelves)) }
        fun shown() = home.state.value.rows.flatMap { it.entries }.map { it.publication.id.localId }
        home.refresh(DiscoveryPreferences(homeEnabled = true)); runCurrent()
        assertEquals(listOf("epub"), shown()); assertEquals(listOf("catalog"), lists.asked)
        home.refresh(DiscoveryPreferences(homeEnabled = true, wikisourceAllResults = true)); runCurrent()
        assertEquals(listOf("web", "epub"), shown()); assertEquals(listOf("catalog"), lists.asked)
        home.close(); catalog.close()
    }
    @Test fun backGoesUpOneListBeforeLeavingSearch() = runTest {
        val lists = Lists()
        val owner = ApplicationSources(listOf(SourceOption("Lists", lists, epubReadingEnabled = true)), appearance = catalogFixtureAppearance(), sessionDispatcher = StandardTestDispatcher(testScheduler)) {}
        val app = owner.applicationSession()
        app.navigate(Destination.SEARCH); app.discovery.explore(lists.catalogRoot); app.discovery.explore(lists.shelves); runCurrent()
        app.back(); runCurrent(); assertEquals(Destination.SEARCH, app.destination.value); assertEquals(lists.catalogRoot, app.discovery.state.value.section)
        app.back(); runCurrent(); assertEquals(Destination.SEARCH, app.destination.value); assertNull(app.discovery.state.value.section)
        app.back(); runCurrent(); assertEquals(Destination.HOME, app.destination.value)
        owner.close(); runCurrent()
    }
}

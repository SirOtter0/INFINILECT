// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.infinilect.app.progress.ProgressPersistence
import org.infinilect.app.acquisition.DirectResourceLoader
import org.infinilect.app.reader.OpenPublicationController
import org.infinilect.app.reader.OpenPublicationState
import org.infinilect.app.search.SearchController
import org.infinilect.app.search.SearchState
import org.infinilect.core.Publication
import org.infinilect.core.PublicationSource
import org.infinilect.core.ResourceLoader

/** One selected source, two screens, in-memory query/results. No registry or cross-source search. */
internal class ReadingSession(
    source: PublicationSource,
    private val scope: CoroutineScope,
    val textReadingEnabled: Boolean,
    loader: ResourceLoader = DirectResourceLoader(source),
    decodingDispatcher: CoroutineDispatcher = org.infinilect.app.reader.textPreparationDispatcher,
    progress: ProgressPersistence? = null,
    preparer: org.infinilect.app.reader.TextPreparer = org.infinilect.app.reader.defaultTextPreparer(),
    val epubReadingEnabled: Boolean = false,
    epubPreparer: org.infinilect.app.reader.EpubPreparer? = null,
    epubSettings: org.infinilect.app.reader.epub.EpubSettingsPersistence? = null,
    val pageReadingEnabled: Boolean = false,
    pagePreparer: org.infinilect.app.reader.page.PagePreparer? = null,
    pageSettings: org.infinilect.app.reader.page.PageSettingsPersistence? = null,
    val pdfReadingEnabled: Boolean = false,
    pdfPreparer: org.infinilect.app.reader.pdf.PdfPreparer? = null,
    translation: org.infinilect.app.reader.epub.EpubTranslationService? = null,
    offline: org.infinilect.app.downloads.OfflineDownloads? = null,
    sourceName: String? = null,
    onOpened: (Publication) -> Unit = {},
) : ApplicationSessionLifetime {
    val search = SearchController(source)
    val opening = OpenPublicationController(source, loader, scope, decodingDispatcher, progress, preparer, epubPreparer = if (epubReadingEnabled) epubPreparer else null, epubSettings = epubSettings, pagePreparer = if (pageReadingEnabled) pagePreparer else null, pageSettings = pageSettings, pdfPreparer = if (pdfReadingEnabled) pdfPreparer else null, translation = translation, onOpened = onOpened,offline=offline,sourceName=sourceName)
    private val mutableQuery = MutableStateFlow("")
    val query: StateFlow<String> = mutableQuery.asStateFlow()
    private var searchJob: Job? = null
    private var closed = false

    fun editQuery(value: String) { if (!closed) mutableQuery.value = value }

    fun submitSearch() {
        val submitted = query.value
        searchAction { search.search(submitted) }
    }
    fun nextPage() = searchAction { search.nextPage() }

    private fun searchAction(action: suspend () -> Unit) {
        if (closed || searchJob?.isActive == true || opening.state.value !is OpenPublicationState.Idle) return
        searchJob = scope.launch { action() }
    }

    fun open(publication: Publication, pdfRecreationIndex: Int? = null) {
        if (!closed && (textReadingEnabled || epubReadingEnabled || pageReadingEnabled || pdfReadingEnabled) && searchJob?.isActive != true && search.state.value !is SearchState.Loading)
            opening.open(publication,pdfRecreationIndex)
    }

    fun back() { opening.cancel() }

    /** Discarded on source change/application disposal; a later selection creates a fresh session. */
    override fun flushProgress() { opening.flushProgress() }
    override fun close() {
        if (closed) return
        closed = true
        searchJob?.cancel()
        opening.close()
    }
}

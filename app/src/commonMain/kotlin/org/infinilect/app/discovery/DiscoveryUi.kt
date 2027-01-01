// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package org.infinilect.app.discovery

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.text.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material.*
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.infinilect.app.*
import org.infinilect.app.ui.*
import org.infinilect.core.*

/** Owned above the tab composition; a remount is not a new search/scroll intent. */
internal class DiscoverySearchViewport {
    private var previous: DiscoveryRequest? = null
    fun changed(request: DiscoveryRequest?): Boolean {
        if (previous == request) return false
        previous = request
        return true
    }
}

@Composable
internal fun UnifiedSearchScreen(application: ApplicationSession, position: LazyGridState, viewport: DiscoverySearchViewport) {
    val strings = LocalAppStrings.current
    val controller = application.discovery
    val state by controller.state.collectAsState()
    LaunchedEffect(state.request) { if (viewport.changed(state.request)) position.scrollToItem(0) }
    LaunchedEffect(controller) { controller.resume() }
    val scope = rememberCoroutineScope()
    var detail by remember(state.generation, state.readabilityMode) { mutableStateOf<DiscoveryEntry?>(null) }
    var filters by remember { mutableStateOf(false) }
    var help by remember { mutableStateOf(false) }
    DisposableEffect(controller) { onDispose { controller.pause() } }
    BoxWithConstraints(Modifier.fillMaxSize().semantics { paneTitle = strings[UiText.UI_SEARCH_DISCOVER] }.padding(horizontal = 16.dp)) {
        val headerLimit = maxHeight / 2
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val headerScroll = rememberScrollState()
            DesktopScrollbar(headerScroll, gutter = 16.dp) { bounds -> Column(bounds.fillMaxWidth().heightIn(max = headerLimit).verticalScroll(headerScroll), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Bubble only unhandled keys: focused trailing buttons must own Enter.
                    OutlinedTextField(state.query, controller::edit, Modifier.weight(1f).onKeyEvent {
                        if (it.type == KeyEventType.KeyDown && it.key == Key.Enter) { controller.submit(); true } else false
                    }, label = { Text(strings[UiText.UI_TITLE_AUTHOR_OR_KEYWORD]) }, singleLine = true, shape = MaterialTheme.shapes.medium, colors = searchFieldColors(),
                        trailingIcon = if (state.query.isNotEmpty()) ({
                            IconButton({ controller.edit("") }, Modifier.size(48.dp).semantics { contentDescription = strings[UiText.UI_CLEAR_SEARCH] }) { CloseSearchIcon() }
                        }) else null,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { controller.submit() }))
                    IconButton(controller::submit, Modifier.size(48.dp).semantics { contentDescription = strings[UiText.SEARCH] }) {
                        DestinationIcon(Destination.SEARCH, MaterialTheme.colors.onSurface)
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton({ filters = true }, Modifier.heightIn(min = 48.dp).semantics { stateDescription = strings.sourceCount(state.enabled.size) }) { Text(strings[UiText.UI_SOURCES_FILTERS]) }
                    Text(strings.number(state.enabled.size), style = MaterialTheme.typography.caption, modifier = Modifier.weight(1f))
                    IconButton({ help = true }, Modifier.size(48.dp).semantics { contentDescription = strings[UiText.UI_ABOUT_CATALOG_SEARCH] }) { Text("?", style = MaterialTheme.typography.h6) }
                }
                if (controller.filtersAvailability) ReadabilitySelector(state.readabilityMode, application::wikisourceMode)
                if (state.genre != null || state.language != null) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.genre?.let { genre -> FilterChoice(strings.status(genre.label), true) { controller.genre(null) } }
                    state.language?.let { language -> FilterChoice(strings.status(DISCOVERY_LANGUAGES.getValue(language)), true) { controller.language(null) } }
                    TextButton(controller::resetFilters, Modifier.heightIn(min = 48.dp)) { Text(strings[UiText.UI_RESET_FILTERS]) }
                }
            } }
            DesktopScrollbar(position, Modifier.weight(1f), gutter = 16.dp) { bounds -> LazyVerticalGrid(GridCells.Adaptive(148.dp), bounds.fillMaxWidth(), state = position,
                contentPadding = PaddingValues(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                fun sectionTitle(section: CatalogSection) = when (section.kind) {
                    CatalogSectionKind.ROOT -> strings.format(UiText.EXPLORE_CATALOG, strings.sourceName(application.sourceName(section.sourceId)))
                    CatalogSectionKind.POPULAR -> strings[UiText.EXPLORE_POPULAR]
                    CatalogSectionKind.RECENT -> strings[UiText.EXPLORE_RECENT]
                    CatalogSectionKind.SHELVES -> strings[UiText.EXPLORE_SHELVES]
                    CatalogSectionKind.CLASSES -> strings[UiText.EXPLORE_CLASSES]
                    CatalogSectionKind.PUBLISHED -> section.title
                }
                item(span = { GridItemSpan(maxLineSpan) }, key = "status", contentType = "status") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.section?.let { section -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(controller::leaveSection, Modifier.heightIn(min = 48.dp)) { Text(strings[UiText.EXPLORE_BACK]) }
                            Text(sectionTitle(section), Modifier.weight(1f).semantics { heading(); liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.subtitle1)
                        } }
                        if (state.loading || state.checkingReadability) LinearProgressIndicator(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite })
                        if (state.invalidQuery) Text(strings[UiText.UI_USE_AT_MOST_256_CHARACTERS_AND_NO_CONTROL_CHARACTERS], color = MaterialTheme.colors.error)
                        val status = state.resultStatus()
                        val label = when (status) {
                            DiscoveryStatus.IDLE -> UiText.DISCOVERY_SEARCH_PROMPT
                            DiscoveryStatus.SEARCHING -> UiText.DISCOVERY_SEARCHING
                            DiscoveryStatus.CHECKING -> UiText.WIKI_FILTER_CHECKING
                            DiscoveryStatus.SELECT_SOURCES -> UiText.UI_SELECT_AT_LEAST_ONE_SOURCE_SUBJECT_BROWSING_CURRENTLY_REQUIRES_INTERNET_ARCHIVE
                            DiscoveryStatus.LIMITED -> if (state.readabilityMode == ReadabilityMode.READABLE &&
                                state.catalogs.any { controller.isReadableSource(it.id) }) UiText.WIKI_FILTER_EMPTY else UiText.WIKI_FILTER_LIMIT
                            DiscoveryStatus.UNCONFIRMED -> UiText.WIKI_FILTER_EMPTY
                            DiscoveryStatus.NO_MATCHES -> UiText.DISCOVERY_NO_RESULTS
                            DiscoveryStatus.PARTIAL_ERROR -> UiText.DISCOVERY_PARTIAL_ERROR.takeIf { state.catalogs.any { row -> row.assessmentFailed } }
                            DiscoveryStatus.PENDING, null -> null
                        }
                        label?.let { Text(strings[it], modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
                        val canShowAll = state.readabilityMode == ReadabilityMode.READABLE && (status == DiscoveryStatus.UNCONFIRMED ||
                            status in setOf(DiscoveryStatus.LIMITED, DiscoveryStatus.PARTIAL_ERROR) && state.catalogs.any { controller.isReadableSource(it.id) })
                        if (canShowAll) TextButton({ application.wikisourceMode(ReadabilityMode.ALL) }, Modifier.heightIn(min = 48.dp)) {
                            Text(strings[UiText.WIKI_FILTER_SHOW_ALL])
                        }
                        state.catalogs.forEach { source ->
                            if (source.failed) Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(strings.status(catalogFailureMessage(application.sourceName(source.id), source.failure)), Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite })
                                TextButton({ controller.retry(source.id) }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = strings.format(UiText.UI_RETRY_1_S, strings.sourceName(application.sourceName(source.id))) }) { Text(strings[UiText.RETRY]) }
                            }
                        }
                    }
                }
                // The start of a catalog already brings its most read works: their list opens from their heading.
                val featured = state.sections.firstOrNull { it.kind == CatalogSectionKind.POPULAR }
                    ?.takeIf { state.section?.kind == CatalogSectionKind.ROOT && state.entries.isNotEmpty() }
                items(if (state.request == null && !state.invalidQuery) controller.catalogRoots else state.sections.filter { it != featured },
                    key = { "section:${it.sourceId.value}:${it.key}" }, span = { GridItemSpan(maxLineSpan) }, contentType = { "section" }) { section ->
                    SectionRow(sectionTitle(section)) { controller.explore(section) }
                }
                featured?.let { section -> item(span = { GridItemSpan(maxLineSpan) }, key = "featured", contentType = "section") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(sectionTitle(section), Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.subtitle1)
                        TextButton({ controller.explore(section) }, Modifier.heightIn(min = 48.dp)) { Text(strings[UiText.UI_VIEW_ALL]) }
                    }
                } }
                items(state.entries, key = { it.publication.id.resultKey() }, contentType = { "publication" }) { entry ->
                    DiscoveryTile(entry, application, Modifier.fillMaxWidth()) { detail = entry }
                }
                val pending = state.catalogs.flatMap { it.candidates }
                if (state.readabilityMode == ReadabilityMode.READABLE && pending.isNotEmpty() && !state.checkingReadability) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "wiki-pending") {
                        Column {
                            Text(strings[UiText.WIKI_PENDING_HEADING], style = MaterialTheme.typography.subtitle2)
                            Text(strings[UiText.WIKI_PENDING_HINT], style = MaterialTheme.typography.body2)
                        }
                    }
                    items(pending, key = { "pending:" + it.publication.id.resultKey() }, span = { GridItemSpan(maxLineSpan) }) { entry ->
                        Column {
                            TextButton({ detail = entry }, Modifier.heightIn(min = 48.dp)) {
                                Text(strings.format(UiText.WIKI_PENDING_OPEN, entry.publication.title))
                            }
                            if (entry.readability == CatalogReadability.TEMPORARY_ERROR) {
                                Text(strings[if (entry.readabilityFailure == CatalogErrorKind.TIMEOUT)
                                    UiText.WIKI_EPUB_CHECK_TIMEOUT else UiText.WIKI_EPUB_TEMPORARY],
                                    style = MaterialTheme.typography.caption)
                                TextButton({ controller.retryReadability(entry.publication.id) },
                                    Modifier.heightIn(min = 48.dp).semantics {
                                        contentDescription = strings.format(UiText.UI_RETRY_1_S, entry.publication.title)
                                    }) { Text(strings[UiText.RETRY]) }
                            }
                        }
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }, key = "more", contentType = "status") {
                    Column {
                        val more = state.catalogs.filter { it.nextToken != null && it.pages < 4 && !it.loading && !it.failed }
                        val wikiMore = more.filter { controller.isReadableSource(it.id) }
                        if (state.catalogs.any { it.assessmentFailed } && state.resultStatus() != DiscoveryStatus.PARTIAL_ERROR)
                            Text(strings[UiText.DISCOVERY_PARTIAL_ERROR], style = MaterialTheme.typography.caption)
                        if (state.catalogs.any { it.nextToken != null && it.pages >= 4 })
                            Text(strings[UiText.UI_SHOWING_UP_TO_100_RESULTS_PER_SOURCE_REFINE_YOUR_SEARCH_FOR_MORE], style = MaterialTheme.typography.caption)
                        if (wikiMore.isNotEmpty() && !state.checkingReadability) {
                            var expanded by remember(state.generation, state.readabilityMode) { mutableStateOf(false) }
                            Box {
                                TextButton({ expanded = true }, Modifier.heightIn(min = 48.dp)) { Text(strings[UiText.WIKI_MORE_EDITIONS]) }
                                DropdownMenu(expanded, { expanded = false }) {
                                    wikiMore.forEach { result ->
                                        DropdownMenuItem({ expanded = false; controller.more(result.id) }) {
                                            Text(strings.sourceName(application.sourceName(result.id)))
                                        }
                                    }
                                }
                            }
                        }
                        more.filterNot { controller.isReadableSource(it.id) }.forEach { result ->
                            TextButton({ controller.more(result.id) }, Modifier.heightIn(min = 48.dp)) {
                                Text(strings.format(UiText.UI_MORE_FROM_1_S, strings.sourceName(application.sourceName(result.id))))
                            }
                        }
                        Text(strings[UiText.UI_CATALOG_PRESENCE_IS_NOT_PERMISSION_TO_DOWNLOAD_OR_PROOF_OF_RIGHTS_IN_YOUR_COUNTR], style = MaterialTheme.typography.caption)
                    }
                }
            } }
        }
        if (filters) AlertDialog(onDismissRequest = { filters = false }, title = { Text(strings[UiText.UI_FILTERS]) },
            text = {
                val scroll = rememberScrollState()
                DesktopScrollbar(scroll, gutter = 16.dp) { bounds -> Column(bounds.heightIn(max = maxHeight * .6f).verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(strings[UiText.UI_SOURCES], style = MaterialTheme.typography.subtitle2)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        application.catalogOptions.forEach { option -> FilterChoice(
                            if (option.supportsIntegratedReading) strings.sourceName(option.name) else strings.format(UiText.SOURCE_CATALOG_ONLY_NAME, strings.sourceName(option.name)),
                            option.source.id in state.enabled) { controller.filter(option.source.id) } }
                    }
                    Text(strings[UiText.UI_LANGUAGE], style = MaterialTheme.typography.subtitle2)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChoice(strings[UiText.UI_ALL_LANGUAGES], state.language == null) { controller.language(null) }
                        DISCOVERY_LANGUAGES.forEach { (code, label) -> FilterChoice(strings.status(label), state.language == code) { controller.language(code) } }
                    }
                    Text(strings[UiText.UI_SUBJECT_INTERNET_ARCHIVE], style = MaterialTheme.typography.subtitle2)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Genre.entries.forEach { genre -> FilterChoice(strings.status(genre.label), state.genre == genre) { controller.genre(genre.takeUnless { it == state.genre }) } }
                    }
                } }
            }, confirmButton = { TextButton({ filters = false }, Modifier.heightIn(min = 48.dp)) { Text(strings[UiText.DONE]) } },
            dismissButton = { TextButton(controller::resetFilters, Modifier.heightIn(min = 48.dp)) { Text(strings[UiText.UI_RESET_FILTERS]) } })
        if (help) AlertDialog(onDismissRequest = { help = false }, title = { Text(strings[UiText.UI_ABOUT_CATALOG_SEARCH]) },
            text = { val scroll = rememberScrollState(); DesktopScrollbar(scroll, gutter = 16.dp) { bounds -> Column(bounds.heightIn(max = maxHeight * .6f).verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (controller.hasReadableSources) Text(strings[UiText.WIKI_SEARCH_AUTO_NOTE])
                Text(strings[UiText.UI_SUBJECTS_SEARCH_INTERNET_ARCHIVE_S_LIMITED_CC0_TEXT_CATALOG_NOT_THE_WHOLE_ARCHIV]); Text(strings[UiText.UI_LANGUAGES_FILTER_RETURNED_METADATA_MISSING_LANGUAGE_IS_EXCLUDED]); Text(strings[UiText.UI_CATALOG_PRESENCE_IS_NOT_PERMISSION_TO_DOWNLOAD_OR_PROOF_OF_RIGHTS_IN_YOUR_COUNTR]); Text(strings[UiText.DISCOVERY_PRIVACY]); Text(strings[UiText.UI_ADVERTISED_GUTENBERG_THUMBNAILS_ARE_OPTIONAL_OTHER_OR_UNAVAILABLE_ARTWORK_USES_A])
            } } }, confirmButton = { TextButton({ help = false }) { Text(strings[UiText.DONE]) } })
    }
    detail?.let { entry ->
        DiscoveryDetails(entry, application) {
            detail = null
            scope.launch { controller.refreshReadability(entry.publication) }
        }
    }
}

@Composable
private fun CloseSearchIcon() {
    val color = MaterialTheme.colors.onSurface
    Canvas(Modifier.size(20.dp).clearAndSetSemantics {}) {
        drawLine(color, androidx.compose.ui.geometry.Offset(size.width * .25f, size.height * .25f), androidx.compose.ui.geometry.Offset(size.width * .75f, size.height * .75f), 2.dp.toPx())
        drawLine(color, androidx.compose.ui.geometry.Offset(size.width * .75f, size.height * .25f), androidx.compose.ui.geometry.Offset(size.width * .25f, size.height * .75f), 2.dp.toPx())
    }
}

@Composable
internal fun ReadabilitySelector(mode: ReadabilityMode, select: (ReadabilityMode) -> Unit) {
    val strings = LocalAppStrings.current
    val large = LocalDensity.current.fontScale > 1.3f
    if (large) Text(strings[UiText.WIKI_FILTER_LABEL], style = MaterialTheme.typography.caption)
    Row(Modifier.fillMaxWidth().selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
        if (!large) Text(strings[UiText.WIKI_FILTER_LABEL], Modifier.weight(0.9f), style = MaterialTheme.typography.caption)
        for ((choice, label) in listOf(ReadabilityMode.READABLE to UiText.WIKI_FILTER_READABLE, ReadabilityMode.ALL to UiText.WIKI_FILTER_ALL)) {
            Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(MaterialTheme.shapes.small)
                .background(if (mode == choice) MaterialTheme.colors.primary.copy(alpha = 0.14f) else MaterialTheme.colors.surface)
                .selectable(mode == choice, role = Role.RadioButton, onClick = { select(choice) }),
                contentAlignment = Alignment.Center) {
                Text(strings[label], textAlign = TextAlign.Center, style = MaterialTheme.typography.body2,
                    color = if (mode == choice) MaterialTheme.colors.primary else MaterialTheme.colors.onSurface)
            }
        }
    }
}

@Composable
private fun SectionRow(title: String, open: () -> Unit) {
    Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(MaterialTheme.shapes.small).background(MaterialTheme.colors.onSurface.copy(alpha = .06f))
        .clickable(role = Role.Button, onClick = open).padding(horizontal = 12.dp, vertical = 8.dp), contentAlignment = Alignment.CenterStart) {
        Text(title, style = MaterialTheme.typography.body1)
    }
}

@Composable
private fun FilterChoice(label: String, selected: Boolean, click: () -> Unit) {
    Box(Modifier.heightIn(min = 48.dp).clip(MaterialTheme.shapes.small).toggleable(value = selected, role = Role.Checkbox, onValueChange = { click() })
        .semantics { this.selected = selected }.padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
        Text(label, style = MaterialTheme.typography.body2, modifier = Modifier
            .background(if (selected) MaterialTheme.colors.primary.copy(alpha = .14f) else MaterialTheme.colors.onSurface.copy(alpha = .06f), MaterialTheme.shapes.small)
            .padding(horizontal = 12.dp, vertical = 8.dp))
    }
}

@Composable
internal fun DiscoveryTile(entry: DiscoveryEntry, application: ApplicationSession, modifier: Modifier = Modifier, open: () -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // Reuse owned local art or a source-advertised bounded thumbnail; never acquire book bytes.
        HomeCover(entry.publication, if (entry.thumbnail != null || entry.publication.id.sourceId.value == "local-imports") application.covers else null,
            null, false, Modifier.align(Alignment.CenterHorizontally), caption = true) { open() }
        // LazyRow measures only its active children. Reserve the same scalable text slots
        // so missing metadata or a wrapped attribution cannot rebase the vertical Home list
        // as different cards enter the horizontal viewport. Empty slots invent no metadata.
        Text(entry.publication.authors.joinToString("; "), minLines = 1, maxLines = 1,
            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.caption)
        val strings = LocalAppStrings.current
        entry.readability?.let { Text(strings[it.resultLabel()], style = MaterialTheme.typography.caption, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        val sourceName = strings.sourceName(application.sourceName(entry.publication.id.sourceId))
        Text(if (application.supportsIntegratedReading(entry.publication.id.sourceId)) sourceName else strings.format(UiText.SOURCE_CATALOG_ONLY_NAME, sourceName), minLines = 1, maxLines = 1,
            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.caption)
        Text(entry.publication.languages.joinToString(", "), minLines = 1, maxLines = 1,
            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.caption)
    }
}

@Composable
internal fun DiscoveryDetails(entry: DiscoveryEntry, application: ApplicationSession, close: () -> Unit) {
    val strings = LocalAppStrings.current
    val record = detailsProgress(application, entry.publication.id, null)
    PublicationDetails(entry.publication, application.sourceName(entry.publication.id.sourceId), entry.publication.resources.map { it.format },
        record, close, cover = { DetailsCover(entry.publication, if (entry.thumbnail != null || entry.publication.id.sourceId.value == "local-imports") application.covers else null) },
        descriptions = application.descriptions, suppliedSynopsis = entry.description, subjects = entry.subjects,collections=application.collections,downloads=application.downloads,organizationCovers=application.covers,catalog=application.catalogSource(entry.publication.id)) {
        if (application.canRetry(entry.publication)) PublicationReadAction(record) { close(); application.openDiscovered(entry.publication) }
        else Text(strings[UiText.UI_CATALOG_METADATA_ONLY_ACQUISITION_IS_UNAVAILABLE_FOR_THIS_SOURCE], style = MaterialTheme.typography.body2)
        if (application.catalogSource(entry.publication.id)==null && entry.publication.rights == null) Text(strings[UiText.UI_NO_SOURCE_RIGHTS_STATEMENT_WAS_SUPPLIED_LEGAL_AVAILABILITY_IS_UNDETERMINED], style = MaterialTheme.typography.caption)
    }

}

@Composable
internal fun DiscoveryPreferenceControls(preferences: DiscoveryPreferences, change: (DiscoveryPreferences) -> Unit) {
    val strings = org.infinilect.app.ui.LocalAppStrings.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(strings[org.infinilect.app.ui.UiText.DISCOVERY], style = MaterialTheme.typography.h6, modifier = Modifier.semantics { heading() })
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
            value = preferences.showCatalogOnlySources, role = Role.Switch,
            onValueChange = { change(preferences.copy(showCatalogOnlySources = it)) }),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(strings[UiText.SOURCE_SHOW_CATALOG_ONLY])
                Text(strings[UiText.SOURCE_SHOW_CATALOG_ONLY_DESCRIPTION], style = MaterialTheme.typography.caption)
            }
            Switch(preferences.showCatalogOnlySources, null)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(strings[org.infinilect.app.ui.UiText.ONLINE_DISCOVERY], Modifier.weight(1f)); Switch(preferences.homeEnabled, { change(preferences.copy(homeEnabled = it)) }, Modifier.semantics { contentDescription = strings[org.infinilect.app.ui.UiText.ONLINE_DISCOVERY] })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(strings[org.infinilect.app.ui.UiText.LOCAL_INTERESTS], Modifier.weight(1f)); Switch(preferences.personalized, { change(preferences.copy(personalized = it)) }, Modifier.semantics { contentDescription = strings[org.infinilect.app.ui.UiText.LOCAL_INTERESTS] })
        }
        Text(strings[org.infinilect.app.ui.UiText.RECOMMENDATION_NOTICE], style = MaterialTheme.typography.body2)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Genre.entries.forEach { genre -> FilterChoice(strings[when(genre) {
                Genre.SCIENCE_FICTION -> org.infinilect.app.ui.UiText.SCIENCE_FICTION
                Genre.FANTASY -> org.infinilect.app.ui.UiText.FANTASY
                Genre.MYSTERY -> org.infinilect.app.ui.UiText.MYSTERY
                Genre.HISTORY -> org.infinilect.app.ui.UiText.GENRE_HISTORY
                Genre.PHILOSOPHY -> org.infinilect.app.ui.UiText.PHILOSOPHY
                Genre.ADVENTURE -> org.infinilect.app.ui.UiText.ADVENTURE
                Genre.ROMANCE -> org.infinilect.app.ui.UiText.ROMANCE
            }], genre in preferences.interests) {
                change(preferences.copy(interests = preferences.interests.toMutableSet().apply { if (!add(genre)) remove(genre) }))
            } }
        }
        TextButton({ change(preferences.copy(interests = emptySet(), inferenceAfter = kotlin.time.Clock.System.now().toEpochMilliseconds())) }, Modifier.heightIn(min = 48.dp)) { Text(strings[org.infinilect.app.ui.UiText.RESET_RECOMMENDATIONS]) }
        Text(strings[org.infinilect.app.ui.UiText.DISCOVERY_PRIVACY], style = MaterialTheme.typography.caption)
        Text(strings[org.infinilect.app.ui.UiText.DISCOVERY_COUNTRY], style = MaterialTheme.typography.caption)
    }
}

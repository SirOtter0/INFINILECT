// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package org.infinilect.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.infinilect.core.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import org.infinilect.app.discovery.CatalogPublicationSource

internal fun PublicationSnapshot.displayPublication() = Publication(id, title, type, authors, languages = languages, sourceUrl = sourceUrl, rights = rights)

internal fun publicationProgress(records: Collection<ReadingProgress>, id: PublicationId): ReadingProgress? {
    var newest: ReadingProgress? = null
    for (record in records) if (record.id.publicationId == id &&
        (newest == null || record.updatedAtEpochMillis > newest.updatedAtEpochMillis)) newest = record
    return newest
}

/** One index per immutable progress snapshot, rather than scanning it in every lazy item. */
internal fun indexPublicationProgress(records: Collection<ReadingProgress>): Map<PublicationId, ReadingProgress> = buildMap {
    for (record in records) {
        val id = record.id.publicationId
        if (get(id)?.let { it.updatedAtEpochMillis >= record.updatedAtEpochMillis } != true) put(id, record)
    }
}
internal fun publicationFormat(formats: List<PublicationFormat>) = formats.distinct().joinToString(" · ") { it.name }.ifEmpty { "Format checked when opening" }

/** Live records win. A bounded, cancellable read-only lookup fills the restart-only gap. */
@Composable
internal fun detailsProgress(application: org.infinilect.app.ApplicationSession, id: PublicationId, known: ReadingProgress?): ReadingProgress? {
    val value by key(id) { produceState(known, application, known) {
        value = known ?: application.savedPublicationProgress(id)
    } }
    return value
}

/** Printed cover only: the current publication contract exposes no cover resource.
 * No new network request or decoded image cache is introduced for catalog presentation. */
@Composable
private fun PublicationMark(publication: Publication) {
    Spacer(Modifier.width(64.dp).aspectRatio(2f/3f).clip(CoverShape).printedCover(coverSeed(publication.id), publication.printsHalftone).clearAndSetSemantics {})
}

@Composable
internal fun PublicationCard(publication: Publication, source: String, progress: ReadingProgress? = null,
    details: () -> Unit, actions: @Composable () -> Unit) {
    val strings = LocalAppStrings.current
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, elevation = 0.dp) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Top) {
                PublicationMark(publication)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(publication.title, style = MaterialTheme.typography.h6, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    if (publication.authors.isNotEmpty()) Text(publication.authors.joinToString("; "), style = MaterialTheme.typography.body2,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(strings.sourceName(source), style = MaterialTheme.typography.caption, color = MaterialTheme.colors.onSurface.copy(alpha = .72f))
                    if (progress != null) {
                        Text(strings.format(UiText.UI_1_S_READ, (progress.progression * 100).toInt()), style = MaterialTheme.typography.caption)
                        ReadingPlace(progress.progression.toFloat(), Modifier.fillMaxWidth().height(8.dp))
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                actions()
                TextButton(details, Modifier.heightIn(min = 48.dp).semantics { contentDescription = strings.format(UiText.UI_DETAILS_FOR_1_S, publication.title) }) { Text(strings[UiText.UI_DETAILS]) }
            }
        }
    }
}

@Composable
internal fun PublicationDetails(publication: Publication, source: String, formats: List<PublicationFormat> = emptyList(),
    progress: ReadingProgress? = null, close: () -> Unit, cover: (@Composable () -> Unit)? = null,
    descriptions: PublicationDescriptions? = null, suppliedSynopsis: String? = null, subjects: List<String> = emptyList(), dismissOverlay: (() -> Boolean)? = null, collections: org.infinilect.app.collections.CollectionsController? = null, organizationCovers: org.infinilect.app.covers.PublicationCovers? = null, downloads: org.infinilect.app.downloads.OfflineDownloads? = null, catalog: CatalogPublicationSource? = null, actions: @Composable () -> Unit) {
    val strings = LocalAppStrings.current
    val feedback = remember {SnackbarHostState()}
    val focus = remember { FocusRequester() }
    val synopsis by key(publication.id,descriptions) { produceState<String?>(null, publication.id, descriptions) {
        try { value = descriptions?.get(publication.id) }
        catch (error: CancellationException) { throw error }
        catch (_: Exception) { /* Optional metadata must not prevent opening a publication. */ }
    } }
    var expanded by remember(publication.id) { mutableStateOf(false) }
    var catalogRetry by remember(publication.id,catalog) {mutableIntStateOf(0)}
    var verifyEpub by remember(publication.id,catalog) {mutableStateOf(false)}
    val catalogState by catalogPresentation(catalog,publication.id,catalogRetry,verifyEpub)
    val uriHandler=androidx.compose.ui.platform.LocalUriHandler.current
    val displayed=catalogState.info?.metadata?.takeIf {it.id==publication.id} ?: publication
    val retained by key(downloads,publication.id) {
        remember(downloads,publication.id) {
            downloads?.available?.map {publication.id in it}?.distinctUntilChanged() ?: flowOf(false)
        }.collectAsState(false)
    }
    val scroll = remember(publication.id) { androidx.compose.foundation.ScrollState(0) }
    val dismiss = { if(dismissOverlay?.invoke()!=true) close() }
    CompositionLocalProvider(LocalCatalogActions provides catalogActionPolicy(catalog!=null,catalogState,retained)) {
    Dialog(dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing), contentAlignment = Alignment.Center) {
            val compact = maxWidth < 600.dp
            val frame = if (compact) Modifier.fillMaxSize() else Modifier.widthIn(max = 720.dp).fillMaxWidth(.94f).heightIn(max = maxHeight - 24.dp)
            // Large text and narrow windows need the width more than the cover does.
            val coverWidth = if (LocalDensity.current.fontScale > 1.3f || maxWidth < 340.dp) 104.dp else if (compact) 136.dp else 184.dp
            val stage = remember(coverWidth) { CoverStageState(coverWidth) }
            Surface(frame.onKeyEvent {
                if (it.type == KeyEventType.KeyDown && it.key == Key.Escape) { dismiss(); true } else false
            }.semantics { paneTitle = strings[UiText.UI_PUBLICATION_DETAILS] },
                color = MaterialTheme.colors.background,
                shape = if (compact) androidx.compose.ui.graphics.RectangleShape else MaterialTheme.shapes.large, elevation = 0.dp) {
                Box {
                Column {
                    // Fixed bar: the first row of the light, so that the stage below continues it.
                    Box(Modifier.stageLight(stage, edge = true)) { StageTheme(stage) {
                        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(strings[UiText.UI_PUBLICATION_DETAILS], style = MaterialTheme.typography.subtitle1, modifier = Modifier.weight(1f).semantics { heading() })
                            TextButton(close, Modifier.focusRequester(focus).heightIn(min = 48.dp), colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) { Text(strings[UiText.CLOSE]) }
                        }
                    } }
                    DesktopScrollbar(scroll, Modifier.weight(1f, fill = false)) { bounds -> Column(bounds.verticalScroll(scroll)) {
                    Box(Modifier.fillMaxWidth().stageLight(stage)) { StageTheme(stage) {
                        Row(Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 20.dp).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            cover?.invoke()
                            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(displayed.title, style = if (compact) MaterialTheme.typography.h5 else MaterialTheme.typography.h4)
                                if (displayed.authors.isNotEmpty()) Text(displayed.authors.joinToString("; "),style=MaterialTheme.typography.body2,color=Color.White.copy(alpha=.9f))
                                if(progress!=null) {
                                    Spacer(Modifier.weight(1f))
                                    Text(strings.format(UiText.UI_1_S_READ,(progress.progression*100).toInt()),style=MaterialTheme.typography.body2)
                                    ReadingPlace(progress.progression.toFloat(),Modifier.fillMaxWidth().height(6.dp).clip(CoverShape),rest=Color.White.copy(alpha=.28f))
                                }
                            }
                        }
                    } }
                    Column(Modifier.padding(horizontal=16.dp,vertical=16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        // The reading action follows the cover. Catalog publications state first what can be read.
                        if(catalog==null) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { actions() }
                        if(catalog!=null) CatalogPublicationStatus(source,catalogState,uriHandler::openUri,if(catalog.canCheckEpub)({verifyEpub=true;catalogRetry++}) else null) {verifyEpub=false;catalogRetry++}
                        if(collections!=null) PublicationOrganizationActions(displayed,collections,organizationCovers,feedback,downloads)
                        else downloads?.let {Row {org.infinilect.app.downloads.DownloadAction(displayed,it)}}
                        downloads?.let {manager ->
                            org.infinilect.app.downloads.DownloadFailureMessage(publication.id,manager)
                            when(manager.backend.capability(publication.id)) {
                                org.infinilect.app.downloads.DownloadCapability.IMPORTED -> Text(strings[UiText.DL_IMPORTED],style=MaterialTheme.typography.caption)
                                org.infinilect.app.downloads.DownloadCapability.UNSUPPORTED -> Text(strings[UiText.DL_NOT_ALLOWED],style=MaterialTheme.typography.caption)
                                else -> Unit
                            }
                        }
                        if(catalog!=null) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { actions() }
                        (suppliedSynopsis ?: catalogState.info?.description ?: synopsis)?.let { text ->
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(strings[UiText.UI_SYNOPSIS], style = MaterialTheme.typography.subtitle1, modifier = Modifier.semantics { heading() })
                                Text(if (expanded) text else descriptionExcerpt(text), style = MaterialTheme.typography.body1)
                                if (text.length > DescriptionPolicy.EXCERPT) TextButton({ expanded = !expanded },
                                    Modifier.heightIn(min = 48.dp).semantics { stateDescription = if (expanded) strings[UiText.UI_EXPANDED] else strings[UiText.UI_COLLAPSED] }) {
                                    Text(if (expanded) strings[UiText.UI_SHOW_LESS] else strings[UiText.UI_READ_MORE])
                                }
                            }
                        }
                        val categories = subjects.ifEmpty { catalogState.info?.subjects.orEmpty() }
                        if (categories.isNotEmpty()) DetailLine(strings[UiText.UI_CATEGORIES], categories.joinToString("; "))
                        DetailLine(strings[UiText.UI_SOURCE], strings.sourceName(source))
                        DetailLine(strings[UiText.UI_FORMAT], if(catalog!=null) catalogState.info?.let {it.publishedFormat?.name ?: strings[it.epubState.label()]} ?: strings[UiText.WIKI_CATALOG_CHECKING] else if(formats.isEmpty()) strings[UiText.UI_FORMAT_CHECKED_WHEN_OPENING] else publicationFormat(formats))
                        if (displayed.languages.isNotEmpty()) DetailLine(strings[UiText.UI_LANGUAGES], displayed.languages.joinToString(", "))
                        if (progress != null) DetailLine(strings[UiText.UI_READING_PROGRESS], strings.format(UiText.UI_1_S_READ, (progress.progression * 100).toInt()))
                        displayed.rights?.let { DetailLine(strings[UiText.UI_SOURCE_RIGHTS_STATEMENT], it) }
                        displayed.sourceUrl?.let { DetailLine(strings[UiText.UI_SOURCE_REFERENCE], it) }
                        Surface(color=MaterialTheme.colors.onSurface.copy(alpha=.05f),shape=MaterialTheme.shapes.small) {
                            Text(strings[UiText.UI_AVAILABILITY_DOES_NOT_ESTABLISH_RIGHTS_IN_EVERY_COUNTRY_SAVED_METADATA_DOES_NOT],Modifier.padding(12.dp),style = MaterialTheme.typography.caption)
                        }
                    }
                    } }
                }
                SnackbarHost(feedback,Modifier.align(Alignment.BottomCenter).padding(12.dp).semantics {liveRegion=LiveRegionMode.Polite})
                }
            }
        }
        LaunchedEffect(Unit) { focus.requestFocus() }
    }
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, Modifier.weight(.4f), style = MaterialTheme.typography.body2, color = MaterialTheme.colors.onSurface.copy(alpha = .72f))
        Text(value, Modifier.weight(.6f), style = MaterialTheme.typography.body2)
    }
}

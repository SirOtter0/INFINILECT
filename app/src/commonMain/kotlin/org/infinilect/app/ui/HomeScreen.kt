// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.infinilect.app.*
import org.infinilect.core.*
import org.infinilect.app.discovery.*
import org.infinilect.app.diagnostics.*

internal fun homeRecentLibrary(entries: List<LibraryEntry>): List<PublicationSnapshot> = entries.sortedByDescending { it.addedAtEpochMillis }
    .distinctBy { it.publication.id }.take(8).map { it.publication }
internal fun homeContinue(history: List<HistoryEntry>, progress: List<ReadingProgress>): List<PublicationSnapshot> = history
    .sortedByDescending { it.lastOpenedAtEpochMillis }.distinctBy { it.publication.id }
    .filter { publicationProgress(progress,it.publication.id)!=null }.take(8).map { it.publication }

/** Local sections remain independent of optional bounded discovery; neither owns reader state. */
@Composable
internal fun HomeScreen(application: ApplicationSession, preferences: ApplicationAppearanceState,
    progress: List<ReadingProgress>, settings: ApplicationAppearancePreferences?, position: LazyListState,
    importAction: (() -> Unit)?, editProfile: () -> Unit, settingsFailed: Boolean = false) {
    val strings = LocalAppStrings.current
    val library by application.collections.library.collectAsState()
    val history by application.collections.history.collectAsState()
    val progressById = remember(progress) { indexPublicationProgress(progress) }
    val continued = remember(history.entries, progress) { homeContinue(history.entries,progress) }
    val added = remember(library.entries) { homeRecentLibrary(library.entries) }
    val online by application.homeDiscovery.state.collectAsState()
    // Home uses publication metadata, not Search's query/filter/loading state.
    val searchEntries by remember(application) {
        application.discovery.state.map { it.entries }.distinctUntilChanged()
    }.collectAsState(application.discovery.state.value.entries)
    var onlineDetail by remember { mutableStateOf<DiscoveryEntry?>(null) }
    LaunchedEffect(preferences.loaded, preferences.discovery) {
        if (preferences.loaded) application.homeDiscovery.refresh(preferences.discovery)
    }
    DisposableEffect(application) {
        application.technicalDiagnostics.event(TechnicalEvent.HOME_VISIBLE)
        onDispose {
            application.technicalDiagnostics.event(TechnicalEvent.HOME_DISPOSED)
            application.homeDiscovery.pause()
        }
    }
    val known = remember(online.rows, searchEntries) { (online.rows.flatMap { it.entries } + searchEntries).associateBy { it.publication.id } }
    val inferred = remember(preferences.discovery.personalized, preferences.discovery.inferenceAfter, history.entries, known) { if (preferences.discovery.personalized) history.entries
        .filter { it.lastOpenedAtEpochMillis > preferences.discovery.inferenceAfter }.take(20)
        .flatMap { known[it.publication.id]?.genres.orEmpty() }.groupingBy { it }.eachCount() else emptyMap() }
    val interests = if (preferences.discovery.personalized) preferences.discovery.interests else emptySet()
    val personalized = preferences.discovery.personalized && (interests.isNotEmpty() || inferred.isNotEmpty())
    val recommendations = remember(online.rows, interests, library.entries, inferred) { rankRecommendations(online.rows.flatMap { it.entries }, interests,
        library.entries.map { it.publication.id }.toSet(), inferred) }
    var detail by remember { mutableStateOf<PublicationSnapshot?>(null) }
    var format by remember { mutableStateOf<PublicationFormat?>(null) }
    val error by application.collections.error.collectAsState()
    val nothingYet=library.entries.isEmpty() && history.entries.isEmpty() && !library.loading && !history.loading && !library.failed && !history.failed
    DesktopScrollbar(position) { bounds -> LazyColumn(bounds.fillMaxSize().semantics { paneTitle=strings[UiText.HOME] }, state=position, contentPadding=PaddingValues(start=HOME_MARGIN,top=4.dp,end=HOME_MARGIN,bottom=16.dp), verticalArrangement=Arrangement.spacedBy(16.dp)) {
        item(key="greeting") {
            Column(verticalArrangement=Arrangement.spacedBy(4.dp)) {
                Text(preferences.profile.displayName?.let { strings.format(UiText.HELLO_NAME, it) } ?: strings[UiText.HELLO],style=MaterialTheme.typography.h4,modifier=Modifier.semantics { heading() })
                Text(strings[UiText.GREETING_SUBTITLE],style=MaterialTheme.typography.body1,color=MaterialTheme.colors.onBackground.copy(alpha=.75f))
            }
        }
        if (preferences.loaded && !preferences.profile.setupHandled && settings!=null) item(key="profile-setup") {
            Surface(shape=MaterialTheme.shapes.medium) {
                Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Text(strings[UiText.UI_MAKE_THIS_SPACE_YOURS],style=MaterialTheme.typography.subtitle1)
                    Text(strings[UiText.UI_A_NAME_IS_OPTIONAL_CHOOSE_A_RESIDENCE_COUNTRY_FOR_FUTURE_DISCOVERY_NO_ONLINE_ACC])
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        TextButton(editProfile,Modifier.heightIn(min=48.dp)) { Text(strings[UiText.UI_SET_UP_PROFILE]) }
                        TextButton({settings.changeProfile(preferences.profile.copy(setupHandled=true))},Modifier.heightIn(min=48.dp)) { Text(strings[UiText.SET_UP_LATER]) }
                    }
                }
            }
        }
        if (settingsFailed) item(key="settings-error") {
            FeedbackCard(strings[UiText.SETTINGS_SAVE_ERROR],strings[UiText.UI_YOUR_PROFILE_APPLIES_FOR_NOW_RETRY_TO_KEEP_IT_AFTER_RESTARTING],error=true,
                action=strings[UiText.RETRY_SETTINGS],onAction={settings?.retry()})
        }
        error?.let { message -> item(key="collection-error") { FeedbackCard(strings[UiText.UI_CHANGE_COULD_NOT_BE_SAVED],strings.status(message),error=true) } }
        if (library.failed || history.failed) item(key="storage-error") {
            FeedbackCard(strings[UiText.UI_LOCAL_COLLECTION_UNAVAILABLE],strings[UiText.UI_YOUR_PUBLICATIONS_AND_POSITIONS_HAVE_NOT_BEEN_REMOVED],error=true,
                action=strings[UiText.UI_TRY_AGAIN],onAction={application.collections.refreshLibrary();application.collections.refreshHistory()})
        }
        if (continued.isNotEmpty()) item(key="continue") { BoxWithConstraints(Modifier.pageBleed()) {
            val wide=applicationNavigationWide(maxWidth.value)
            // A sliver of the next cover shows that the row continues.
            val room=maxWidth-HOME_MARGIN*2
            val lead=minOf(if(wide) 500.dp else 460.dp,if(continued.size>1) room*.92f else room)
            CoverStage(Modifier.fillMaxWidth(),coverWidth=if(wide) 192.dp else 164.dp) {
                Column(Modifier.padding(start=HOME_MARGIN,top=8.dp,end=HOME_MARGIN,bottom=20.dp)) {
                HomeSection(strings[UiText.CONTINUE_READING],strings[UiText.VIEW_HISTORY],{application.navigate(Destination.HISTORY)},onStage=true) {
                    HomeCarousel {
                        val latest=continued.first()
                        item(key=latest.id.resultKey(),contentType="lead") {
                            HomeLead(remember(latest) { latest.displayPublication() },application.covers,progressById[latest.id],
                                Modifier.width(lead)) { application.openSaved(latest) }
                        }
                        items(continued.drop(1),key={it.id.resultKey()},contentType={"publication"}) { publication ->
                            HomeCover(remember(publication) { publication.displayPublication() },application.covers,progressById[publication.id],resume=true,caption=true) { application.openSaved(publication) }
                        }
                    }
                }
                }
            }
        } }
        if (preferences.discovery.homeEnabled && recommendations.isNotEmpty()) item(key="discovery-recommendations") {
            HomeSection(if (personalized) strings[UiText.UI_RECOMMENDED_FOR_YOU] else strings[UiText.UI_EXPLORE_THE_CATALOGS],strings[UiText.UI_VIEW_SEARCH],{application.navigate(Destination.SEARCH)}) {
                Text(if (personalized) strings[UiText.UI_BASED_ON_SELECTED_INTERESTS_AND_KNOWN_SUBJECTS_IN_LOCAL_READING_ACTIVITY] else strings[UiText.UI_GENERAL_CATALOG_DISCOVERY_NOT_PERSONALIZED],style=MaterialTheme.typography.caption)
                HomeCarousel {
                    items(recommendations,key={it.publication.id.resultKey()},contentType={"publication"}) { entry -> DiscoveryTile(entry,application,Modifier.width(144.dp)) { onlineDetail=entry } }
                }
            }
        }
        if (added.isNotEmpty()) item(key="added") {
            HomeSection(strings[UiText.RECENTLY_ADDED],strings[UiText.VIEW_LIBRARY],{application.navigate(Destination.LIBRARY)}) {
                HomeCarousel {
                    items(added,key={it.id.resultKey()},contentType={"publication"}) { publication ->
                        HomeCover(remember(publication) { publication.displayPublication() },application.covers,progressById[publication.id],resume=false,caption=true) { detail=publication;format=it }
                    }
                }
            }
        }
        // An empty library starts with the local file; optional catalogs follow.
        if (nothingYet && !preferences.discovery.homeEnabled) firstImport(importAction,strings)
        if (preferences.discovery.homeEnabled) {
            online.rows.filter { it.genre != null }.forEach { row -> item(key="discovery-${row.key}") {
                HomeSection(strings.status(row.title),strings[UiText.UI_VIEW_ALL],{application.discovery.browse(row.genre!!);application.navigate(Destination.SEARCH)}) {
                    HomeCarousel {
                        items(row.entries,key={it.publication.id.resultKey()},contentType={"publication"}) { entry -> DiscoveryTile(entry,application,Modifier.width(144.dp)) {onlineDetail=entry} }
                    }
                }
            } }
            if (online.loading) item(key="discovery-loading") { LinearProgressIndicator(Modifier.fillMaxWidth().testTag("home-discovery-loading")) }
            if (online.failed) item(key="discovery-error") { FeedbackCard(strings[UiText.UI_ONLINE_DISCOVERY_UNAVAILABLE],strings[UiText.UI_LOCAL_READING_IS_READY_RETRY_CATALOGS_WHEN_CONNECTED],
                action=strings[UiText.UI_RETRY_DISCOVERY],onAction={application.homeDiscovery.refresh(preferences.discovery,true)}) }
            item(key="discovery-notice") { Text(strings[UiText.UI_CATALOG_PRESENCE_IS_NOT_PERMISSION_TO_DOWNLOAD_OR_PROOF_OF_RIGHTS_IN_YOUR_COUNTR],style=MaterialTheme.typography.caption) }
        } else if (preferences.loaded && settings != null) item(key="discovery-opt-in") {
            Column(verticalArrangement=Arrangement.spacedBy(4.dp)) {
                Text(strings[UiText.UI_EXPLORE_BEYOND_YOUR_LIBRARY],style=MaterialTheme.typography.h6)
                Text(strings[UiText.UI_ONLINE_CATALOGS_ARE_OPTIONAL_YOUR_LOCAL_HOME_WORKS_OFFLINE],style=MaterialTheme.typography.body2)
                TextButton({settings.changeDiscovery(preferences.discovery.copy(homeEnabled=true))},Modifier.heightIn(min=48.dp)) {Text(strings[UiText.UI_EXPLORE_ONLINE_CATALOGS])}
            }
        }
        if (nothingYet && preferences.discovery.homeEnabled) firstImport(importAction,strings)
        if ((library.loading || history.loading) && added.isEmpty() && continued.isEmpty()) item(key="loading") { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        // History without a saved locator is not fabricated as a Continue tile.
        if (history.entries.isNotEmpty() && continued.isEmpty()) item(key="history-link") {
            TextButton({application.navigate(Destination.HISTORY)},Modifier.heightIn(min=48.dp)) { Text(strings[UiText.VIEW_HISTORY]) }
        }
    } }
    onlineDetail?.let { DiscoveryDetails(it,application) { onlineDetail=null } }
    detail?.let { publication ->
        val record=detailsProgress(application,publication.id,publicationProgress(progress,publication.id))
        PublicationDetails(publication.displayPublication(),application.sourceName(publication.id.sourceId),
            formats=record?.let {listOf(it.id.format)}?:format?.let {listOf(it)}?:emptyList(),progress=record,close={detail=null},
            collections=application.collections,downloads=application.downloads,organizationCovers=application.covers,descriptions=application.descriptions,catalog=application.catalogSource(publication.id),
            cover={DetailsCover(publication.displayPublication(),application.covers)}) {
            PublicationReadAction(record) {detail=null;application.openSaved(publication)}
        }
    }
}

private val HOME_MARGIN = 16.dp

/** Leaves the page margin on both sides, so that a stage or a row of covers reaches the window edge. */
private fun Modifier.pageBleed() = layout { measurable,constraints ->
    val margin=HOME_MARGIN.roundToPx()
    val row=measurable.measure(constraints.offset(horizontal=2*margin))
    layout((row.width-2*margin).coerceAtLeast(0),row.height) { row.place(-margin,0) }
}

@Composable
private fun HomeSection(title: String, action: String, open: () -> Unit, onStage: Boolean = false, content: @Composable () -> Unit) {
    // The stage is lit by any colour, so its text action is white rather than magenta.
    val colors=if(onStage) ButtonDefaults.textButtonColors(contentColor=Color.White) else ButtonDefaults.textButtonColors()
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        // Side by side, large text would break single words to make room for the action.
        if (LocalDensity.current.fontScale > 1.3f) {
            Text(title,style=MaterialTheme.typography.h6,modifier=Modifier.semantics {heading()})
            TextButton(open,Modifier.heightIn(min=48.dp),colors=colors,contentPadding=PaddingValues(0.dp)) {Text(action)}
        } else Row(Modifier.fillMaxWidth(),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
            Text(title,style=MaterialTheme.typography.h6,modifier=Modifier.weight(1f).semantics {heading()})
            TextButton(open,Modifier.heightIn(min=48.dp),colors=colors) {Text(action)}
        }
        content()
    }
}

/** Aligned with the page margin at rest; covers scroll to the window edge, not to an inner cut. */
@Composable
private fun HomeCarousel(content: LazyListScope.() -> Unit) {
    LazyRow(Modifier.pageBleed(),contentPadding=PaddingValues(horizontal=HOME_MARGIN),horizontalArrangement=Arrangement.spacedBy(14.dp),content=content)
}

private fun LazyListScope.firstImport(importAction: (() -> Unit)?, strings: LocalizedStrings) = item(key="empty") {
    BoxWithConstraints(Modifier.pageBleed()) {
        val beside=maxWidth>=600.dp
        val stage=remember { CoverStageState(120.dp).apply { light=printedLight(FIRST_COVERS.first()) } }
        Box(Modifier.fillMaxWidth().stageLight(stage)) { StageTheme(stage) {
            val text: @Composable () -> Unit = { Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Text(strings[UiText.UI_YOUR_NEXT_READ_STARTS_HERE],style=MaterialTheme.typography.h4)
                Text(strings[UiText.UI_IMPORT_A_LOCAL_EPUB_COMIC_PDF_OR_TEXT_FILE_YOUR_BOOKS_AND_READING_POSITIONS_STAY],style=MaterialTheme.typography.body1)
                if (importAction!=null) Button(importAction,Modifier.heightIn(min=48.dp)) { ImportIcon(MaterialTheme.colors.onPrimary);Spacer(Modifier.width(10.dp));Text(strings[UiText.IMPORT_FILE]) }
            } }
            if (beside) Row(Modifier.padding(horizontal=HOME_MARGIN,vertical=32.dp),horizontalArrangement=Arrangement.spacedBy(32.dp),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
                Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) { FIRST_COVERS.forEachIndexed { index,seed -> BlankCover(seed,index!=1,Modifier.width(120.dp)) } }
                Box(Modifier.widthIn(max=460.dp)) { text() }
            } else Column(Modifier.padding(horizontal=HOME_MARGIN,vertical=24.dp),verticalArrangement=Arrangement.spacedBy(20.dp)) {
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)) { FIRST_COVERS.forEachIndexed { index,seed -> BlankCover(seed,index!=1,Modifier.weight(1f)) } }
                text()
            }
        } }
    }
}

/** Seeds of three printed covers with different inks: the shelf before its first publication. */
private val FIRST_COVERS = listOf(3,6,1)
@Composable
private fun BlankCover(seed: Int, comic: Boolean, modifier: Modifier) {
    Spacer(modifier.aspectRatio(2f/3f).clip(CoverShape).printedCover(seed,comic).clearAndSetSemantics {})
}

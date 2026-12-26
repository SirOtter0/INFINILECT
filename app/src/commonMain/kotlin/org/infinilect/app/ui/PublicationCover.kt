// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
package org.infinilect.app.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import org.infinilect.app.covers.*
import org.infinilect.core.*

internal const val COVER_TITLE_MIN_SCRIM = .72f
/** Minimum title width grows with accessible text; no forced three-column layout. */
internal fun libraryColumns(widthDp: Float, fontScale: Float = 1f): Int {
    val minimum = (if (widthDp >= 600f) 144f else 104f) * fontScale.coerceIn(1f, 1.8f)
    return maxOf(if(widthDp>=320f) 2 else 1, ((widthDp - 24f + 8f) / (minimum + 8f)).toInt())
}
internal fun coverSeed(id: PublicationId): Int = id.resultCoverKey().hashCode() and Int.MAX_VALUE
internal fun coverPaletteIndex(id: PublicationId): Int = coverSeed(id) % 4
internal fun coverInitial(title: String): String {
    val text = title.trimStart()
    val length = if (text.length >= 2 && text[0].code in 0xd800..0xdbff && text[1].code in 0xdc00..0xdfff) 2 else 1
    return text.take(length).uppercase()
}
private fun PublicationId.resultCoverKey() = "${sourceId.value}\u0000$localId"

@Composable
internal fun coverState(id: PublicationId, covers: PublicationCovers?, viewport: CoverViewport? = null): CoverState {
    val state by key(id, covers) { produceState(covers?.peek(id) ?: CoverState(), id, covers, viewport) {
        if (covers == null) return@produceState
        suspend fun present() {
            val lease = covers.acquire(id)
            try { lease.state.collect { value = it } }
            finally { withContext(NonCancellable) { covers.release(lease) } }
        }
        if (viewport == null) present() else {
            // One subscription, at most one child, no transformLatest channel or false-state job.
            // Join releases before reacquiring; the cache itself joins non-cooperative decodes.
            var presentation: Job? = null
            try { viewport.visible.collect { visible ->
                presentation?.cancelAndJoin()
                presentation = if (visible) launch { present() } else null
            } } finally { presentation?.cancel() }
        }
    } }
    return state
}

/** Portrait artwork surface shared by every shelf. Fit, never stretch or crop. Without
 * artwork it prints a two-ink cover; [title] sets the lettering size when the cover must name
 * itself. The lettering is artwork: fixed size, silent for accessibility, and always
 * accompanied by the real, scalable title of its tile. */
@Composable
private fun CoverArtwork(publication: Publication, state: CoverState, modifier: Modifier = Modifier, title: Dp? = null) {
    if (state.image != null) Box(modifier.clearAndSetSemantics {}.background(ReadingPalette.strip)) {
        Image(state.image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit, filterQuality = FilterQuality.Medium)
    } else Box(modifier.clearAndSetSemantics {}.printedCover(coverSeed(publication.id), publication.printsHalftone)) {
        if (title != null) Column(Modifier.fillMaxWidth().fillMaxHeight(.52f).padding(start = 10.dp, top = 9.dp, end = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            val size = with(LocalDensity.current) { title.toSp() }
            // Comics are lettered like their mastheads, books like their title pages.
            val lettering = if (publication.printsHalftone) MaterialTheme.typography.h6.copy(fontSize = size * 1.15f, lineHeight = size * 1.15f)
                else MaterialTheme.typography.h6.copy(fontFamily = coverTypeface(), fontWeight = FontWeight.SemiBold, fontSize = size, lineHeight = size * 1.1f)
            Text(publication.title, Modifier.weight(1f, fill = false), color = Color.White, overflow = TextOverflow.Ellipsis, style = lettering)
            if (publication.authors.isNotEmpty()) Text(publication.authors.joinToString("; "), color = Color.White.copy(alpha = .9f),
                style = MaterialTheme.typography.caption.copy(fontSize = size * .64f, lineHeight = size * .82f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Progress along the lower edge of a cover. The dark strip keeps it legible over any artwork. */
@Composable
private fun CoverPlace(progress: ReadingProgress, modifier: Modifier) {
    ReadingPlace(progress.progression.toFloat(), modifier.fillMaxWidth().background(ReadingPalette.strip).padding(top = 1.dp).height(5.dp),
        read = ReadingPalette.place, rest = Color.White.copy(alpha = .28f))
}

@Composable
internal fun LibraryCover(publication: Publication, covers: PublicationCovers?, progress: ReadingProgress?,
    selected: Boolean, selecting: Boolean, enabled: Boolean,
    open: () -> Unit, details: (PublicationFormat?) -> Unit, select: () -> Unit, toggle: () -> Unit, remove: () -> Unit, favorite: Boolean = false, completed: Boolean = false, artworkHeight: State<Dp>? = null,offline: Boolean = false) {
    val strings = LocalAppStrings.current
    val viewport = remember(publication.id, covers) { covers?.let { CoverViewport() } }
    val cover = coverState(publication.id, covers, viewport)
    val showDetails = { details(cover.format) }
    var menu by remember(publication.id) { mutableStateOf(false) }
    val interaction = Modifier.combinedClickable(
        onClick = { if (selecting) toggle() else showDetails() },
        onLongClick = select, onClickLabel = if (selecting) strings[UiText.UI_TOGGLE_SELECTION] else strings[UiText.UI_PUBLICATION_DETAILS],
        onLongClickLabel = strings[UiText.UI_SELECT_PUBLICATION])
        .pointerInput(publication.id) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                        menu = true
                        event.changes.forEach { it.consume() }
                    }
                }
            }
        }
        .onPreviewKeyEvent {
            if (it.type == KeyEventType.KeyDown && (it.key == Key.Menu || it.key == Key.F10 && it.isShiftPressed)) { menu = true; true } else false
        }.semantics {
            this.selected = selected
            contentDescription = strings.format(UiText.UI_COVER_FOR_1_S, publication.title)
            stateDescription = listOfNotNull(if (selected) strings[UiText.UI_SELECTED] else if (selecting) strings[UiText.UI_NOT_SELECTED] else null,
                if(offline) strings[UiText.DL_AVAILABLE] else null, if (favorite) strings[UiText.LIB_FAVORITE] else null, if(completed) strings[UiText.LIB_COMPLETED] else null,
                progress?.let { strings.format(UiText.UI_1_S_READ, (it.progression * 100).toInt()) }).joinToString(" · ")
            customActions = listOf(CustomAccessibilityAction(if (selected) strings[UiText.UI_DESELECT_PUBLICATION] else strings[UiText.UI_SELECT_PUBLICATION]) { toggle(); true },
                CustomAccessibilityAction(strings[UiText.UI_PUBLICATION_DETAILS]) { showDetails(); true },
                CustomAccessibilityAction(strings[UiText.CONTINUE_READING]) { open(); true })
        }
    Column(Modifier.fillMaxWidth().then(viewport?.modifier ?: Modifier).then(interaction), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth().then(artworkHeight?.let {Modifier.height(it)} ?: Modifier.aspectRatio(2f/3f)).clip(CoverShape)) {
            CoverArtwork(publication, cover, Modifier.fillMaxSize(), title = 15.dp)
            progress?.let { CoverPlace(it, Modifier.align(Alignment.BottomCenter)) }
            // Stored state sits below, away from the title; the passing selection sits above it.
            // The same dark ground in both themes keeps white marks legible over any artwork.
            if (favorite || completed) CoverMarks(Modifier.align(Alignment.BottomEnd), progress != null) {
                if (favorite) LibraryIcon(LibraryGlyph.HEART,true,Modifier.size(14.dp),colorOverride=Color.White)
                if (completed) LibraryIcon(LibraryGlyph.CHECK,true,Modifier.size(14.dp),colorOverride=Color.White)
            }
            if(offline && !selecting) CoverMarks(Modifier.align(Alignment.BottomStart), progress != null) {
                LibraryIcon(LibraryGlyph.DOWNLOAD,true,Modifier.size(14.dp),colorOverride=Color.White)
            }
            if (selected) {
                Box(Modifier.fillMaxSize().border(3.dp, MaterialTheme.colors.primary, CoverShape).border(5.dp, MaterialTheme.colors.surface, CoverShape))
                Box(Modifier.align(Alignment.TopEnd).padding(7.dp).background(MaterialTheme.colors.primary,MaterialTheme.shapes.small).padding(4.dp)) {
                    LibraryIcon(LibraryGlyph.CHECK,modifier=Modifier.size(18.dp),colorOverride=MaterialTheme.colors.onPrimary)
                }
            }
            Box(Modifier.align(Alignment.TopEnd)) { CoverContextMenu(menu, { menu = false }, enabled, select, open, showDetails, remove) }
        }
        CoverCaption(publication.title)
    }
}

private fun Modifier.height(height: State<Dp>) = layout { measurable, constraints ->
    val pixels = constraints.constrainHeight(height.value.roundToPx())
    val content = measurable.measure(constraints.copy(minHeight = pixels, maxHeight = pixels))
    layout(content.width, content.height) { content.place(0, 0) }
}

@Composable
private fun CoverMarks(modifier: Modifier, aboveProgress: Boolean, content: @Composable RowScope.() -> Unit) {
    Row(modifier.padding(bottom = if (aboveProgress) 6.dp else 0.dp).background(Color.Black.copy(alpha = COVER_TITLE_MIN_SCRIM)).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp), content = content)
}

internal fun historyPosition(progress: ReadingProgress?, strings: LocalizedStrings = LocalizedStrings()): String? = progress?.let {
    val read = strings.format(UiText.UI_1_S_READ, (it.progression * 100).toInt())
    when (val locator = it.locator) {
        is ReadingLocator.Page -> strings.format(UiText.UI_PAGE_1_S_2_S, locator.pageIndex + 1, read)
        else -> read // The stored EPUB locator supplies no display chapter/page number.
    }
}

@Composable
internal fun HistoryPublication(publication: Publication, covers: PublicationCovers?, progress: ReadingProgress?,
    enabled: Boolean, open: () -> Unit, details: (PublicationFormat?) -> Unit, remove: () -> Unit) {
    val strings = LocalAppStrings.current
    val viewport = remember(publication.id, covers) { covers?.let { CoverViewport() } }
    val cover = coverState(publication.id, covers, viewport)
    Row(Modifier.fillMaxWidth().heightIn(min = 104.dp).clickable(onClickLabel = strings[UiText.CONTINUE_READING], onClick = open)
        .semantics { contentDescription = strings.format(UiText.UI_RESUME_1_S, publication.title) }
        .padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(Modifier.width(64.dp).height(96.dp).then(viewport?.modifier ?: Modifier).clip(CoverShape)
            .clickable(onClickLabel = strings[UiText.UI_PUBLICATION_DETAILS], onClick = { details(cover.format) })
            .semantics { contentDescription = strings.format(UiText.UI_DETAILS_FOR_1_S, publication.title) }) {
            CoverArtwork(publication, cover, Modifier.fillMaxSize())
            // The row states the position in words; the edge of the cover only shows it.
            progress?.let { CoverPlace(it, Modifier.align(Alignment.BottomCenter).clearAndSetSemantics {}) }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(publication.title, style = MaterialTheme.typography.h6.copy(fontSize = 21.sp, lineHeight = 23.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (publication.authors.isNotEmpty()) Text(publication.authors.joinToString("; "), style = MaterialTheme.typography.body2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            historyPosition(progress, strings)?.let { Text(it, style = MaterialTheme.typography.caption, color = MaterialTheme.colors.onSurface.copy(alpha = .75f)) }
        }
        IconButton(remove, Modifier.size(48.dp).semantics { contentDescription = strings.format(UiText.UI_REMOVE_1_S_FROM_HISTORY, publication.title) }, enabled = enabled) {
            val color = MaterialTheme.colors.onSurface.copy(alpha = .75f)
            Canvas(Modifier.size(22.dp).clearAndSetSemantics {}) {
                val stroke = 1.5.dp.toPx()
                drawLine(color, androidx.compose.ui.geometry.Offset(size.width*.15f,size.height*.25f), androidx.compose.ui.geometry.Offset(size.width*.85f,size.height*.25f), stroke)
                drawRect(color, androidx.compose.ui.geometry.Offset(size.width*.27f,size.height*.3f), androidx.compose.ui.geometry.Size(size.width*.46f,size.height*.56f), style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
                drawLine(color, androidx.compose.ui.geometry.Offset(size.width*.35f,size.height*.12f), androidx.compose.ui.geometry.Offset(size.width*.65f,size.height*.12f), stroke)
            }
        }
    }
}

/** On a stage it takes the stage's width and lights it; elsewhere it stays a thumbnail. */
@Composable
internal fun DetailsCover(publication: Publication, covers: PublicationCovers?) {
    val cover = coverState(publication.id, covers)
    val width = LocalCoverStage.current?.coverWidth ?: 96.dp
    LightStage(publication, cover.image)
    CoverArtwork(publication, cover, Modifier.width(width).aspectRatio(2f/3f).clip(CoverShape), title = if (width >= 112.dp) width / 9 else null)
}

@Composable
private fun CoverContextMenu(expanded: Boolean, dismiss: () -> Unit, enabled: Boolean,
    select: () -> Unit, open: () -> Unit, details: () -> Unit, remove: () -> Unit) {
    val strings = LocalAppStrings.current
    val focus = remember { FocusRequester() }
    LaunchedEffect(expanded) { if (expanded) { withFrameNanos {}; focus.requestFocus() } }
    DropdownMenu(expanded, dismiss, modifier = Modifier.onPreviewKeyEvent {
        if (it.type == KeyEventType.KeyDown && it.key == Key.Escape) { dismiss(); true } else false
    }, properties = PopupProperties(focusable = true)) {
        DropdownMenuItem({ dismiss(); select() }, Modifier.focusRequester(focus), enabled = enabled) { Text(strings[UiText.UI_SELECT_PUBLICATION]) }
        DropdownMenuItem({ dismiss(); details() }) { Text(strings[UiText.UI_PUBLICATION_DETAILS]) }
        DropdownMenuItem({ dismiss(); open() }) { Text(strings[UiText.CONTINUE_READING]) }
        DropdownMenuItem({ dismiss(); remove() }, enabled = enabled) { Text(strings[UiText.UI_REMOVE_FROM_LIBRARY]) }
    }
}

/** One cover on a Home shelf, always 144 by 216 dp. With [caption] the title stands below it
 * and belongs to the same action. */
@Composable
internal fun HomeCover(publication: Publication, covers: PublicationCovers?, progress: ReadingProgress?,
    resume: Boolean, modifier: Modifier = Modifier, caption: Boolean = false, action: (PublicationFormat?) -> Unit) {
    val strings = LocalAppStrings.current
    val viewport = remember(publication.id, covers) { covers?.let { CoverViewport() } }
    val cover = coverState(publication.id, covers, viewport)
    Column(modifier.width(144.dp).then(viewport?.modifier ?: Modifier)
        .clickable(onClickLabel = if (resume) strings[UiText.CONTINUE_READING] else strings[UiText.UI_PUBLICATION_DETAILS], onClick = { action(cover.format) })
        .semantics {
            contentDescription = if (resume) strings.format(UiText.UI_CONTINUE_1_S, publication.title) else strings.format(UiText.UI_DETAILS_FOR_1_S, publication.title)
            progress?.let { stateDescription = strings.format(UiText.UI_1_S_READ, (it.progression*100).toInt()) }
        }) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f/3f).clip(CoverShape)) {
            CoverArtwork(publication, cover, Modifier.fillMaxSize(), title = 16.dp)
            progress?.let { CoverPlace(it, Modifier.align(Alignment.BottomCenter)) }
        }
        if (caption) CoverCaption(publication.title, Modifier.padding(top = 6.dp))
    }
}

/** Two lines are always reserved, so that a shelf keeps one baseline. */
@Composable
private fun CoverCaption(title: String, modifier: Modifier = Modifier) {
    Text(title, modifier, style = MaterialTheme.typography.caption.copy(fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium),
        minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

/** The publication in hand, standing on the stage it lights: artwork, title and saved place.
 * Same action, label and progress state as [HomeCover]; the visible position is not
 * announced twice. */
@Composable
internal fun HomeLead(publication: Publication, covers: PublicationCovers?, progress: ReadingProgress?,
    modifier: Modifier = Modifier, action: () -> Unit) {
    val strings = LocalAppStrings.current
    val viewport = remember(publication.id, covers) { covers?.let { CoverViewport() } }
    val cover = coverState(publication.id, covers, viewport)
    LightStage(publication, cover.image)
    // With large text the cover cedes width, so ordinary words still fit on one line.
    val large = LocalDensity.current.fontScale > 1.3f
    val width = if (large) 112.dp else LocalCoverStage.current?.coverWidth ?: 144.dp
    Row(modifier.height(IntrinsicSize.Min).then(viewport?.modifier ?: Modifier)
        .clickable(onClickLabel = strings[UiText.CONTINUE_READING], onClick = action).semantics {
            contentDescription = strings.format(UiText.UI_CONTINUE_1_S, publication.title)
            progress?.let { stateDescription = strings.format(UiText.UI_1_S_READ, (it.progression*100).toInt()) }
        }, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        CoverArtwork(publication, cover, Modifier.width(width).aspectRatio(2f/3f).clip(CoverShape), title = width / 9)
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(publication.title, style = if (large) MaterialTheme.typography.h6 else MaterialTheme.typography.h5, maxLines = 5, overflow = TextOverflow.Ellipsis)
            Column(Modifier.weight(1f).clearAndSetSemantics {}, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (publication.authors.isNotEmpty()) Text(publication.authors.joinToString("; "), style = MaterialTheme.typography.body2,
                    color = LocalContentColor.current.copy(alpha = .86f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.weight(1f))
                historyPosition(progress, strings)?.let { Text(it, style = MaterialTheme.typography.body2, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                progress?.let { ReadingPlace(it.progression.toFloat(), Modifier.fillMaxWidth().height(6.dp).clip(CoverShape), rest = Color.White.copy(alpha = .28f)) }
            }
        }
    }
}

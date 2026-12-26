// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.reader

import org.infinilect.app.ui.*

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import kotlin.math.ceil

/** Only visible bounded windows are composed. Filesystem IO stays behind document.window().
 * Persist the visible line's global code-point position, never LazyList/layout coordinates.
 */
@Composable
internal fun TextReader(
    document: TextDocument, reading: TextReadingProgress?, saveFailed: Boolean,
    onBack: () -> Unit, backLabel: String = "Back to results", publicationAction: (@Composable () -> Unit)? = null,
) {
    // Remembered viewport, jobs and layouts belong to this document, never to a reused Ready slot.
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        // Pixel offsets belong to one text geometry. Reflow restores the live code point.
        key(document, constraints.maxWidth, density.density, density.fontScale, MaterialTheme.typography.body1) {
            TextReaderContent(document, reading, saveFailed, onBack, backLabel, publicationAction)
        }
    }
}

@Composable
private fun TextReaderContent(
    document: TextDocument, reading: TextReadingProgress?, saveFailed: Boolean,
    onBack: () -> Unit, backLabel: String, publicationAction: (@Composable () -> Unit)?,
) {
    val strings = LocalAppStrings.current
    val scope = rememberCoroutineScope()
    val loader = remember { TextWindowLoader(document, scope) }
    DisposableEffect(loader) { onDispose { loader.close() } }
    val readFailed by loader.failed.collectAsState()
    val initialOffset = remember(document) { reading?.codePointOffset?.value ?: 0 }
    val initialWindow = remember(document) { document.windowFor(initialOffset) }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = initialWindow)
    val layouts = remember(document) { mutableStateMapOf<Int, Pair<TextWindow, TextLayoutResult>>() }
    var restored by remember(document) { mutableStateOf(false) }
    val offset by (reading?.codePointOffset ?: remember(document) { kotlinx.coroutines.flow.MutableStateFlow(0) }).collectAsState()
    LaunchedEffect(document) {
        val (window, layout) = snapshotFlow { layouts[initialWindow] }.first { it != null }!!
        val local = window.locations.utf16Offset((initialOffset - window.startCodePoint).toLong())
        val line = layout.getLineForOffset(local)
        // Integer offsets at a rounded shared boundary can select the previous line.
        // Restore just inside the semantic line (at most two pixels past its top).
        val lineTop = ceil(layout.getLineTop(line)).toInt().coerceAtLeast(0)
        list.scrollToItem(initialWindow, lineTop + if (line > 0) 1 else 0)
        restored = true
    }
    LaunchedEffect(loader, list) {
        snapshotFlow { list.firstVisibleItemIndex }.collect(loader::focus)
    }
    LaunchedEffect(document, restored) {
        if (!restored) return@LaunchedEffect
        var moved = false
        snapshotFlow {
            val index = list.firstVisibleItemIndex
            ViewportReading(list.isScrollInProgress, list.firstVisibleItemScrollOffset,
                layouts[index], !list.canScrollForward,
                list.layoutInfo.visibleItemsInfo.any { it.index == document.windowCount - 1 } &&
                    layouts[document.windowCount - 1] != null)
        }.collect { (scrolling, y, visible, atBottom, finalReady) ->
            if (scrolling) moved = true
            if (!moved || visible == null) return@collect
            val (window, layout) = visible
            visibleWindowCodePoint(document, window,
                layout.getLineStart(layout.getLineForVerticalPosition(y.toFloat())), atBottom, finalReady)
                ?.let { reading?.report(it) }
        }
    }
    Column(Modifier.fillMaxSize()) {
        ReaderTopBar(onBack, backLabel, document.title, publicationAction)
        if (readFailed) Text(strings.status(TextFailure.STORAGE.userMessage), Modifier.padding(16.dp))
        // A reading measure of about seventy characters, whatever the window width.
        DesktopScrollbar(list, Modifier.weight(1f).align(Alignment.CenterHorizontally), maxWidth = 680.dp, centered = true) { bounds -> BoxWithConstraints(bounds.fillMaxSize().padding(horizontal = 20.dp)) {
            val density = LocalDensity.current
            val style = MaterialTheme.typography.body1.copy(fontFamily = FontFamily.Serif, fontSize = 18.sp, lineHeight = 28.sp)
            // Height is only comparable for the same layout constraints/font/density.
            val geometry = remember(document, constraints.maxWidth, density.density, density.fontScale, style) {
                TextViewportGeometry(document.windowCount)
            }
            LazyColumn(state = list, modifier = Modifier.fillMaxSize(), userScrollEnabled = restored) {
                items(document.windowCount, key = { document.windowStart(it) }) { index ->
                    val state = remember(loader, index) { kotlinx.coroutines.flow.MutableStateFlow(loader.available(index)) }
                    val window by state.collectAsState()
                    DisposableEffect(loader, index) {
                        loader.attach(index, state)
                        onDispose { loader.detach(index); layouts.remove(index) }
                    }
                    val current = window
                    if (current == null) {
                        val height = with(density) { geometry.pendingHeight(index, constraints.maxHeight).toDp() }
                        Box(Modifier.fillMaxWidth().height(height)) {
                            if (!readFailed) Text(strings[UiText.UI_LOADING_TEXT], style = style)
                        }
                    } else Text(current.text, modifier = Modifier.fillMaxWidth(), style = style,
                        onTextLayout = {
                            geometry.measured(index, it.size.height.coerceAtLeast(1))
                            layouts[index] = current to it
                        })
                }
            }
        } }
        if (reading != null || saveFailed) ReaderBottomBar(if (reading != null) document.progression(offset).toFloat() else null) {
            if (reading != null) Text(strings.format(UiText.UI_1_S_APPROXIMATE_POSITION, (document.progression(offset) * 100).toInt()), style = MaterialTheme.typography.caption)
            if (saveFailed) Text(strings[UiText.POSITION_SAVE_ERROR], style = MaterialTheme.typography.caption)
        }
    }
}

private data class ViewportReading(
    val scrolling: Boolean, val y: Int, val visible: Pair<TextWindow, TextLayoutResult>?,
    val atBottom: Boolean, val finalReady: Boolean,
)

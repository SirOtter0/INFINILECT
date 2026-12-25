// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.ScrollbarAdapter
import androidx.compose.foundation.ScrollbarStyle
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.v2.maxScrollOffset
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.offset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

private val SCROLLBAR_REACH = 32.dp
private const val SCROLLBAR_LINGER_MILLIS = 1_200L
private const val SCROLLBAR_LOAD_MILLIS = 2_000L

/** A neutral grey stands out from light and dark themes, and from the artwork of a comic. */
private val scrollbarStyle = ScrollbarStyle(minimalHeight = 48.dp, thickness = 12.dp, shape = RoundedCornerShape(6.dp),
    hoverDurationMillis = 150, unhoverColor = Color(0xD97A7A7A), hoverColor = Color(0xFF7A7A7A))

@Composable
internal actual fun DesktopScrollbar(state: ScrollableState, modifier: Modifier, maxWidth: Dp, centered: Boolean,
    gutter: Dp, window: ScrollWindow?, content: @Composable (Modifier) -> Unit) {
    val near = remember { mutableStateOf(false) }
    val wide = maxWidth.isSpecified || gutter > 0.dp
    Box(modifier.reachInto(gutter).then(if (wide) Modifier.fillMaxWidth() else Modifier).pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val pointer = event.changes.first()
                near.value = pointer.type == PointerType.Mouse && event.type != PointerEventType.Exit &&
                    pointer.position.x >= size.width - SCROLLBAR_REACH.toPx()
            }
        }
    }, contentAlignment = if (centered) Alignment.TopCenter else Alignment.TopStart, propagateMinConstraints = !maxWidth.isSpecified) {
        content(if (maxWidth.isSpecified) Modifier.widthIn(max = maxWidth) else if (gutter > 0.dp) Modifier.padding(end = gutter) else Modifier)
        Box(Modifier.matchParentSize(), contentAlignment = Alignment.CenterEnd) { Scrollbar(state, near, window) }
    }
}

@Composable
private fun Scrollbar(state: ScrollableState, near: State<Boolean>, window: ScrollWindow?) {
    val scope = rememberCoroutineScope()
    val latestWindow = rememberUpdatedState(window)
    val adapter = remember(state) { ReadingScrollbarAdapter(state, scope) { latestWindow.value } }
    val interactions = remember { MutableInteractionSource() }
    val dragged by interactions.collectIsDraggedAsState()
    var moving by remember(state) { mutableStateOf(false) }
    LaunchedEffect(state) {
        snapshotFlow { state.scrollPosition() }.drop(1).collectLatest { moving = true; delay(SCROLLBAR_LINGER_MILLIS); moving = false }
    }
    LaunchedEffect(adapter, window, adapter.pending) { adapter.reachPending() }
    val scrolls by remember(state) { derivedStateOf { state.canScrollForward || state.canScrollBackward } }
    val reached = near.value || dragged
    AnimatedVisibility((reached || moving) && scrolls, enter = fadeIn(), exit = fadeOut()) {
        // Only the mouse takes the bar. Touches at the edge still belong to the page below.
        if (!reached) Box(Modifier.fillMaxHeight().width(scrollbarStyle.thickness).thumb(adapter))
        // The wheel keeps working over the bar, and pressing it is never a click on the page.
        else Box(Modifier.fillMaxHeight().clearAndSetSemantics {}.consumePresses().scrollable(state, Orientation.Vertical, reverseDirection = true)) {
            VerticalScrollbar(adapter, Modifier.fillMaxHeight(), style = scrollbarStyle, interactionSource = interactions)
        }
    }
}

/** What VerticalScrollbar shows, without its pointer input. */
private fun Modifier.thumb(adapter: ReadingScrollbarAdapter) = drawBehind {
    val height = (size.height * adapter.viewportSize / adapter.contentSize).toFloat().coerceAtLeast(scrollbarStyle.minimalHeight.toPx())
    if (height >= size.height) return@drawBehind
    val top = ((size.height - height) * adapter.scrollOffset / adapter.maxScrollOffset).toFloat()
    translate(top = top) { drawOutline(scrollbarStyle.shape.createOutline(Size(size.width, height), layoutDirection, this), scrollbarStyle.unhoverColor) }
}

/** Takes [gutter] from the padding at the right, without moving anything else. */
private fun Modifier.reachInto(gutter: Dp) = if (gutter == 0.dp) this else layout { measurable, constraints ->
    val extra = gutter.roundToPx()
    val area = measurable.measure(constraints.offset(horizontal = extra))
    layout(area.width - extra, area.height) { area.place(0, 0) }
}

private fun Modifier.consumePresses() = pointerInput(Unit) {
    awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { if (it.pressed || it.previousPressed) it.consume() } }
}

private fun ScrollableState.scrollPosition(): Pair<Int, Int> = when (this) {
    is ScrollState -> 0 to value
    is LazyListState -> firstVisibleItemIndex to firstVisibleItemScrollOffset
    is LazyGridState -> firstVisibleItemIndex to firstVisibleItemScrollOffset
    else -> error("Unsupported scrollable state")
}

/** The scrollbar of a list, extended to what these screens and readers need:
 * - The last position of the bar is the real end, although the size of a lazy list is an estimate.
 * - Readers save the position only while the list says that it is being scrolled. A drag moves it
 *   at once, so each step stays a scroll in progress until the next frames have seen it.
 * - With a [window], the bar covers the whole list. Beyond the loaded part it waits in [pending]
 *   while the reader loads what follows. */
private class ReadingScrollbarAdapter(private val state: ScrollableState, private val scope: CoroutineScope,
    private val window: () -> ScrollWindow?) : androidx.compose.foundation.v2.ScrollbarAdapter {
    private val loaded = when (state) {
        is ScrollState -> ScrollbarAdapter(state)
        is LazyListState -> ScrollbarAdapter(state)
        is LazyGridState -> ScrollbarAdapter(state)
        else -> error("Unsupported scrollable state")
    }
    /** The wanted position, as a fraction of the whole list, while its items are not loaded. */
    var pending by mutableStateOf<Double?>(null); private set
    private var hold: Job? = null

    private val loadedItems get() = (state as? LazyListState)?.layoutInfo?.totalItemsCount ?: 0
    private val itemSize get() = if (loadedItems == 0) 0.0 else loaded.contentSize / loadedItems
    private val before get() = window()?.let { it.start * itemSize } ?: 0.0
    private val after get() = window()?.let { (it.total - it.start - loadedItems).coerceAtLeast(0) * itemSize } ?: 0.0

    override val viewportSize get() = loaded.viewportSize
    override val contentSize get() = before + loaded.contentSize + after
    override val scrollOffset: Double get() = pending?.let { it * maxScrollOffset } ?: when {
        before == 0.0 && !state.canScrollBackward -> 0.0
        after == 0.0 && !state.canScrollForward -> maxScrollOffset
        else -> (before + loaded.scrollOffset).coerceIn(0.0, maxScrollOffset)
    }
    override suspend fun scrollTo(scrollOffset: Double) {
        if (maxScrollOffset > 0) moveTo((scrollOffset / maxScrollOffset).coerceIn(0.0, 1.0))
    }
    /** Continues after the reader has loaded more. A reader that cannot load gives up here. */
    suspend fun reachPending() {
        if (pending == null) return
        withFrameNanos {}
        pending?.let { moveTo(it) }
        delay(SCROLLBAR_LOAD_MILLIS)
        pending = null
    }
    private suspend fun moveTo(fraction: Double) {
        val offset = fraction * maxScrollOffset - before
        pending = fraction.takeIf { offset < 0 && before > 0 || offset > loaded.maxScrollOffset && after > 0 }
        if (offset >= loaded.maxScrollOffset - 1) scrollToEnd() else loaded.scrollTo(offset.coerceAtLeast(0.0))
        hold?.cancel()
        hold = scope.launch { state.scroll { repeat(2) { withFrameNanos {} } } }
    }
    private suspend fun scrollToEnd() {
        when (state) {
            is LazyListState -> state.scrollToItem((state.layoutInfo.totalItemsCount - 1).coerceAtLeast(0))
            is LazyGridState -> state.scrollToItem((state.layoutInfo.totalItemsCount - 1).coerceAtLeast(0))
        }
        // The last item can be taller than the window.
        state.scrollBy(1_000_000f)
    }
}

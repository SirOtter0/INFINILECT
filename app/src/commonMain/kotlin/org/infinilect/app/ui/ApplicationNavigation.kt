// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import org.infinilect.app.Destination

internal fun Destination.label(): String = when (this) {
    Destination.HOME -> "Home"; Destination.LIBRARY -> "Library"; Destination.HISTORY -> "History"; Destination.SEARCH -> "Search"; Destination.SETTINGS -> "Settings"
}
internal val applicationDestinations = listOf(Destination.HOME, Destination.LIBRARY, Destination.HISTORY, Destination.SEARCH, Destination.SETTINGS)
internal fun applicationNavigationWide(width: Float) = width >= 840f

private fun Destination.labelKey() = when (this) {
    Destination.HOME -> UiText.HOME; Destination.LIBRARY -> UiText.LIBRARY; Destination.HISTORY -> UiText.HISTORY
    Destination.SEARCH -> UiText.SEARCH; Destination.SETTINGS -> UiText.SETTINGS
}

/** Share spare width with long translated labels before resorting to ellipsis.
 * Measure only on locale/geometry/style changes, never on scroll or cover updates. */
@Composable
private fun compactNavigationWeights(width: androidx.compose.ui.unit.Dp): List<Float> {
    val strings = LocalAppStrings.current
    val density = LocalDensity.current
    val style = MaterialTheme.typography.caption.copy(fontSize = 12.sp, lineHeight = 16.sp)
    val measurer = rememberTextMeasurer(cacheSize = 5)
    return remember(width, strings, density, style, measurer) {
        val available = with(density) { width.toPx() }
        val minimum = with(density) { 48.dp.roundToPx().toFloat() }
        val padding = with(density) { 8.dp.toPx() } + 2f // Pixel rounding must not truncate a fitting word.
        val desired = applicationDestinations.map { target ->
            (measurer.measure(strings[target.labelKey()], style, softWrap = false, maxLines = 1).size.width + padding).coerceAtLeast(minimum)
        }
        val sum = desired.sum()
        val widths = when {
            available <= minimum * desired.size -> List(desired.size) { available / desired.size }
            sum <= available -> desired.map { it + (available - sum) / desired.size }
            else -> desired.map { minimum + (it - minimum) * (available - minimum * desired.size) / (sum - minimum * desired.size) }
        }
        // Allocate whole pixels before Row distributes rounding error to the first tab.
        val pixels = widths.map { it.toInt() }.toMutableList()
        val remaining = (available.toInt() - pixels.sum()).coerceIn(0, pixels.size)
        widths.indices.sortedByDescending { widths[it] - pixels[it] }.take(remaining).forEach { pixels[it]++ }
        pixels.map { it.coerceAtLeast(1).toFloat() }
    }
}

/** One hierarchy: a labeled bottom bar in compact windows, a slim labeled rail in wide windows.
 * Alt+1..5 select the same destinations; tab/enter use standard selectable semantics. */
@Composable
internal fun ApplicationShell(destination: Destination, busy: Boolean, navigate: (Destination) -> Unit,
    importAction: (@Composable (labelled: Boolean) -> Unit)? = null, onEscape: () -> Boolean = { false }, content: @Composable () -> Unit) {
    val rootFocus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    // A focused control can leave the screen, such as a dismissed card. Without a focus
    // owner the shortcuts below would stay silent until the next click.
    LaunchedEffect(focused, windowFocused) { if (!focused && windowFocused) rootFocus.requestFocus() }
    // A desktop key press sends its character in a second event, right behind KeyDown.
    // Whoever handled the first one must take the second, or a text field would write it.
    val shortcut = remember { booleanArrayOf(false) }
    BoxWithConstraints(Modifier.fillMaxSize().focusRequester(rootFocus).onFocusChanged { focused = it.hasFocus }.onPreviewKeyEvent {
        if (it.type == KeyEventType.Unknown) return@onPreviewKeyEvent shortcut[0]
        shortcut[0] = false
        if (it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        if (it.key == Key.Escape && onEscape()) return@onPreviewKeyEvent true
        val target = when (it.key) { Key.One -> Destination.HOME; Key.Two -> Destination.LIBRARY; Key.Three -> Destination.HISTORY; Key.Four -> Destination.SEARCH; Key.Five -> Destination.SETTINGS; else -> null }
        if (busy || target == null || !it.isAltShortcut) return@onPreviewKeyEvent false
        navigate(target)
        shortcut[0] = true
        true
    }.focusable()) {
        val wide = applicationNavigationWide(maxWidth.value)
        val compactWeights = if (!wide) compactNavigationWeights(maxWidth) else emptyList()
        Column(Modifier.fillMaxSize()) {
            Surface(color = MaterialTheme.colors.background) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("INFINILECT", style = MaterialTheme.typography.h6.copy(fontSize = 24.sp, lineHeight = 26.sp, letterSpacing = .3.sp), modifier = Modifier.weight(1f))
                    importAction?.invoke(wide)
                }
            }
            Row(Modifier.weight(1f).fillMaxWidth()) {
                if (wide) Surface(Modifier.width(96.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.7f)).fillMaxHeight(), color = MaterialTheme.colors.background) {
                    Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp).verticalScroll(rememberScrollState()).selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        applicationDestinations.forEach { NavigationItem(it, destination == it, !busy, { navigate(it) }, Modifier.fillMaxWidth()) }
                    }
                }
                // Shelves use the whole window; lists and forms keep a readable measure beside the rail.
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopStart) {
                    Box(Modifier.widthIn(max = destination.contentWidth()).fillMaxSize()) { content() }
                }
            }
            if (!wide) Surface(color = MaterialTheme.colors.surface, elevation = 0.dp) {
                Column {
                    Divider(color = MaterialTheme.colors.onSurface.copy(alpha = .10f))
                    Row(Modifier.fillMaxWidth().selectableGroup()) {
                        applicationDestinations.forEachIndexed { index, target ->
                            NavigationItem(target, destination == target, !busy, { navigate(target) }, Modifier.weight(compactWeights[index]))
                        }
                    }
                }
            }
        }
    }
}

private fun Destination.contentWidth() = when (this) {
    Destination.HOME, Destination.LIBRARY, Destination.SEARCH -> androidx.compose.ui.unit.Dp.Infinity
    Destination.HISTORY, Destination.SETTINGS -> AppSpace.contentWidth
}

@Composable
private fun NavigationItem(target: Destination, selected: Boolean, enabled: Boolean, click: () -> Unit, modifier: Modifier) {
    val strings = LocalAppStrings.current
    val label = strings[target.labelKey()]
    val color = if (selected) MaterialTheme.colors.primary else MaterialTheme.colors.onSurface.copy(alpha = if (enabled) .75f else .38f)
    Box(modifier.heightIn(min = 64.dp).clip(MaterialTheme.shapes.small).selectable(selected, enabled = enabled, role = Role.Tab, onClick = click)
        .semantics { contentDescription = strings.format(UiText.NAVIGATE_TO, label) }.padding(horizontal = 4.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Box(Modifier.widthIn(max = 60.dp).fillMaxWidth().height(30.dp).background(if (selected) MaterialTheme.colors.primary.copy(alpha = .16f) else Color.Transparent, CircleShape),
                contentAlignment = Alignment.Center) { DestinationIcon(target, color) }
            Text(label, color=color, style=MaterialTheme.typography.caption.copy(fontSize=12.sp, lineHeight=16.sp),
                textAlign=TextAlign.Center, maxLines=1, softWrap=false, overflow=TextOverflow.Ellipsis)
        }
    }
}

/** Wide windows name the action beside its icon; compact ones keep the icon and its label
 * for accessibility and, on Desktop, a tooltip. */
@Composable
internal fun ImportAction(labelled: Boolean, enabled: Boolean, click: () -> Unit) {
    val label = LocalAppStrings.current[UiText.IMPORT_FILE]
    if (labelled) TextButton(click, Modifier.heightIn(min = 48.dp).semantics { contentDescription = label }, enabled = enabled,
        contentPadding = PaddingValues(horizontal = 14.dp)) {
        ImportIcon(LocalContentColor.current.copy(alpha = LocalContentAlpha.current))
        Spacer(Modifier.width(10.dp))
        Text(label)
    } else ImportActionTooltip {
        IconButton(click, Modifier.size(48.dp).semantics { contentDescription = label }, enabled = enabled) { ImportIcon() }
    }
}

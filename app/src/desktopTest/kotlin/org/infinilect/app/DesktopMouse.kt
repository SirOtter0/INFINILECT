// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.*

// Every event carries the clock of the test. The default is the real clock, and on a slow
// machine the frames between a press and its release turned a click into a long press.
@OptIn(ExperimentalComposeUiApi::class)
private fun ImageComposeScene.mouse(type: PointerEventType, at: Offset, time: Long, pressed: Boolean = false, scroll: Offset = Offset.Zero) =
    sendPointerEvent(type, at, scroll, timeMillis = time, buttons = PointerButtons(isPrimaryPressed = pressed),
        button = if (type == PointerEventType.Press || type == PointerEventType.Release) PointerButton.Primary else null)

internal fun ImageComposeScene.moveMouse(to: Offset, time: Long) = mouse(PointerEventType.Move, to, time)
internal fun ImageComposeScene.turnWheel(at: Offset, notches: Float, time: Long) = mouse(PointerEventType.Scroll, at, time, scroll = Offset(0f, notches))

/** Takes whatever is at [from] with the mouse and leaves it at [to], moving like a hand would. */
internal fun ImageComposeScene.dragMouse(from: Offset, to: Offset, time: () -> Long, pump: () -> Unit) {
    moveMouse(from, time()); pump()
    mouse(PointerEventType.Press, from, time(), pressed = true); pump()
    if (to != from) for (step in 1..4) { mouse(PointerEventType.Move, lerp(from, to, step / 4f), time(), pressed = true); pump() }
    mouse(PointerEventType.Release, to, time()); pump()
}

internal val SemanticsNode.verticalScroll get() = config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)

/** The tallest area that still has something to scroll down to. */
internal fun List<SemanticsNode>.verticalScroller(): SemanticsNode =
    filter { node -> node.verticalScroll?.let { it.maxValue() > it.value() } == true }.maxBy { it.boundsInRoot.height }

// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.*

@OptIn(ExperimentalComposeUiApi::class)
private fun ImageComposeScene.mouse(type: PointerEventType, at: Offset, pressed: Boolean = false, scroll: Offset = Offset.Zero) =
    sendPointerEvent(type, at, scroll, buttons = PointerButtons(isPrimaryPressed = pressed),
        button = if (type == PointerEventType.Press || type == PointerEventType.Release) PointerButton.Primary else null)

internal fun ImageComposeScene.moveMouse(to: Offset) = mouse(PointerEventType.Move, to)
internal fun ImageComposeScene.turnWheel(at: Offset, notches: Float) = mouse(PointerEventType.Scroll, at, scroll = Offset(0f, notches))

/** Takes whatever is at [from] with the mouse and leaves it at [to], moving like a hand would. */
internal fun ImageComposeScene.dragMouse(from: Offset, to: Offset, pump: () -> Unit) {
    moveMouse(from); pump()
    mouse(PointerEventType.Press, from, pressed = true); pump()
    if (to != from) for (step in 1..4) { mouse(PointerEventType.Move, lerp(from, to, step / 4f), pressed = true); pump() }
    mouse(PointerEventType.Release, to); pump()
}

internal val SemanticsNode.verticalScroll get() = config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)

/** The tallest area that still has something to scroll down to. */
internal fun List<SemanticsNode>.verticalScroller(): SemanticsNode =
    filter { node -> node.verticalScroll?.let { it.maxValue() > it.value() } == true }.maxBy { it.boundsInRoot.height }

// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.input.key.*
import java.awt.event.InputEvent
import java.awt.event.KeyEvent as AwtKeyEvent
import javax.swing.JPanel

private val keyboard = JPanel()

/** What a desktop window sends for one key: KEY_PRESSED and, when it writes something, KEY_TYPED
 * right behind it. Compose reports AltGr as Alt; only the native event tells them apart. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
internal fun ImageComposeScene.pressKey(key: Key, writes: Char? = null, alt: Boolean = false, altGr: Boolean = false, ctrl: Boolean = false) {
    val modifiers = (if (alt) InputEvent.ALT_DOWN_MASK else 0) or (if (altGr) InputEvent.ALT_GRAPH_DOWN_MASK else 0) or
        (if (ctrl) InputEvent.CTRL_DOWN_MASK else 0)
    fun send(key: Key, type: KeyEventType, id: Int, code: Int, character: Char) = sendKeyEvent(KeyEvent(key, type, character.code,
        isCtrlPressed = ctrl, isAltPressed = alt || altGr, nativeEvent = AwtKeyEvent(keyboard, id, 0, modifiers, code, character)))
    send(key, KeyEventType.KeyDown, AwtKeyEvent.KEY_PRESSED, key.nativeKeyCode, writes ?: AwtKeyEvent.CHAR_UNDEFINED)
    if (writes != null) send(Key.Unknown, KeyEventType.Unknown, AwtKeyEvent.KEY_TYPED, AwtKeyEvent.VK_UNDEFINED, writes)
}

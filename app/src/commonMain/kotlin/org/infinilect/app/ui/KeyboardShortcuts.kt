// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.ui

import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed

/** AltGr writes characters. Desktop also reports it as [isAltPressed], so it needs its own check. */
internal expect val KeyEvent.isAltGraphPressed: Boolean

/** Alt held as a shortcut key: neither AltGr nor Ctrl+Alt, which Windows treats as AltGr. */
internal val KeyEvent.isAltShortcut: Boolean get() = isAltPressed && !isAltGraphPressed && !isCtrlPressed

// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.ui

import androidx.compose.ui.input.key.KeyEvent

/** Android keeps the Alt handling it already had. */
internal actual val KeyEvent.isAltGraphPressed: Boolean get() = false

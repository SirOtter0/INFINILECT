// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.ui

import androidx.compose.ui.awt.awtEventOrNull
import androidx.compose.ui.input.key.KeyEvent

internal actual val KeyEvent.isAltGraphPressed: Boolean get() = awtEventOrNull?.isAltGraphDown == true

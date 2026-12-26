// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.ui

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.isSpecified

@Composable
internal actual fun DesktopScrollbar(state: ScrollableState, modifier: Modifier, maxWidth: Dp, centered: Boolean,
    gutter: Dp, window: ScrollWindow?, content: @Composable (Modifier) -> Unit) =
    content(if (maxWidth.isSpecified) modifier.widthIn(max = maxWidth) else modifier)

// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 SirOtter0 and INFINILECT contributors.
package org.infinilect.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.infinilect.app.ReaderAppearance
import org.infinilect.app.generated.resources.*
import org.jetbrains.compose.resources.Font

internal object AppSpace {
    val small = 8.dp
    val medium = 16.dp
    val large = 24.dp
    /** Measure of lists and forms; shelves of covers take the whole window. */
    val contentWidth = 880.dp
}

/** The walls are neutral, so that covers supply the colour. Magenta marks what can be
 * pressed or is selected, and nothing else. */
internal fun applicationColors(dark: Boolean): Colors = if (dark) darkColors(
    primary = Color(0xFFFF7FAE), primaryVariant = Color(0xFFC2005A), secondary = Color(0xFFFF7FAE), secondaryVariant = Color(0xFFFF7FAE),
    background = Color(0xFF1B1C1F), surface = Color(0xFF28292D),
    onPrimary = Color(0xFF3D0019), onSecondary = Color(0xFF3D0019),
    onBackground = Color(0xFFF0F0F2), onSurface = Color(0xFFF0F0F2),
    error = Color(0xFFFFB4AB), onError = Color(0xFF5F1413),
) else lightColors(
    primary = Color(0xFFC2005A), primaryVariant = Color(0xFF8E0042), secondary = Color(0xFFC2005A), secondaryVariant = Color(0xFFC2005A),
    background = Color(0xFFFFFFFF), surface = Color(0xFFF2F2F4),
    onPrimary = Color.White, onSecondary = Color.White,
    onBackground = Color(0xFF1B1C1F), onSurface = Color(0xFF1B1C1F),
    error = Color(0xFFAB302B), onError = Color.White,
)

/** Slate is the stage before its cover is known. Yellow means only one thing, "you are
 * here", so it never colours an action, a selection or decoration. */
internal object ReadingPalette {
    val slate = Color(0xFF26272B)
    val strip = Color(0xFF17181A)
    val place = Color(0xFFFFC91F)
    val placeOnPaper = Color(0xFF9A6A00)
}

/** Sofia Sans Condensed sets titles: long names stay large in a narrow column. Controls,
 * metadata and body text keep the platform typeface, which is also the fallback for scripts
 * the title face does not cover. */
@Composable
private fun titleTypeface() = FontFamily(Font(Res.font.sofia_sans_condensed_extrabold, FontWeight.ExtraBold))

/** Lettering of printed book covers only; the interface never uses it. */
@Composable
internal fun coverTypeface() = FontFamily(Font(Res.font.ibarra_real_nova, FontWeight.SemiBold))

/** Colours, type and shapes shared by the application and the reader controls. */
@Composable
internal fun InterfaceTheme(dark: Boolean, content: @Composable () -> Unit) {
    val base = MaterialTheme.typography
    val title = base.h6.copy(fontFamily = titleTypeface(), fontWeight = FontWeight.ExtraBold, letterSpacing = 0.sp)
    MaterialTheme(colors = applicationColors(dark), typography = Typography(
        h4 = title.copy(fontSize = 34.sp, lineHeight = 36.sp),
        h5 = title.copy(fontSize = 29.sp, lineHeight = 31.sp),
        h6 = title.copy(fontSize = 23.sp, lineHeight = 25.sp),
        subtitle1 = base.subtitle1.copy(fontWeight = FontWeight.Medium, letterSpacing = 0.sp),
        subtitle2 = base.subtitle2.copy(letterSpacing = 0.sp),
        body1 = base.body1.copy(fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.sp),
        body2 = base.body2.copy(fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.sp),
        button = base.button.copy(fontSize = 14.sp, letterSpacing = 0.sp),
        caption = base.caption.copy(letterSpacing = 0.sp),
    ), shapes = Shapes(RoundedCornerShape(8.dp), RoundedCornerShape(12.dp), RoundedCornerShape(16.dp)), content = content)
}

/** Theme applies to application destinations, not content readers. */
@Composable
internal fun ApplicationTheme(mode: ApplicationThemeMode, appearance: (ReaderAppearance) -> Unit = {}, content: @Composable () -> Unit) {
    val dark = mode.isDark(isSystemInDarkTheme())
    val colors = applicationColors(dark)
    val latest by rememberUpdatedState(appearance)
    SideEffect { latest(ReaderAppearance(dark, colors.background)) }
    InterfaceTheme(dark) {
        Surface(Modifier.fillMaxSize(), color = colors.background, content = content)
    }
}

@Composable
internal fun ScreenHeading(title: String, description: String, trailing: (@Composable () -> Unit)? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(AppSpace.small)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.h4, modifier = Modifier.weight(1f).semantics { heading() })
            trailing?.invoke()
        }
        Text(description, style = MaterialTheme.typography.body2, color = MaterialTheme.colors.onBackground.copy(alpha = .75f))
    }
}

@Composable
internal fun FeedbackCard(title: String, message: String, busy: Boolean = false, error: Boolean = false,
    action: String? = null, onAction: () -> Unit = {}, modifier: Modifier = Modifier) {
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
        color = if (error) MaterialTheme.colors.error.copy(alpha = .09f) else MaterialTheme.colors.surface,
        elevation = 0.dp) {
        Column(Modifier.padding(AppSpace.medium), verticalArrangement = Arrangement.spacedBy(AppSpace.small)) {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(title, style = MaterialTheme.typography.subtitle1, modifier = Modifier.semantics { heading() },
                color = if (error) MaterialTheme.colors.error else MaterialTheme.colors.onSurface)
            Text(message, style = MaterialTheme.typography.body2)
            if (action != null) TextButton(onAction, Modifier.heightIn(min = 48.dp)) { Text(action) }
        }
    }
}

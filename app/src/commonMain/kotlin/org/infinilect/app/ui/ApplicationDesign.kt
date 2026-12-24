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
    val contentWidth = 1120.dp
}

internal fun applicationColors(dark: Boolean): Colors = if (dark) darkColors(
    primary = Color(0xFFA8CEE0), primaryVariant = Color(0xFF6FA3BC), secondary = Color(0xFFA8CEE0),
    background = Color(0xFF111B21), surface = Color(0xFF1A272F),
    onPrimary = Color(0xFF0E2C3A), onSecondary = Color(0xFF0E2C3A),
    onBackground = Color(0xFFE4ECF0), onSurface = Color(0xFFE4ECF0),
    error = Color(0xFFFFB4AB), onError = Color(0xFF5F1413),
) else lightColors(
    primary = Color(0xFF1F5068), primaryVariant = Color(0xFF203440), secondary = Color(0xFF1F5068),
    background = Color(0xFFEDF1F4), surface = Color(0xFFFFFFFF),
    onPrimary = Color.White, onSecondary = Color.White,
    onBackground = Color(0xFF14242D), onSurface = Color(0xFF14242D),
    error = Color(0xFFAB302B), onError = Color.White,
)

/** Slate is the launcher background. Saffron means only one thing, "you are here", so it
 * never colours an action, a selection or decoration. */
internal object ReadingPalette {
    val slate = Color(0xFF203440)
    val strip = Color(0xFF14242D)
    val place = Color(0xFFF4B53F)
    val placeOnPaper = Color(0xFFB87800)
}

/** Ibarra Real Nova sets titles and headings. Controls, metadata and body text keep the
 * platform typeface, which also remains the fallback for scripts Ibarra does not cover. */
@Composable
private fun titleTypeface() = FontFamily(Font(Res.font.ibarra_real_nova, FontWeight.SemiBold))

/** Theme applies to application destinations, not content readers. */
@Composable
internal fun ApplicationTheme(mode: ApplicationThemeMode, appearance: (ReaderAppearance) -> Unit = {}, content: @Composable () -> Unit) {
    val dark = mode.isDark(isSystemInDarkTheme())
    val colors = applicationColors(dark)
    val latest by rememberUpdatedState(appearance)
    SideEffect { latest(ReaderAppearance(dark, colors.background)) }
    val base = MaterialTheme.typography
    val title = base.h6.copy(fontFamily = titleTypeface(), fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp)
    MaterialTheme(colors = colors, typography = Typography(
        h4 = title.copy(fontSize = 31.sp, lineHeight = 36.sp),
        h5 = title.copy(fontSize = 27.sp, lineHeight = 31.sp),
        h6 = title.copy(fontSize = 21.sp, lineHeight = 25.sp),
        subtitle1 = base.subtitle1.copy(fontWeight = FontWeight.Medium, letterSpacing = 0.sp),
        subtitle2 = base.subtitle2.copy(letterSpacing = 0.sp),
        body1 = base.body1.copy(fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.sp),
        body2 = base.body2.copy(fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.sp),
        button = base.button.copy(fontSize = 14.sp, letterSpacing = 0.sp),
        caption = base.caption.copy(letterSpacing = 0.sp),
    ), shapes = Shapes(RoundedCornerShape(8.dp), RoundedCornerShape(12.dp), RoundedCornerShape(20.dp))) {
        Surface(Modifier.fillMaxSize(), color = colors.background, content = content)
    }
}

/** The one emphatic surface: what is being read now, or how to start. Dark in both themes. */
@Composable
internal fun ReadingPanel(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    MaterialTheme(colors = applicationColors(true), typography = MaterialTheme.typography, shapes = MaterialTheme.shapes) {
        // Slate is not a theme role, so Surface cannot infer its content colour.
        Surface(modifier, color = ReadingPalette.slate, contentColor = MaterialTheme.colors.onSurface,
            shape = MaterialTheme.shapes.medium, content = content)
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

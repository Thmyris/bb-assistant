package com.barkbark.assistant.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** The app's tile colour (tools/make_icon.py), its one accent. */
val Accent = Color(0xFFE8710A)

// The BarkBark suite's greys, from the paw badge: disc #262626, rim #606060, paw #D8D8D8.
private val Background = Color(0xFF1A1A1A)   // also res/values/colors.xml, for the window before Compose
private val Row = Color(0xFF262626)
private val RowHigh = Color(0xFF2E2E2E)
private val Rim = Color(0xFF606060)
private val Text = Color(0xFFD8D8D8)
private val TextDim = Color(0xFF9A9A9A)       // #606060 is too faint for words on #1A1A1A

private val BarkBarkDark = darkColorScheme(
    primary = Accent,
    onPrimary = Background,
    primaryContainer = Accent,
    onPrimaryContainer = Background,
    inversePrimary = Color(0xFFA84F00),
    secondary = Color(0xFFFFB680),
    onSecondary = Background,
    secondaryContainer = Color(0xFF4A2E12),
    onSecondaryContainer = Color(0xFFFFD8B5),
    background = Background,
    onBackground = Text,
    surface = Background,
    onSurface = Text,
    surfaceVariant = Row,
    onSurfaceVariant = TextDim,
    surfaceTint = Color.Transparent,
    surfaceContainerLowest = Background,
    surfaceContainerLow = Color(0xFF202020),
    surfaceContainer = Row,
    surfaceContainerHigh = Row,
    surfaceContainerHighest = RowHigh,
    surfaceBright = RowHigh,
    surfaceDim = Background,
    inverseSurface = Text,
    inverseOnSurface = Background,
    outline = Rim,
    outlineVariant = Color(0xFF3A3A3A),
)

/** Dark, always: the BarkBark look. */
@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = BarkBarkDark, content = content)
}

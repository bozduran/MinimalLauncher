package com.example.minimallauncher.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontFamily

@Composable
fun MinimalLauncherTheme(
    palette: LauncherPalette,
    fontFamily: FontFamily = JetBrainsMono,
    content: @Composable () -> Unit,
) {
    val isDark = palette.bg.luminance() < 0.5f

    val scheme = if (isDark) {
        darkColorScheme(
            background = palette.bg,
            surface = palette.surface,
            surfaceVariant = palette.surface2,
            onBackground = palette.text,
            onSurface = palette.text,
            primary = palette.accent,
            onPrimary = palette.bg,
            secondary = palette.accentSoft,
            outline = palette.border,
        )
    } else {
        lightColorScheme(
            background = palette.bg,
            surface = palette.surface,
            surfaceVariant = palette.surface2,
            onBackground = palette.text,
            onSurface = palette.text,
            primary = palette.accent,
            onPrimary = palette.bg,
            secondary = palette.accentSoft,
            outline = palette.border,
        )
    }

    // Rebuilt only when the user picks a different font; the scale is otherwise
    // constant and Material reads it on every text node.
    val typography = remember(fontFamily) { appTypography(fontFamily) }

    CompositionLocalProvider(
        LocalPalette provides palette,
        LocalLauncherFontFamily provides fontFamily,
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = typography,
            content = content,
        )
    }
}
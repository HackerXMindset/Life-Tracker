package com.lifetracker.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.dp

/** Space Mono, the paper look's font, from the two files inside the app (copied from the phone app's `assets/fonts`). */
object PaperFonts {
    fun family(): FontFamily = FontFamily(
        Font(resource = "fonts/SpaceMono-Regular.ttf", weight = FontWeight.Normal),
        Font(resource = "fonts/SpaceMono-Bold.ttf", weight = FontWeight.Bold),
    )

    /** Material's text styles, all in [family]. */
    fun typography(family: FontFamily): Typography {
        fun TextStyle.f() = copy(fontFamily = family)
        val d = Typography()
        return Typography(
            displayLarge = d.displayLarge.f(), displayMedium = d.displayMedium.f(), displaySmall = d.displaySmall.f(),
            headlineLarge = d.headlineLarge.f(), headlineMedium = d.headlineMedium.f(), headlineSmall = d.headlineSmall.f(),
            titleLarge = d.titleLarge.f(), titleMedium = d.titleMedium.f(), titleSmall = d.titleSmall.f(),
            bodyLarge = d.bodyLarge.f(), bodyMedium = d.bodyMedium.f(), bodySmall = d.bodySmall.f(),
            labelLarge = d.labelLarge.f(), labelMedium = d.labelMedium.f(), labelSmall = d.labelSmall.f(),
        )
    }
}

private fun scheme(p: PaperColors) = if (p.dark) {
    darkColorScheme(
        primary = p.ink, onPrimary = p.bg,
        secondary = p.accent, onSecondary = p.accentInk,
        secondaryContainer = p.accentSoft, onSecondaryContainer = p.ink,
        tertiary = p.sun, onTertiary = p.bg,
        background = p.bg, onBackground = p.ink,
        surface = p.surface, onSurface = p.ink,
        surfaceVariant = p.surface2, onSurfaceVariant = p.ink2,
        surfaceContainer = p.surface, surfaceContainerHigh = p.surface, surfaceContainerHighest = p.surface2,
        outline = p.line, outlineVariant = p.line,
        error = p.bad, onError = p.bg,
    )
} else {
    lightColorScheme(
        primary = p.ink, onPrimary = p.bg,
        secondary = p.accent, onSecondary = p.accentInk,
        secondaryContainer = p.accentSoft, onSecondaryContainer = p.ink,
        tertiary = p.sun, onTertiary = p.ink,
        background = p.bg, onBackground = p.ink,
        surface = p.surface, onSurface = p.ink,
        surfaceVariant = p.surface2, onSurfaceVariant = p.ink2,
        surfaceContainer = p.surface, surfaceContainerHigh = p.surface, surfaceContainerHighest = p.surface2,
        outline = p.line, outlineVariant = p.line,
        error = p.bad, onError = p.accentInk,
    )
}

private val PaperShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

/** The paper look for the whole window. [mode] System follows the Windows light or dark setting. */
@Composable
fun KairosTheme(mode: ThemeMode = ThemeMode.System, content: @Composable () -> Unit) {
    val dark = ThemeModes.isDark(mode, isSystemInDarkTheme())
    val paper = if (dark) DarkPaper else LightPaper
    val family = remember { PaperFonts.family() }
    val typography = remember(family) { PaperFonts.typography(family) }
    CompositionLocalProvider(LocalPaper provides paper) {
        MaterialTheme(colorScheme = scheme(paper), typography = typography, shapes = PaperShapes, content = content)
    }
}

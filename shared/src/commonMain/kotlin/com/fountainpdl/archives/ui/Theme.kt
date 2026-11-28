package com.fountainpdl.archives.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark"),
    AMOLED("AMOLED");

    fun isDark(systemDark: Boolean): Boolean = when (this) {
        SYSTEM -> systemDark
        LIGHT -> false
        DARK, AMOLED -> true
    }
}

/** Fountain design tokens, drawn from the violet and silver logo. */
private object Palette {
    val Violet = Color(0xFF6D1BD1)
    val VioletBright = Color(0xFFCFA9FF)
    val VioletDeep = Color(0xFF2A0A5E)
    val VioletMist = Color(0xFFEBDDFF)
    val Magenta = Color(0xFF9C1FA8)
    val MagentaBright = Color(0xFFF3A8F7)
    val Night = Color(0xFF0F0A19)
    val NightRaised = Color(0xFF1B142A)
    val NightHigh = Color(0xFF2A2140)
    val Silver = Color(0xFFEDE8F5)
    val Paper = Color(0xFFFCF8FF)
    val PaperRaised = Color(0xFFF2EBFA)
    val Ink = Color(0xFF1C1626)
}

private val LightColors = lightColorScheme(
    primary = Palette.Violet,
    onPrimary = Color.White,
    primaryContainer = Palette.VioletMist,
    onPrimaryContainer = Palette.VioletDeep,
    secondary = Palette.Magenta,
    onSecondary = Color.White,
    secondaryContainer = Palette.VioletMist,
    onSecondaryContainer = Palette.VioletDeep,
    background = Palette.Paper,
    onBackground = Palette.Ink,
    surface = Palette.Paper,
    onSurface = Palette.Ink,
    surfaceVariant = Palette.PaperRaised,
    onSurfaceVariant = Color(0xFF4B4358),
    surfaceContainer = Palette.PaperRaised,
    surfaceContainerHigh = Color(0xFFEBE2F6),
    surfaceContainerHighest = Color(0xFFE4DAF1),
)

private val DarkColors = darkColorScheme(
    primary = Palette.VioletBright,
    onPrimary = Palette.VioletDeep,
    primaryContainer = Color(0xFF4A148C),
    onPrimaryContainer = Palette.VioletMist,
    secondary = Palette.MagentaBright,
    onSecondary = Color(0xFF4A0550),
    secondaryContainer = Color(0xFF3D2366),
    onSecondaryContainer = Palette.VioletMist,
    background = Palette.Night,
    onBackground = Palette.Silver,
    surface = Palette.Night,
    onSurface = Palette.Silver,
    surfaceVariant = Palette.NightRaised,
    onSurfaceVariant = Color(0xFFCBC2DA),
    surfaceContainer = Palette.NightRaised,
    surfaceContainerHigh = Color(0xFF221A34),
    surfaceContainerHighest = Palette.NightHigh,
)

private val AmoledColors = DarkColors.copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceVariant = Color(0xFF100C18),
    surfaceContainer = Color(0xFF0C0912),
    surfaceContainerHigh = Color(0xFF130F1D),
    surfaceContainerHighest = Color(0xFF1A1427),
)

fun fountainColorScheme(mode: ThemeMode, systemDark: Boolean): ColorScheme = when {
    mode == ThemeMode.AMOLED -> AmoledColors
    mode.isDark(systemDark) -> DarkColors
    else -> LightColors
}

package com.fountainpdl.archives.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import com.fountainpdl.archives.core.settings.Accent
import com.fountainpdl.archives.core.settings.ThemeMode

/** Fountain design tokens: one tonal pair per accent over violet-tinted neutrals. */
private class AccentTones(
    val light: Color,
    val lightContainer: Color,
    val onLightContainer: Color,
    val dark: Color,
    val onDark: Color,
    val darkContainer: Color,
)

private fun tones(accent: Accent): AccentTones = when (accent) {
    Accent.VIOLET -> AccentTones(
        Color(0xFF6D1BD1), Color(0xFFEBDDFF), Color(0xFF2A0A5E),
        Color(0xFFCFA9FF), Color(0xFF2A0A5E), Color(0xFF4A148C),
    )
    Accent.MAGENTA -> AccentTones(
        Color(0xFF9C1FA8), Color(0xFFFFD6FB), Color(0xFF37003D),
        Color(0xFFF3A8F7), Color(0xFF4A0550), Color(0xFF6E1478),
    )
    Accent.BLUE -> AccentTones(
        Color(0xFF2457C5), Color(0xFFDAE2FF), Color(0xFF001849),
        Color(0xFFB1C5FF), Color(0xFF002C70), Color(0xFF123F96),
    )
    Accent.TEAL -> AccentTones(
        Color(0xFF006B62), Color(0xFFA6F2E6), Color(0xFF00201D),
        Color(0xFF7FD8CC), Color(0xFF003732), Color(0xFF005049),
    )
    Accent.AMBER -> AccentTones(
        Color(0xFF7F5700), Color(0xFFFFDEA8), Color(0xFF281800),
        Color(0xFFF6BD48), Color(0xFF432C00), Color(0xFF604100),
    )
}

private val Night = Color(0xFF0F0A19)
private val Silver = Color(0xFFEDE8F5)
private val Paper = Color(0xFFFCF8FF)
private val Ink = Color(0xFF1C1626)

private fun lightScheme(accent: AccentTones): ColorScheme = lightColorScheme(
    primary = accent.light,
    onPrimary = Color.White,
    primaryContainer = accent.lightContainer,
    onPrimaryContainer = accent.onLightContainer,
    secondary = accent.light,
    onSecondary = Color.White,
    secondaryContainer = accent.lightContainer,
    onSecondaryContainer = accent.onLightContainer,
    background = Paper,
    onBackground = Ink,
    surface = Paper,
    onSurface = Ink,
    surfaceVariant = Color(0xFFF2EBFA),
    onSurfaceVariant = Color(0xFF4B4358),
    surfaceContainerLow = Color(0xFFF6F0FC),
    surfaceContainer = Color(0xFFF2EBFA),
    surfaceContainerHigh = Color(0xFFEBE2F6),
    surfaceContainerHighest = Color(0xFFE4DAF1),
)

private fun darkScheme(accent: AccentTones): ColorScheme = darkColorScheme(
    primary = accent.dark,
    onPrimary = accent.onDark,
    primaryContainer = accent.darkContainer,
    onPrimaryContainer = accent.lightContainer,
    secondary = accent.dark,
    onSecondary = accent.onDark,
    secondaryContainer = accent.darkContainer,
    onSecondaryContainer = accent.lightContainer,
    background = Night,
    onBackground = Silver,
    surface = Night,
    onSurface = Silver,
    surfaceVariant = Color(0xFF1B142A),
    onSurfaceVariant = Color(0xFFCBC2DA),
    surfaceContainerLow = Color(0xFF161021),
    surfaceContainer = Color(0xFF1B142A),
    surfaceContainerHigh = Color(0xFF221A34),
    surfaceContainerHighest = Color(0xFF2A2140),
)

fun fountainColorScheme(mode: ThemeMode, accent: Accent, systemDark: Boolean): ColorScheme {
    val tones = tones(accent)
    return when {
        mode == ThemeMode.AMOLED -> darkScheme(tones).copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceVariant = Color(0xFF100C18),
            surfaceContainerLow = Color(0xFF08060C),
            surfaceContainer = Color(0xFF0C0912),
            surfaceContainerHigh = Color(0xFF130F1D),
            surfaceContainerHighest = Color(0xFF1A1427),
        )
        mode.isDark(systemDark) -> darkScheme(tones)
        else -> lightScheme(tones)
    }
}

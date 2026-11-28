package com.fountainpdl.archives.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.fountainpdl.archives.core.model.PlatformInfo

/**
 * Phase 0 root screen. It shows only what really works today: branding, build
 * details and theme switching. Navigation and the dashboard arrive in Phase 1.
 */
@Composable
fun FountainApp(
    platform: PlatformInfo,
    versionName: String,
    onDarkThemeChanged: (Boolean) -> Unit = {},
) {
    var themeName by rememberSaveable { mutableStateOf(ThemeMode.SYSTEM.name) }
    val themeMode = ThemeMode.valueOf(themeName)
    val systemDark = isSystemInDarkTheme()
    val dark = themeMode.isDark(systemDark)

    LaunchedEffect(dark) { onDarkThemeChanged(dark) }

    MaterialTheme(colorScheme = fountainColorScheme(themeMode, systemDark)) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(
                modifier = Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(
                    modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Image(
                        painter = brandPainter(),
                        contentDescription = "Fountain Archives logo",
                        modifier = Modifier.size(220.dp),
                    )
                    Text(
                        text = "Foundation build. File browsing and archive tools are not included yet.",
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                    )
                    AppearanceCard(selected = themeMode, onSelected = { themeName = it.name })
                    BuildCard(platform = platform, versionName = versionName)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppearanceCard(selected: ThemeMode, onSelected: (ThemeMode) -> Unit) {
    SectionCard(title = "Appearance") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ThemeMode.entries.forEach { mode ->
                FilterChip(
                    selected = mode == selected,
                    onClick = { onSelected(mode) },
                    label = { Text(mode.label) },
                )
            }
        }
        Text(
            text = "The theme resets when the app is fully closed. Saved settings arrive in Phase 1.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun BuildCard(platform: PlatformInfo, versionName: String) {
    SectionCard(title = "This build") {
        Text("Version $versionName")
        Text("${platform.kind.label}: ${platform.osDescription}")
        Text("By FountainPDL", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            content()
        }
    }
}

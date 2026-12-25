package com.fountainpdl.archives.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.testTag
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.fountainpdl.archives.app.AppController
import com.fountainpdl.archives.app.AppUiState
import com.fountainpdl.archives.core.model.PlatformInfo
import com.fountainpdl.archives.core.settings.Accent
import com.fountainpdl.archives.core.settings.ThemeMode
import com.fountainpdl.archives.core.settings.ViewMode
import com.fountainpdl.archives.core.storage.FullAccess
import com.fountainpdl.archives.core.storage.SortField

@Composable
internal fun SettingsScreen(
    state: AppUiState,
    controller: AppController,
    actions: PlatformActions,
    platform: PlatformInfo,
    versionName: String,
) {
    val settings = state.settings
    val listing = settings.listing
    var query by rememberSaveable { mutableStateOf("") }
    val needle = query.trim().lowercase()
    // A group shows when the search matches its name or any word listed for it.
    fun shown(title: String, words: String) = needle.isEmpty() || needle in title.lowercase() || needle in words.lowercase()
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Settings")
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            placeholder = { Text("Search settings") },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("settings-search"),
        )
        Box(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (shown("Appearance", "theme dark light accent colour")) FoldCard("Appearance", forceOpen = needle.isNotEmpty()) {
                    Choices("Theme", ThemeMode.entries, settings.theme, { it.label }) { choice ->
                        controller.updateSettings { it.copy(theme = choice) }
                    }
                    Choices("Accent colour", Accent.entries, settings.accent, { it.label }) { choice ->
                        controller.updateSettings { it.copy(accent = choice) }
                    }
                }
                if (shown("Browsing", "view list grid sort order folders hidden thumbnails extensions open files viewer")) FoldCard("Browsing", forceOpen = needle.isNotEmpty()) {
                    Choices("View", ViewMode.entries, settings.viewMode, { it.label }) { choice ->
                        controller.updateSettings { it.copy(viewMode = choice) }
                    }
                    Choices("Sort by", SortField.entries, listing.sortField, { it.label }) { choice ->
                        controller.updateSettings { it.copy(listing = it.listing.copy(sortField = choice)) }
                    }
                    Toggle("Ascending order", listing.ascending) { on ->
                        controller.updateSettings { it.copy(listing = it.listing.copy(ascending = on)) }
                    }
                    Toggle("Folders first", listing.foldersFirst) { on ->
                        controller.updateSettings { it.copy(listing = it.listing.copy(foldersFirst = on)) }
                    }
                    Toggle("Show hidden files", listing.showHidden) { on ->
                        controller.updateSettings { it.copy(listing = it.listing.copy(showHidden = on)) }
                    }
                    Toggle("Show thumbnails", settings.showThumbnails) { on ->
                        controller.updateSettings { it.copy(showThumbnails = on) }
                    }
                    Toggle("Show file extensions", settings.showExtensions) { on ->
                        controller.updateSettings { it.copy(showExtensions = on) }
                    }
                    Toggle("Open files inside the app", settings.openInApp) { on ->
                        controller.updateSettings { it.copy(openInApp = on) }
                    }
                    SupportingText("Off sends documents, media and code to other apps instead of the built-in viewers.")
                }
                if (shown("Home screen", "dashboard sections order")) FoldCard("Home screen", forceOpen = needle.isNotEmpty()) {
                    settings.dashboard.forEachIndexed { index, entry ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) {
                                Toggle(entry.section.label, entry.visible) { on ->
                                    controller.updateSettings { it.setDashboardVisible(entry.section, on) }
                                }
                            }
                            IconAction(FountainIcons.Up, "Move ${entry.section.label} up", enabled = index > 0) {
                                controller.updateSettings { it.moveDashboardSection(entry.section, -1) }
                            }
                            IconAction(
                                FountainIcons.Down,
                                "Move ${entry.section.label} down",
                                enabled = index < settings.dashboard.lastIndex,
                            ) {
                                controller.updateSettings { it.moveDashboardSection(entry.section, 1) }
                            }
                        }
                    }
                }
                if (shown("Storage access and privacy", "permission access folders privacy")) FoldCard("Storage access and privacy", forceOpen = needle.isNotEmpty()) {
                    Text(
                        when (state.storage.fullAccess) {
                            FullAccess.GRANTED -> "File access is allowed. You can withdraw it in system settings."
                            FullAccess.NOT_GRANTED -> "File access is off. Only added folders and app files can be browsed."
                            FullAccess.NOT_APPLICABLE -> "The app can read what your user account can read."
                        },
                    )
                    AccessButtons(actions, showFullAccess = state.storage.fullAccess != FullAccess.NOT_APPLICABLE)
                    SupportingText(
                        "The app reads your files to list, preview and search them, and does not change them. " +
                            "Opening a file lets the app you choose read it. There is no advertising, " +
                            "analytics or network feature.",
                    )
                }
                if (shown("History", "recent searches favourites clear")) FoldCard("History", forceOpen = needle.isNotEmpty()) {
                    SupportingText("Favourites, recently opened files and searches are stored only on this device.")
                    OutlinedButton(onClick = controller::clearRecent, enabled = state.library.recent.isNotEmpty()) {
                        Text("Clear recently opened")
                    }
                    OutlinedButton(
                        onClick = controller::clearSearchHistory,
                        enabled = state.library.searches.isNotEmpty(),
                    ) { Text("Clear search history") }
                }
                if (shown("About", "version brand")) FoldCard("About", forceOpen = needle.isNotEmpty()) {
                    Image(
                        painter = brandPainter(),
                        contentDescription = null,
                        modifier = Modifier.size(120.dp),
                    )
                    Text("Fountain Archives $versionName")
                    Text("${platform.kind.label}: ${platform.osDescription}")
                    SupportingText("By FountainPDL. Files, archives, viewers and editors work without needing other apps.")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Choices(title: String, options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    SupportingText(title)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            FilterChip(selected = option == selected, onClick = { onSelect(option) }, label = { Text(label(option)) })
        }
    }
}

@Composable
private fun Toggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** A settings group that folds away. Searching opens every matching group. */
@Composable
private fun FoldCard(title: String, forceOpen: Boolean, content: @Composable () -> Unit) {
    var open by rememberSaveable(title) { mutableStateOf(true) }
    val expanded = open || forceOpen
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth().clickable { open = !open }.testTag("fold-$title"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(if (expanded) "▴" else "▾", style = MaterialTheme.typography.titleMedium)
            }
            if (expanded) content()
        }
    }
}

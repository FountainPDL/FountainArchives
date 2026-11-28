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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.fountainpdl.archives.app.AppController
import com.fountainpdl.archives.app.AppUiState
import com.fountainpdl.archives.core.settings.DashboardSection
import com.fountainpdl.archives.core.storage.FullAccess
import com.fountainpdl.archives.core.storage.LocationKind

@Composable
internal fun HomeScreen(state: AppUiState, controller: AppController, actions: PlatformActions) {
    Box(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painter = brandPainter(), contentDescription = null, modifier = Modifier.size(64.dp))
                Text(
                    text = "Fountain Archives",
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(start = 12.dp).semantics { heading() },
                )
            }

            if (state.storageLoading && state.storage.locations.isEmpty()) CircularProgressIndicator()
            state.storageError?.let {
                Text("Storage could not be read: $it", color = MaterialTheme.colorScheme.error)
                OutlinedButton(onClick = controller::reloadStorage) { Text("Try again") }
            }

            if (state.storage.fullAccess == FullAccess.NOT_GRANTED) {
                SectionCard("Choose what the app can see") {
                    Text(
                        "Allow file access to browse shared and removable storage, or add only " +
                            "the folders you choose. Other apps' private data stays off limits either way.",
                    )
                    AccessButtons(actions, showFullAccess = true)
                }
            }

            state.settings.dashboard.filter { it.visible }.forEach { entry ->
                when (entry.section) {
                    DashboardSection.STORAGE -> StorageSection(state, controller, actions)
                    DashboardSection.QUICK_ACCESS -> QuickAccessSection(state, controller)
                    DashboardSection.ADDED_FOLDERS -> AddedFoldersSection(state, controller, actions)
                }
            }
        }
    }
}

@Composable
private fun StorageSection(state: AppUiState, controller: AppController, actions: PlatformActions) {
    val drives = state.storage.locations.filter { it.space != null }
    if (drives.isEmpty()) {
        if (!state.storageLoading) SupportingText("No storage information is available on this device.")
        return
    }
    SectionTitle("Storage")
    drives.forEach { location ->
        LocationCard(location, { controller.openLocation(location) }, actions::requestFullAccess)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickAccessSection(state: AppUiState, controller: AppController) {
    if (state.storage.shortcuts.isEmpty()) return
    SectionTitle("Quick access")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        state.storage.shortcuts.forEach { shortcut ->
            AssistChip(
                onClick = { controller.openShortcut(shortcut) },
                label = { Text(shortcut.name) },
                leadingIcon = { Icon(FountainIcons.Folder, contentDescription = null, Modifier.size(18.dp)) },
            )
        }
    }
}

@Composable
private fun AddedFoldersSection(state: AppUiState, controller: AppController, actions: PlatformActions) {
    if (!actions.canAddFolders) return
    SectionTitle("Added folders")
    val folders = state.storage.locations.filter { it.kind == LocationKind.USER_FOLDER }
    if (folders.isEmpty()) {
        SupportingText("Folders you add, including some USB and cloud locations, appear here.")
    }
    folders.forEach { location ->
        LocationCard(location, { controller.openLocation(location) }, actions::requestFullAccess)
    }
    // The access card above already offers this button when full access is off.
    if (state.storage.fullAccess != FullAccess.NOT_GRANTED) AccessButtons(actions, showFullAccess = false)
}

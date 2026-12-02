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
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.fountainpdl.archives.app.AppController
import com.fountainpdl.archives.app.AppUiState
import com.fountainpdl.archives.app.HomePage
import com.fountainpdl.archives.core.library.SavedEntry
import com.fountainpdl.archives.core.settings.DashboardSection
import com.fountainpdl.archives.core.storage.FullAccess
import com.fountainpdl.archives.core.storage.LocationKind
import com.fountainpdl.archives.core.storage.TypeFilter

@Composable
internal fun HomeScreen(state: AppUiState, host: ItemHost) {
    val controller = host.controller
    val actions = host.actions
    Box(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // The logo carries the app name, so no separate title is needed.
            Image(
                painter = brandPainter(),
                contentDescription = "Fountain Archives",
                modifier = Modifier.align(Alignment.CenterHorizontally).size(184.dp).semantics { heading() },
            )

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
                    DashboardSection.CATEGORIES -> CategoriesSection(controller)
                    DashboardSection.FAVORITES -> SavedSection(
                        "Favourites", FountainIcons.Star, state.library.favorites, HomePage.Favorites, state, host,
                    )
                    DashboardSection.RECENT -> SavedSection(
                        "Recently opened", FountainIcons.Clock, state.library.recent, HomePage.Recent, state, host,
                    )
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
private fun CategoriesSection(controller: AppController) {
    SectionTitle("Categories")
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        maxItemsInEachRow = 3,
        modifier = Modifier.fillMaxWidth(),
    ) {
        TypeFilter.categories.forEach { type ->
            Card(onClick = { controller.openPage(HomePage.Category(type)) }, modifier = Modifier.weight(1f)) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp, horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        iconFor(type),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp),
                    )
                    Text(
                        type.label,
                        style = MaterialTheme.typography.labelMedium,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun SavedSection(
    title: String,
    icon: ImageVector,
    entries: List<SavedEntry>,
    page: HomePage,
    state: AppUiState,
    host: ItemHost,
) {
    Card(onClick = { host.controller.openPage(page) }, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(title, Modifier.weight(1f).padding(start = 16.dp), style = MaterialTheme.typography.titleSmall)
            SupportingText(if (entries.isEmpty()) "None yet" else "See all (${entries.size})")
        }
    }
    // Recent entries are newest first; favourites keep the order they were added.
    entries.take(3).forEach { HitRow(it.toHit(), state, host) }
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

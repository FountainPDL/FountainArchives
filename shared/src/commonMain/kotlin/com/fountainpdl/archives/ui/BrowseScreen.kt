package com.fountainpdl.archives.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fountainpdl.archives.app.AppController
import com.fountainpdl.archives.app.AppUiState
import com.fountainpdl.archives.app.Listing
import com.fountainpdl.archives.app.OpenFolder
import com.fountainpdl.archives.core.model.FileCategory
import com.fountainpdl.archives.core.model.formatByteSize
import com.fountainpdl.archives.core.settings.AppSettings
import com.fountainpdl.archives.core.settings.ViewMode
import com.fountainpdl.archives.core.storage.FileItem
import com.fountainpdl.archives.core.storage.FileRef
import com.fountainpdl.archives.core.storage.FullAccess
import com.fountainpdl.archives.core.storage.ListResult
import com.fountainpdl.archives.core.storage.ListingOptions
import com.fountainpdl.archives.core.storage.SortField
import com.fountainpdl.archives.core.storage.StorageLocation
import com.fountainpdl.archives.core.storage.arrange
import com.fountainpdl.archives.core.storage.extensionOf

@Composable
internal fun BrowseScreen(state: AppUiState, controller: AppController, actions: PlatformActions) {
    // Keeps each folder's scroll position while moving up and down the tree.
    val scrollStates = rememberSaveableStateHolder()
    val folder = state.folder
    if (folder == null) {
        LocationList(state, controller, actions)
    } else {
        FolderView(folder, state, controller, actions) { content ->
            scrollStates.SaveableStateProvider(folder.trail.last().ref.toString(), content)
        }
    }
}

@Composable
private fun LocationList(state: AppUiState, controller: AppController, actions: PlatformActions) {
    var forgetting by remember { mutableStateOf<StorageLocation?>(null) }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Browse") {
            IconAction(FountainIcons.Refresh, "Refresh locations", onClick = controller::reloadStorage)
        }
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state.storage.locations.isEmpty()) {
                item {
                    if (state.storageLoading) {
                        CircularProgressIndicator()
                    } else {
                        Text(state.storageError ?: "No storage locations are available on this platform yet.")
                    }
                }
            }
            items(state.storage.locations) { location ->
                LocationCard(
                    location = location,
                    onOpen = { controller.openLocation(location) },
                    onRequestAccess = actions::requestFullAccess,
                    onForget = if (location.canForget) {
                        { forgetting = location }
                    } else {
                        null
                    },
                )
            }
            if (actions.canAddFolders) {
                item { AccessButtons(actions, state.storage.fullAccess == FullAccess.NOT_GRANTED) }
            }
        }
    }
    forgetting?.let { location ->
        AlertDialog(
            onDismissRequest = { forgetting = null },
            title = { Text("Forget this folder?") },
            text = { Text("Fountain Archives will lose access to \"${location.name}\". No files are deleted.") },
            confirmButton = {
                TextButton(onClick = {
                    actions.forgetFolder(location)
                    forgetting = null
                }) { Text("Forget") }
            },
            dismissButton = { TextButton(onClick = { forgetting = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun FolderView(
    folder: OpenFolder,
    state: AppUiState,
    controller: AppController,
    actions: PlatformActions,
    keepScroll: @Composable (@Composable () -> Unit) -> Unit,
) {
    var details by remember(folder.trail) { mutableStateOf<FileItem?>(null) }
    val settings = state.settings

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(folder.trail.last().name, onBack = { controller.back() }) {
            IconAction(FountainIcons.Refresh, "Refresh folder", onClick = controller::refreshFolder)
            ViewMenu(settings, controller)
            SortMenu(settings, controller)
        }
        Breadcrumbs(folder, controller)
        HorizontalDivider()

        when (val listing = folder.listing) {
            Listing.Loading -> Centered { CircularProgressIndicator() }
            is Listing.Done -> when (val result = listing.result) {
                is ListResult.Success -> {
                    val visible = remember(result, settings.listing) { arrange(result.items, settings.listing) }
                    if (result.mayBeIncomplete) {
                        Notice("The storage provider is still loading. Refresh to see more.")
                    }
                    if (result.unreadableCount > 0) {
                        Notice("Entries that could not be read: ${result.unreadableCount}")
                    }
                    if (visible.isEmpty()) {
                        Centered {
                            Text(
                                if (result.items.isEmpty()) "This folder is empty."
                                else "Only hidden items are here. Turn on hidden files in the sort menu.",
                                textAlign = TextAlign.Center,
                            )
                        }
                    } else {
                        keepScroll {
                            Items(visible, settings, actions, controller::openChild) { details = it }
                        }
                    }
                }
                ListResult.PermissionDenied -> Problem("The app does not have permission to read this folder.") {
                    if (state.storage.fullAccess == FullAccess.NOT_GRANTED) {
                        AccessButtons(actions, showFullAccess = true)
                    }
                    Button(onClick = controller::refreshFolder) { Text("Try again") }
                }
                ListResult.NotFound -> Problem("This folder no longer exists or its storage was removed.") {
                    Button(onClick = controller::refreshFolder) { Text("Try again") }
                }
                is ListResult.Failed -> Problem(result.message) {
                    Button(onClick = controller::refreshFolder) { Text("Try again") }
                }
            }
        }
    }

    details?.let { item ->
        DetailsDialog(item, folder, actions) { details = null }
    }
}

@Composable
private fun Breadcrumbs(folder: OpenFolder, controller: AppController) {
    val scroll = rememberLazyListState()
    LaunchedEffect(folder.trail) { scroll.scrollToItem(folder.trail.lastIndex) }
    LazyRow(state = scroll, contentPadding = PaddingValues(horizontal = 8.dp)) {
        itemsIndexed(folder.trail) { index, crumb ->
            val current = index == folder.trail.lastIndex
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (index > 0) Text("›", color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { controller.jumpTo(index) }, enabled = !current) {
                    Text(crumb.name, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun Items(
    items: List<FileItem>,
    settings: AppSettings,
    actions: PlatformActions,
    onOpenFolder: (FileItem) -> Unit,
    onDetails: (FileItem) -> Unit,
) {
    val activate = { item: FileItem -> if (item.isDirectory) onOpenFolder(item) else onDetails(item) }
    if (settings.viewMode == ViewMode.GRID) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(104.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(8.dp),
        ) {
            items(items) { item ->
                Column(
                    modifier = Modifier.clickable { activate(item) }.padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    ItemIcon(item, 48)
                    Text(
                        displayName(item, settings.showExtensions),
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    } else {
        val compact = settings.viewMode == ViewMode.COMPACT
        LazyColumn(Modifier.fillMaxSize()) {
            items(items) { item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { activate(item) }
                        .heightIn(min = if (compact) 48.dp else 64.dp)
                        .padding(start = 16.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ItemIcon(item, if (compact) 22 else 30)
                    Column(Modifier.weight(1f).padding(start = 16.dp)) {
                        Text(
                            displayName(item, settings.showExtensions),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!compact) {
                            val summary = listOfNotNull(
                                if (item.isDirectory) "Folder" else item.sizeBytes?.let(::formatByteSize),
                                item.modifiedMillis?.let(actions::formatDateTime)?.takeIf { it.isNotEmpty() },
                            ).joinToString("  ·  ")
                            if (summary.isNotEmpty()) SupportingText(summary)
                        }
                    }
                    IconAction(FountainIcons.Info, "Details of ${item.name}") { onDetails(item) }
                }
            }
        }
    }
}

@Composable
private fun ItemIcon(item: FileItem, size: Int) {
    Icon(
        imageVector = iconFor(item),
        contentDescription = if (item.isDirectory) "Folder" else FileCategory.fromFileName(item.name).label,
        tint = if (item.isDirectory) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        modifier = Modifier.size(size.dp),
    )
}

private fun displayName(item: FileItem, showExtensions: Boolean): String {
    val extension = extensionOf(item)
    return if (showExtensions || extension.isEmpty()) item.name else item.name.dropLast(extension.length + 1)
}

@Composable
private fun DetailsDialog(item: FileItem, folder: OpenFolder, actions: PlatformActions, onClose: () -> Unit) {
    val location = when (val ref = item.ref) {
        is FileRef.Path -> ref.path
        // Document URIs are not paths, so the folder trail is shown instead.
        is FileRef.Document -> folder.trail.joinToString(" › ") { it.name }
    }
    val rows = listOfNotNull(
        "Type" to if (item.isDirectory) "Folder" else item.mimeType ?: FileCategory.fromFileName(item.name).label,
        item.sizeBytes?.let { "Size" to "${formatByteSize(it)} ($it bytes)" },
        item.modifiedMillis?.let { "Modified" to actions.formatDateTime(it) },
        "Location" to location,
        if (item.isHidden) "Hidden" to "Yes" else null,
    )
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(item.name) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                rows.forEach { (label, value) ->
                    Column {
                        SupportingText(label)
                        Text(value)
                    }
                }
                if (!item.isDirectory) SupportingText("This version cannot open files yet.")
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } },
    )
}

@Composable
private fun ViewMenu(settings: AppSettings, controller: AppController) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconAction(FountainIcons.View, "Change view") { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            ViewMode.entries.forEach { mode ->
                CheckedItem(mode.label, settings.viewMode == mode) {
                    controller.updateSettings { it.copy(viewMode = mode) }
                    open = false
                }
            }
        }
    }
}

@Composable
private fun SortMenu(settings: AppSettings, controller: AppController) {
    var open by remember { mutableStateOf(false) }
    val options = settings.listing
    fun change(value: ListingOptions) = controller.updateSettings { it.copy(listing = value) }
    Box {
        IconAction(FountainIcons.Sort, "Sort and filter") { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            SortField.entries.forEach { field ->
                CheckedItem(field.label, options.sortField == field) { change(options.copy(sortField = field)) }
            }
            HorizontalDivider()
            CheckedItem("Ascending", options.ascending) { change(options.copy(ascending = !options.ascending)) }
            CheckedItem("Folders first", options.foldersFirst) {
                change(options.copy(foldersFirst = !options.foldersFirst))
            }
            CheckedItem("Show hidden files", options.showHidden) {
                change(options.copy(showHidden = !options.showHidden))
            }
        }
    }
}

@Composable
private fun CheckedItem(label: String, checked: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text((if (checked) "✓  " else "     ") + label) },
        onClick = onClick,
    )
}

@Composable
private fun Centered(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) { content() }
}

@Composable
private fun Problem(message: String, buttons: @Composable () -> Unit) {
    Centered {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(message, textAlign = TextAlign.Center)
            buttons()
        }
    }
}

@Composable
private fun Notice(message: String) {
    SupportingText(message, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
}

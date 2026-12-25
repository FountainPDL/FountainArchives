package com.fountainpdl.archives.ui

import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.fountainpdl.archives.app.AppUiState
import com.fountainpdl.archives.app.Listing
import com.fountainpdl.archives.app.OpenFolder
import com.fountainpdl.archives.core.settings.AppSettings
import com.fountainpdl.archives.core.settings.ViewMode
import com.fountainpdl.archives.core.storage.FileItem
import com.fountainpdl.archives.core.storage.FullAccess
import com.fountainpdl.archives.core.storage.ListResult
import com.fountainpdl.archives.core.storage.ListingOptions
import com.fountainpdl.archives.core.storage.ScanHit
import com.fountainpdl.archives.core.storage.SortField
import com.fountainpdl.archives.core.storage.StorageLocation
import com.fountainpdl.archives.core.storage.TypeFilter
import kotlinx.coroutines.delay

@Composable
internal fun BrowseScreen(state: AppUiState, host: ItemHost) {
    val folder = state.folder
    Column(Modifier.fillMaxSize()) {
        if (state.archive == null && state.selection.isEmpty() && state.tabStripOpen) TabStrip(state, host.controller)
        val other = state.splitTab?.let { id -> state.tabs.indexOfFirst { it.id == id } }?.takeIf { it >= 0 }
        if (other == null || state.archive != null) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    state.archive != null -> ArchiveScreen(state, host)
                    folder == null -> LocationList(state, host)
                    else -> FolderView(folder, state, host)
                }
            }
        } else {
            SplitPanes(state, host, other)
        }
    }
}

@Composable
private fun TabStrip(state: AppUiState, controller: com.fountainpdl.archives.app.AppController) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        state.tabs.forEachIndexed { index, tab ->
            val active = index == state.activeTab
            val shown = if (active) state.folder else tab.folder
            val title = shown?.trail?.last()?.name ?: "Browse"
            androidx.compose.material3.FilterChip(
                selected = active,
                onClick = { controller.switchTab(index) },
                label = { Text(title, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 140.dp)) },
                trailingIcon = if (state.tabs.size > 1) {
                    { Text("×", modifier = Modifier.clickable { controller.closeTab(index) }.padding(horizontal = 6.dp).testTag("tab-close-$index")) }
                } else {
                    null
                },
                modifier = Modifier.testTag("tab-$index"),
            )
        }
        androidx.compose.material3.TextButton(onClick = controller::newTab, modifier = Modifier.testTag("tab-new")) { Text("+ Tab") }
        androidx.compose.material3.TextButton(onClick = controller::toggleSplit, modifier = Modifier.testTag("tab-split")) {
            Text(if (state.splitTab == null) "Split" else "Unsplit")
        }
    }
}

@Composable
private fun LocationList(state: AppUiState, host: ItemHost) {
    val controller = host.controller
    val actions = host.actions
    var forgetting by remember { mutableStateOf<StorageLocation?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Browse") {
            IconAction(FountainIcons.Refresh, "Refresh locations", onClick = controller::reloadStorage)
        }
        androidx.compose.material3.pulltorefresh.PullToRefreshBox(
            isRefreshing = refreshing || state.storageLoading,
            onRefresh = {
                refreshing = true
                controller.reloadStorage()
                scope.launch {
                    kotlinx.coroutines.delay(800)
                    refreshing = false
                }
            },
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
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
            items(state.storage.locations, key = { it.id }) { location ->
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
private fun FolderView(folder: OpenFolder, state: AppUiState, host: ItemHost) {
    val controller = host.controller
    val settings = state.settings
    // Created outside the loading branch so that the scroll position survives a reload.
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    var refreshing by remember { mutableStateOf(false) }
    var storageOpen by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    Column(Modifier.fillMaxSize()) {
        if (state.selection.isNotEmpty()) {
            SelectionHeader(state, host)
        } else {
            ScreenHeader(
                folder.trail.last().name,
                onBack = { controller.back() },
                onTitleClick = { storageOpen = !storageOpen },
                titleSuffix = "▾",
            ) {
                // A small arrow brings the tabs in and out; the number says how many tabs are open.
                IconAction(
                    if (state.tabStripOpen) FountainIcons.Up else FountainIcons.Down,
                    if (state.tabStripOpen) "Hide tabs" else "Show tabs (${state.tabs.size} open)",
                    onClick = controller::toggleTabStrip,
                )
                IconAction(FountainIcons.Search, "Search this folder", onClick = controller::searchInCurrentFolder)
                ViewMenu(settings, host)
                SortMenu(settings, host)
                FolderMenu(folder, state, host)
            }
        }
        Breadcrumbs(folder, host)
        StorageStrip(state, folder.locationId, controller, storageOpen) { storageOpen = it }
        if (folder.filter != TypeFilter.ALL) {
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                SupportingText("Showing folders and ${folder.filter.label.lowercase()}", Modifier.weight(1f))
                TextButton(onClick = { controller.setFolderFilter(TypeFilter.ALL) }) { Text("Show all") }
            }
        }
        HorizontalDivider()

        androidx.compose.material3.pulltorefresh.PullToRefreshBox(
            isRefreshing = refreshing || folder.listing is Listing.Loading,
            // A short minimum so a fast reload still shows that something happened.
            onRefresh = {
                refreshing = true
                // Pulling down both reloads the folder and shows every storage with its free space.
                storageOpen = true
                controller.refreshFolder()
                scope.launch {
                    kotlinx.coroutines.delay(800)
                    refreshing = false
                }
            },
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
        when (val listing = folder.listing) {
            Listing.Loading -> DelayedSpinner()
            is Listing.Done -> when (val result = listing.result) {
                is ListResult.Success -> {
                    if (result.mayBeIncomplete) {
                        Notice("The storage provider is still loading. Refresh to see more.")
                    }
                    if (result.unreadableCount > 0) {
                        Notice("Entries that could not be read: ${result.unreadableCount}")
                    }
                    if (listing.visible.isEmpty()) {
                        Centered {
                            Text(
                                when {
                                    result.items.isEmpty() -> "This folder is empty."
                                    folder.filter != TypeFilter.ALL -> "Nothing here matches the filter."
                                    else -> "Only hidden items are here. Turn on hidden files in the sort menu."
                                },
                                textAlign = TextAlign.Center,
                            )
                        }
                    } else {
                        Items(listing.visible, state, host, listState, gridState)
                    }
                }
                ListResult.PermissionDenied -> Problem("The app does not have permission to read this folder.") {
                    if (state.storage.fullAccess == FullAccess.NOT_GRANTED) {
                        AccessButtons(host.actions, showFullAccess = true)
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
        if (state.selection.isEmpty()) PasteBar(state, host)
    }
}

@Composable
private fun SelectionHeader(state: AppUiState, host: ItemHost) {
    val controller = host.controller
    var more by remember { mutableStateOf(false) }
    ScreenHeader("${state.selection.size} selected", onBack = { controller.clearSelection() }) {
        IconAction(FountainIcons.Copy, "Copy", onClick = controller::copySelection)
        IconAction(FountainIcons.Cut, "Cut", onClick = controller::cutSelection)
        IconAction(FountainIcons.Trash, "Delete") { host.dialog = EditDialog.ConfirmDelete(controller.selectedItems()) }
        Box {
            IconAction(FountainIcons.More, "More actions") { more = true }
            DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                DropdownMenuItem(text = { Text("Select all") }, onClick = {
                    more = false
                    controller.selectAll()
                })
                val only = controller.selectedItems().singleOrNull()
                if (only != null) {
                    DropdownMenuItem(text = { Text("Rename") }, onClick = {
                        more = false
                        host.dialog = EditDialog.Rename(only)
                    })
                    DropdownMenuItem(text = { Text("Details") }, onClick = {
                        more = false
                        controller.hitFor(only)?.let(host::showDetails)
                    })
                }
                if (state.canModify && state.splitTab != null) {
                    DropdownMenuItem(text = { Text("Copy to other pane") }, modifier = Modifier.testTag("copy-other-pane"), onClick = {
                        more = false
                        controller.sendToOtherPane(move = false)
                    })
                    DropdownMenuItem(text = { Text("Move to other pane") }, modifier = Modifier.testTag("move-other-pane"), onClick = {
                        more = false
                        controller.sendToOtherPane(move = true)
                    })
                }
                if (state.canModify && state.selection.size > 1) {
                    DropdownMenuItem(text = { Text("Batch rename…") }, modifier = Modifier.testTag("batch-rename"), onClick = {
                        more = false
                        host.dialog = EditDialog.BatchRename(controller.selectedItems())
                    })
                }
                if (only != null && !only.isDirectory && controller.canChecksum()) {
                    DropdownMenuItem(text = { Text("Checksums…") }, modifier = Modifier.testTag("checksums"), onClick = {
                        more = false
                        controller.showChecksums(only)
                    })
                }
                if (state.canCreateArchives) {
                    DropdownMenuItem(text = { Text("Compress…") }, modifier = Modifier.testTag("compress"), onClick = {
                        more = false
                        host.dialog = EditDialog.Compress(controller.selectedItems())
                    })
                }
                if (host.actions.canShare) {
                    DropdownMenuItem(text = { Text("Share") }, onClick = {
                        more = false
                        host.share(controller.selectedItems())
                    })
                }
            }
        }
    }
}

@Composable
private fun Breadcrumbs(folder: OpenFolder, host: ItemHost) {
    val scroll = rememberLazyListState()
    LaunchedEffect(folder.trail) { scroll.scrollToItem(folder.trail.lastIndex) }
    LazyRow(state = scroll, contentPadding = PaddingValues(horizontal = 8.dp)) {
        itemsIndexed(folder.trail) { index, crumb ->
            val current = index == folder.trail.lastIndex
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (index > 0) Text("›", color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { host.controller.jumpTo(index) }, enabled = !current) {
                    Text(crumb.name, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun Items(
    items: List<FileItem>,
    state: AppUiState,
    host: ItemHost,
    listState: LazyListState,
    gridState: LazyGridState,
) {
    val controller = host.controller
    val settings = state.settings
    val selecting = state.selection.isNotEmpty()
    fun activate(item: FileItem) {
        if (selecting) {
            controller.toggleSelected(item)
            return
        }
        if (item.isDirectory) controller.openChild(item) else controller.hitFor(item)?.let(host::open)
    }
    fun details(item: FileItem) {
        controller.hitFor(item)?.let(host::showDetails)
    }
    // Long-press selects where files can be changed, and otherwise opens the details.
    fun longPress(item: FileItem) = if (state.canModify) controller.toggleSelected(item) else details(item)
    val longLabel = if (state.canModify) "Select" else "Details"
    // Short animation when items move after sorting or filtering.
    val moves = tween<androidx.compose.ui.unit.IntOffset>(180)

    if (settings.viewMode == ViewMode.GRID) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(104.dp),
            state = gridState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(8.dp),
        ) {
            items(items, key = { it.ref.key }, contentType = { it.isDirectory }) { item ->
                ItemTile(
                    item, host, settings.showExtensions, settings.showThumbnails,
                    onClick = { activate(item) },
                    onDetails = { details(item) },
                    modifier = Modifier.animateItem(fadeInSpec = null, placementSpec = moves, fadeOutSpec = null),
                    selected = item.ref in state.selection,
                    onLongClick = { longPress(item) },
                    longClickLabel = longLabel,
                )
            }
        }
    } else {
        val compact = settings.viewMode == ViewMode.COMPACT
        LazyColumn(Modifier.fillMaxSize(), state = listState) {
            items(items, key = { it.ref.key }, contentType = { it.isDirectory }) { item ->
                ItemRow(
                    item = item,
                    subtitle = if (compact) null else fileSummary(item, host),
                    host = host,
                    showExtensions = settings.showExtensions,
                    showThumbnails = settings.showThumbnails,
                    compact = compact,
                    onClick = { activate(item) },
                    onDetails = { details(item) },
                    modifier = Modifier.animateItem(fadeInSpec = null, placementSpec = moves, fadeOutSpec = null),
                    selected = item.ref in state.selection,
                    selecting = selecting,
                    onLongClick = { longPress(item) },
                    longClickLabel = longLabel,
                    menuItems = { close -> RowMenu(item, state, host, close) },
                )
            }
        }
    }
}

/** What can be done to one row, without selecting it first. Details is in here too. */
@Composable
private fun RowMenu(item: FileItem, state: AppUiState, host: ItemHost, close: () -> Unit) {
    val controller = host.controller
    DropdownMenuItem(text = { Text("Open") }, onClick = {
        close()
        if (item.isDirectory) controller.openChild(item) else controller.hitFor(item)?.let(host::open)
    })
    if (state.canModify) {
        DropdownMenuItem(text = { Text("Select") }, onClick = {
            close()
            controller.toggleSelected(item)
        })
    }
    DropdownMenuItem(text = { Text("Details") }, onClick = {
        close()
        controller.hitFor(item)?.let(host::showDetails)
    })
    if (state.canModify) {
        DropdownMenuItem(text = { Text("Rename") }, onClick = {
            close()
            host.dialog = EditDialog.Rename(item)
        })
        DropdownMenuItem(text = { Text("Copy") }, onClick = {
            close()
            controller.clearSelection()
            controller.toggleSelected(item)
            controller.copySelection()
        })
        DropdownMenuItem(text = { Text("Cut") }, onClick = {
            close()
            controller.clearSelection()
            controller.toggleSelected(item)
            controller.cutSelection()
        })
        DropdownMenuItem(text = { Text("Delete") }, onClick = {
            close()
            host.dialog = EditDialog.ConfirmDelete(listOf(item))
        })
    }
    if (state.canCreateArchives) {
        DropdownMenuItem(text = { Text("Compress…") }, onClick = {
            close()
            host.dialog = EditDialog.Compress(listOf(item))
        })
    }
    if (!item.isDirectory && host.actions.canShare) {
        DropdownMenuItem(text = { Text("Share") }, onClick = {
            close()
            host.share(listOf(item))
        })
    }
}

@Composable
private fun ViewMenu(settings: AppSettings, host: ItemHost) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconAction(FountainIcons.View, "Change view") { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            ViewMode.entries.forEach { mode ->
                CheckedItem(mode.label, settings.viewMode == mode) {
                    host.controller.updateSettings { it.copy(viewMode = mode) }
                    open = false
                }
            }
        }
    }
}

@Composable
private fun SortMenu(settings: AppSettings, host: ItemHost) {
    var open by remember { mutableStateOf(false) }
    val options = settings.listing
    fun change(value: ListingOptions) = host.controller.updateSettings { it.copy(listing = value) }
    Box {
        IconAction(FountainIcons.Sort, "Sort") { open = true }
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
private fun FolderMenu(folder: OpenFolder, state: AppUiState, host: ItemHost) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconAction(FountainIcons.More, "More options and filters") { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("Refresh") }, onClick = {
                open = false
                host.controller.refreshFolder()
            })
            if (state.canModify) {
                DropdownMenuItem(text = { Text("New folder") }, onClick = {
                    open = false
                    host.dialog = EditDialog.NewFolder
                })
                DropdownMenuItem(text = { Text("New file") }, onClick = {
                    open = false
                    host.dialog = EditDialog.NewFile
                })
                DropdownMenuItem(text = { Text("Select all") }, onClick = {
                    open = false
                    host.controller.selectAll()
                })
            }
            val current = folder.trail.last()
            DropdownMenuItem(text = { Text("Folder details") }, onClick = {
                open = false
                val item = FileItem(current.name, current.ref, true, null, null, current.name.startsWith("."))
                host.showDetails(ScanHit(item, folder.locationId, folder.trail.dropLast(1)))
            })
            HorizontalDivider()
            TypeFilter.entries.filter { it != TypeFilter.FOLDERS }.forEach { filter ->
                CheckedItem(filter.label, folder.filter == filter) {
                    open = false
                    host.controller.setFolderFilter(filter)
                }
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

/** Waits before showing, so that quick folder loads do not flash a spinner. */
@Composable
private fun DelayedSpinner() {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(250)
        visible = true
    }
    if (visible) Centered { CircularProgressIndicator() }
}

@Composable
private fun Centered(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) { content() }
}

@Composable
internal fun Problem(message: String, buttons: @Composable () -> Unit) {
    Centered {
        Column(
            modifier = Modifier.fillMaxWidth(),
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

/** Two folders at once: side by side on wide screens, one above the other on narrow ones. */
@Composable
private fun ColumnScope.SplitPanes(state: AppUiState, host: ItemHost, otherIndex: Int) {
    val controller = host.controller
    val passive = state.copy(selection = emptySet())
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val wide = maxWidth >= 600.dp
        val order = listOf(state.activeTab, otherIndex).sorted()
        @Composable
        fun pane(index: Int, modifier: Modifier) {
            val active = index == state.activeTab
            val tab = state.tabs[index]
            androidx.compose.runtime.key(tab.id) {
                Box(
                    modifier
                        .padding(2.dp)
                        .border(2.dp, if (active) MaterialTheme.colorScheme.primary else Color.Transparent)
                        .testTag(if (active) "pane-active" else "pane-passive"),
                ) {
                    val shown = if (active) state.folder else tab.folder
                    val shownState = if (active) state else passive
                    if (shown == null) LocationList(shownState, host) else FolderView(shown, shownState, host)
                    if (!active) {
                        // A tap on the other pane moves focus to it instead of opening what was tapped.
                        Box(Modifier.matchParentSize().clickable { controller.switchTab(index) })
                    }
                }
            }
        }
        if (wide) {
            Row(Modifier.fillMaxSize()) {
                for (index in order) pane(index, Modifier.weight(1f).fillMaxHeight())
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                for (index in order) pane(index, Modifier.weight(1f).fillMaxWidth())
            }
        }
    }
}

/** Free space of the storage being browsed. Tap it, or pull the list down, to see every storage. */
@Composable
private fun StorageStrip(
    state: AppUiState,
    locationId: String,
    controller: com.fountainpdl.archives.app.AppController,
    expanded: Boolean,
    onExpanded: (Boolean) -> Unit,
) {
    val space = state.storage.locations.firstOrNull { it.id == locationId }?.space
    val hasSpace = space != null && space.totalBytes > 0
    if (!expanded) return
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).testTag("storage-strip")) {
        Column(Modifier.fillMaxWidth().clickable { onExpanded(!expanded) }) {
            if (space != null && hasSpace) {
                androidx.compose.material3.LinearProgressIndicator(progress = { space.usedFraction }, modifier = Modifier.fillMaxWidth())
            }
            Text(
                (if (space != null && hasSpace) {
                    "${com.fountainpdl.archives.core.model.formatByteSize(space.freeBytes)} free of ${com.fountainpdl.archives.core.model.formatByteSize(space.totalBytes)}  ·  "
                } else {
                    ""
                }) + if (expanded) "tap to hide" else "tap for all storage",
                style = MaterialTheme.typography.labelSmall,
            )
        }
        if (expanded) {
            for (location in state.storage.locations) {
                val info = location.space
                Column(
                    Modifier.fillMaxWidth().clickable(enabled = location.root != null) {
                        onExpanded(false)
                        controller.openLocation(location)
                    }.padding(vertical = 6.dp).testTag("storage-row-${location.id}"),
                ) {
                    Text(location.name, style = MaterialTheme.typography.bodyMedium)
                    if (info != null && info.totalBytes > 0) {
                        androidx.compose.material3.LinearProgressIndicator(progress = { info.usedFraction }, modifier = Modifier.fillMaxWidth())
                        Text(
                            "${com.fountainpdl.archives.core.model.formatByteSize(info.freeBytes)} free of ${com.fountainpdl.archives.core.model.formatByteSize(info.totalBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }
        }
    }
}

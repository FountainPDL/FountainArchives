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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fountainpdl.archives.app.AppUiState
import com.fountainpdl.archives.app.ArchiveLevel
import com.fountainpdl.archives.app.ArchiveStatus
import com.fountainpdl.archives.app.PickerFolder
import com.fountainpdl.archives.core.archive.ArchiveNode
import com.fountainpdl.archives.core.model.formatByteSize
import com.fountainpdl.archives.core.storage.FileItem
import com.fountainpdl.archives.core.storage.FileRef

/** What an extract dialog is for. */
private data class PickIntent(val selectedOnly: Boolean)

@Composable
internal fun ArchiveScreen(state: AppUiState, host: ItemHost) {
    val archive = state.archive ?: return
    val level = archive.current
    val controller = host.controller
    var searching by remember(archive.levels.size) { mutableStateOf(false) }
    var pick by remember { mutableStateOf<PickIntent?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize()) {
        if (level.selection.isNotEmpty()) {
            ArchiveSelectionHeader(level, state, host, onDelete = { confirmDelete = true }, onRename = { renaming = it }) { pick = PickIntent(selectedOnly = true) }
        } else {
            ScreenHeader(level.item.name, onBack = controller::archiveBack) {
                if (level.status == ArchiveStatus.Ready) {
                    IconAction(FountainIcons.Search, "Search in archive") {
                        searching = !searching
                        if (!searching) controller.setArchiveFilter("")
                    }
                    ArchiveMenu(level, state, host) { pick = PickIntent(selectedOnly = false) }
                }
            }
        }
        if (archive.busy != null) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(archive.busy, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall)
        }
        when (val status = level.status) {
            ArchiveStatus.Opening -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator()
                    Text("Opening archive…")
                }
            }
            is ArchiveStatus.NeedsPassword -> PasswordPrompt(status.wrong, controller::submitArchivePassword)
            is ArchiveStatus.Failed -> Problem(status.message) {
                Button(onClick = controller::closeArchive) { Text("Close") }
            }
            ArchiveStatus.Ready -> ArchiveContent(level, searching || level.filter.isNotEmpty(), host)
        }
    }

    pick?.let { intent ->
        ExtractTargetDialog(
            host = host,
            onDismiss = { pick = null },
            onChosen = { ref, intoFolder ->
                pick = null
                controller.extract(ref, intoFolder, intent.selectedOnly)
            },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Remove from archive?") },
            text = { Text("${level.selection.size} selected item(s) will be removed from ${level.item.name}. This changes the archive file and cannot be undone.") },
            confirmButton = {
                TextButton(modifier = Modifier.testTag("confirm-archive-delete"), onClick = {
                    confirmDelete = false
                    controller.archiveDeleteSelection()
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
    renaming?.let { path ->
        var name by remember(path) { mutableStateOf(path.substringAfterLast('/')) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rename inside archive") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, modifier = Modifier.testTag("archive-rename")) },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    renaming = null
                    controller.archiveRename(path, name)
                }) { Text("Rename") }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } },
        )
    }
    archive.warning?.let { warning ->
        AlertDialog(
            onDismissRequest = controller::dismissExtractWarning,
            title = { Text("Unusual archive") },
            text = { Text("${warning.message}. Extracting it could fill your storage. Extract anyway?") },
            confirmButton = { TextButton(onClick = controller::confirmExtractWarning) { Text("Extract anyway") } },
            dismissButton = { TextButton(onClick = controller::dismissExtractWarning) { Text("Cancel") } },
        )
    }
}

@Composable
private fun PasswordPrompt(wrong: Boolean, onSubmit: (String) -> Unit) {
    // Held in plain remembered state: it is never saved, and is cleared as soon as it is used.
    var text by remember { mutableStateOf("") }
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("This archive is password protected", style = MaterialTheme.typography.titleMedium)
        if (wrong) {
            Text("That password did not work. Try again.", color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
        }
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            singleLine = true,
            label = { Text("Password") },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp).testTag("archive-password"),
        )
        Button(
            onClick = {
                val entered = text
                text = ""
                onSubmit(entered)
            },
            enabled = text.isNotEmpty(),
            modifier = Modifier.padding(top = 16.dp).testTag("archive-password-ok"),
        ) { Text("Open") }
    }
}

@Composable
private fun ArchiveMenu(level: ArchiveLevel, state: AppUiState, host: ItemHost, onPickAll: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val controller = host.controller
    Box {
        IconAction(FountainIcons.More, "More actions") { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (state.canModify) {
                if (level.parent != null) {
                    DropdownMenuItem(text = { Text("Extract here") }, onClick = {
                        open = false
                        controller.extract(null, intoFolder = true, selectedOnly = false)
                    })
                }
                DropdownMenuItem(text = { Text("Extract to…") }, onClick = {
                    open = false
                    onPickAll()
                })
                DropdownMenuItem(text = { Text("Test integrity") }, onClick = {
                    open = false
                    controller.testArchive()
                })
            }
            if (controller.canEditArchive()) {
                DropdownMenuItem(
                    text = { Text("Add copied files here") },
                    enabled = state.clipboard != null,
                    onClick = {
                        open = false
                        controller.archiveAddFromClipboard()
                    },
                )
            }
            DropdownMenuItem(text = { Text("Select all") }, onClick = {
                open = false
                controller.selectAllInArchive()
            })
        }
    }
}

@Composable
private fun ArchiveSelectionHeader(
    level: ArchiveLevel,
    state: AppUiState,
    host: ItemHost,
    onDelete: () -> Unit,
    onRename: (String) -> Unit,
    onPick: () -> Unit,
) {
    val controller = host.controller
    ScreenHeader("${level.selection.size} selected", onBack = controller::clearArchiveSelection) {
        if (state.canModify) {
            if (level.parent != null) {
                TextButton(onClick = { controller.extract(null, intoFolder = true, selectedOnly = true) }) { Text("Extract here") }
            }
            TextButton(onClick = onPick) { Text("Extract to…") }
        }
        if (controller.canEditArchive()) {
            level.selection.singleOrNull()?.let { only -> TextButton(onClick = { onRename(only) }) { Text("Rename") } }
            TextButton(onClick = onDelete, modifier = Modifier.testTag("archive-delete")) { Text("Remove") }
        }
    }
}

@Composable
private fun ArchiveContent(level: ArchiveLevel, showSearch: Boolean, host: ItemHost) {
    val controller = host.controller
    val tree = level.tree ?: return
    val selecting = level.selection.isNotEmpty()
    val searchActive = level.filter.isNotBlank()
    val nodes = remember(tree, level.dir, level.filter) {
        val raw = if (searchActive) tree.search(level.filter) else tree.children(level.dir)
        raw.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
    }
    Column(Modifier.fillMaxSize()) {
        if (showSearch) {
            OutlinedTextField(
                value = level.filter,
                onValueChange = controller::setArchiveFilter,
                singleLine = true,
                label = { Text("Search in this archive") },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).testTag("archive-search"),
            )
        }
        Text(
            archiveSummary(level),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
        if (!searchActive) InnerBreadcrumbs(level, controller::archiveOpenFolder)
        if (nodes.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(if (searchActive) "Nothing matches" else "This folder is empty", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = 16.dp), modifier = Modifier.fillMaxSize()) {
                items(nodes, key = { it.path }, contentType = { if (it.isDirectory) 0 else 1 }) { node ->
                    ArchiveRow(node, level, host, selecting, searchActive)
                }
            }
        }
    }
}

@Composable
private fun ArchiveRow(node: ArchiveNode, level: ArchiveLevel, host: ItemHost, selecting: Boolean, showPath: Boolean) {
    val controller = host.controller
    val item = remember(node) {
        FileItem(node.name, FileRef.Path("archive:${node.path}"), node.isDirectory, node.size.takeIf { !node.isDirectory }, node.entry?.modifiedMillis, false)
    }
    val subtitle = remember(node, showPath) {
        val parts = mutableListOf<String>()
        if (showPath && node.path.contains('/')) parts.add(node.path.substringBeforeLast('/'))
        if (node.isDirectory) {
            parts.add(if (node.fileCount == 1) "1 file" else "${node.fileCount} files")
            node.size?.takeIf { it > 0 }?.let { parts.add(formatByteSize(it)) }
        } else {
            node.size?.let { parts.add(formatByteSize(it)) }
            node.entry?.modifiedMillis?.let(host.actions::formatDateTime)?.takeIf { it.isNotEmpty() }?.let(parts::add)
            if (node.entry?.encrypted == true) parts.add("encrypted")
            if (node.entry?.isLink == true) parts.add("link, not extracted")
        }
        parts.joinToString("  ·  ")
    }
    ItemRow(
        item = item,
        subtitle = subtitle,
        host = host,
        showExtensions = true,
        showThumbnails = false,
        compact = false,
        onClick = {
            when {
                selecting -> controller.toggleArchiveSelected(node.path)
                node.isDirectory -> controller.archiveOpenFolder(node.path)
                else -> controller.openArchiveEntry(node.path, node.name) { host.actions.openFile(it) }
            }
        },
        onDetails = { controller.toggleArchiveSelected(node.path) },
        selected = node.path in level.selection,
        selecting = selecting,
        onLongClick = { controller.toggleArchiveSelected(node.path) },
        longClickLabel = "Select",
    )
}

private fun archiveSummary(level: ArchiveLevel): String {
    val tree = level.tree ?: return ""
    val parts = mutableListOf<String>()
    level.format?.let { parts.add(it.label) }
    parts.add(if (tree.totalFiles == 1) "1 file" else "${tree.totalFiles} files")
    if (tree.totalBytes > 0) parts.add(formatByteSize(tree.totalBytes))
    if (level.hasEncrypted) parts.add("encrypted")
    return parts.joinToString("  ·  ")
}

@Composable
private fun InnerBreadcrumbs(level: ArchiveLevel, onOpen: (String) -> Unit) {
    val segments = level.dir.split('/').filter { it.isNotEmpty() }
    if (segments.isEmpty()) return
    Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { onOpen("") }) { Text("Top") }
        var path = ""
        segments.forEach { segment ->
            path = if (path.isEmpty()) segment else "$path/$segment"
            val target = path
            Text("›", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                segment,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable { onOpen(target) }.padding(horizontal = 8.dp, vertical = 12.dp),
            )
        }
    }
}

/** A small in-app folder chooser for "Extract to…". */
@Composable
private fun ExtractTargetDialog(host: ItemHost, onDismiss: () -> Unit, onChosen: (FileRef, Boolean) -> Unit) {
    val controller = host.controller
    var trail by remember { mutableStateOf(listOf<PickerFolder>()) }
    var folders by remember { mutableStateOf<List<PickerFolder>?>(null) }
    var intoFolder by remember { mutableStateOf(true) }
    val current = trail.lastOrNull()
    LaunchedEffect(current?.ref) {
        folders = null
        folders = controller.pickerFolders(current?.ref)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Extract to") },
        text = {
            Column {
                Text(
                    if (trail.isEmpty()) "Choose a location" else trail.joinToString(" › ") { it.name },
                    style = MaterialTheme.typography.bodySmall,
                )
                Box(Modifier.heightIn(min = 120.dp, max = 280.dp).fillMaxWidth()) {
                    val list = folders
                    when {
                        list == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                        list.isEmpty() -> Text("No folders here", Modifier.align(Alignment.Center))
                        else -> LazyColumn {
                            items(list, key = { it.ref.key }) { folder ->
                                Text(
                                    folder.name,
                                    modifier = Modifier.fillMaxWidth().clickable { trail = trail + folder }.padding(vertical = 12.dp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = intoFolder, onCheckedChange = { intoFolder = it })
                    Text("Put the files in a new folder")
                }
                if (trail.isNotEmpty()) TextButton(onClick = { trail = trail.dropLast(1) }) { Text("Up") }
            }
        },
        confirmButton = {
            TextButton(onClick = { current?.let { onChosen(it.ref, intoFolder) } }, enabled = current != null) { Text("Extract here") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

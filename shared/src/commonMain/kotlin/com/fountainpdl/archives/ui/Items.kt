package com.fountainpdl.archives.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fountainpdl.archives.app.AppController
import com.fountainpdl.archives.app.AppUiState
import com.fountainpdl.archives.app.Destination
import com.fountainpdl.archives.core.model.FileCategory
import com.fountainpdl.archives.core.model.formatByteSize
import com.fountainpdl.archives.core.storage.FileItem
import com.fountainpdl.archives.core.storage.FileRef
import com.fountainpdl.archives.core.storage.FolderStats
import com.fountainpdl.archives.core.storage.ScanHit
import com.fountainpdl.archives.core.storage.extensionOf

/** Shared behaviour for anything that lists files. */
@Stable
internal class ItemHost(
    val controller: AppController,
    val actions: PlatformActions,
    val thumbnailCache: ThumbnailCache?,
) {
    /** The item whose details are open. */
    var details by mutableStateOf<ScanHit?>(null)
        private set
    var message by mutableStateOf<String?>(null)

    /** The editing dialog that is open, if any. */
    var dialog by mutableStateOf<EditDialog?>(null)

    fun share(items: List<FileItem>) {
        actions.share(items)?.let { controller.showNotice(it) }
    }

    fun showDetails(hit: ScanHit) {
        controller.cancelFolderSize()
        details = hit
    }

    fun closeDetails() {
        controller.cancelFolderSize()
        details = null
    }

    fun open(hit: ScanHit) {
        if (controller.isArchive(hit.item)) {
            controller.recordOpened(hit)
            controller.openArchive(hit.item, hit.parentTrail.lastOrNull()?.ref)
            return
        }
        val parent = hit.parentTrail.lastOrNull()?.ref
        if (controller.state.value.settings.openInApp && controller.openInViewer(hit.item, parent, controller.currentFolderItems(), canShowImages = actions.thumbnails != null, canEmbed = actions.embedded?.supports(hit.item) == true)) {
            controller.recordOpened(hit)
            return
        }
        val problem = actions.openFile(hit.item)
        if (problem == null) controller.recordOpened(hit) else message = problem
    }
}

internal sealed interface EditDialog {
    data class Rename(val item: FileItem) : EditDialog

    data object NewFolder : EditDialog

    data object NewFile : EditDialog

    data class Compress(val items: List<FileItem>) : EditDialog

    data class BatchRename(val items: List<FileItem>) : EditDialog

    data class ConfirmDelete(val items: List<FileItem>) : EditDialog

    data class Results(val jobId: Long) : EditDialog
}

private val THUMBNAIL_BUCKET_PX = 192

@Composable
internal fun FileIcon(item: FileItem, size: Dp, host: ItemHost, showThumbnails: Boolean) {
    val cache = host.thumbnailCache
    // App icons on app-named folders do not depend on the thumbnails setting.
    val image = if ((showThumbnails || item.isDirectory) && cache != null && cache.supports(item)) {
        val pixels = with(LocalDensity.current) { size.roundToPx() }
        // Two sizes only, so that views can share cached previews.
        val bucket = if (pixels <= THUMBNAIL_BUCKET_PX) THUMBNAIL_BUCKET_PX else THUMBNAIL_BUCKET_PX * 2
        rememberThumbnail(cache, item, bucket)
    } else {
        null
    }
    val description = if (item.isDirectory) "Folder" else FileCategory.fromFileName(item.name).label
    if (image != null) {
        Image(
            bitmap = image,
            contentDescription = description,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(size).clip(RoundedCornerShape(8.dp)),
        )
    } else {
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = iconFor(item),
                contentDescription = description,
                tint = if (item.isDirectory) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(size * 0.8f),
            )
        }
    }
}

internal fun displayName(item: FileItem, showExtensions: Boolean): String {
    val extension = extensionOf(item)
    return if (showExtensions || extension.isEmpty()) item.name else item.name.dropLast(extension.length + 1)
}

@Composable
internal fun fileSummary(item: FileItem, host: ItemHost): String = remember(item) {
    listOfNotNull(
        if (item.isDirectory) "Folder" else item.sizeBytes?.let(::formatByteSize),
        item.modifiedMillis?.let(host.actions::formatDateTime)?.takeIf { it.isNotEmpty() },
    ).joinToString("  ·  ")
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ItemRow(
    item: FileItem,
    subtitle: String?,
    host: ItemHost,
    showExtensions: Boolean,
    showThumbnails: Boolean,
    compact: Boolean,
    onClick: () -> Unit,
    onDetails: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    selecting: Boolean = false,
    onLongClick: () -> Unit = onDetails,
    longClickLabel: String = "Details",
    menuItems: (@Composable (close: () -> Unit) -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick, onLongClickLabel = longClickLabel)
            .heightIn(min = if (compact) 48.dp else 64.dp)
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FileIcon(item, if (compact) 28.dp else 42.dp, host, showThumbnails)
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(displayName(item, showExtensions), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrEmpty()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (selecting) {
            Checkbox(checked = selected, onCheckedChange = null, modifier = Modifier.padding(end = 16.dp))
        } else {
            var open by remember { mutableStateOf(false) }
            Box {
                IconAction(FountainIcons.More, "Actions for ${item.name}") { open = true }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    if (menuItems != null) {
                        menuItems { open = false }
                    } else {
                        DropdownMenuItem(text = { Text("Details") }, onClick = {
                            open = false
                            onDetails()
                        })
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ItemTile(
    item: FileItem,
    host: ItemHost,
    showExtensions: Boolean,
    showThumbnails: Boolean,
    onClick: () -> Unit,
    onDetails: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onLongClick: () -> Unit = onDetails,
    longClickLabel: String = "Details",
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick, onLongClickLabel = longClickLabel)
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        FileIcon(item, 80.dp, host, showThumbnails)
        Text(
            (if (selected) "✓ " else "") + displayName(item, showExtensions),
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
            maxLines = 2,
            minLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A row for an item shown outside its folder: search results, categories and saved items. */
@Composable
internal fun HitRow(hit: ScanHit, state: AppUiState, host: ItemHost, modifier: Modifier = Modifier) {
    val place = remember(hit) { hit.parentTrail.joinToString(" › ") { it.name } }
    val summary = fileSummary(hit.item, host)
    ItemRow(
        item = hit.item,
        subtitle = listOf(summary, place).filter { it.isNotEmpty() }.joinToString("  ·  "),
        host = host,
        showExtensions = state.settings.showExtensions,
        showThumbnails = state.settings.showThumbnails,
        compact = false,
        onClick = {
            if (state.destination == Destination.SEARCH) host.controller.rememberSearch()
            if (hit.item.isDirectory) host.controller.openFolderHit(hit) else host.open(hit)
        },
        onDetails = { host.showDetails(hit) },
        modifier = modifier,
    )
}

@Composable
internal fun ItemDialogs(state: AppUiState, host: ItemHost) {
    host.details?.let { DetailsDialog(it, state, host) }
    EditDialogs(state, host)
    host.message?.let { message ->
        AlertDialog(
            onDismissRequest = { host.message = null },
            title = { Text("Could not open") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { host.message = null }) { Text("Close") } },
        )
    }
}

@Composable
private fun DetailsDialog(hit: ScanHit, state: AppUiState, host: ItemHost) {
    val item = hit.item
    val location = when (val ref = item.ref) {
        is FileRef.Path -> ref.path
        // Document URIs are not paths, so the folder trail is shown instead.
        is FileRef.Document -> hit.parentTrail.joinToString(" › ") { it.name }
    }
    val rows = listOfNotNull(
        "Type" to if (item.isDirectory) "Folder" else item.mimeType ?: FileCategory.fromFileName(item.name).label,
        extensionOf(item).takeIf { it.isNotEmpty() }?.let { "Extension" to it },
        item.sizeBytes?.let { "Size" to "${formatByteSize(it)} ($it bytes)" },
        item.modifiedMillis?.let { "Modified" to host.actions.formatDateTime(it) },
        "Location" to location,
        if (item.isHidden) "Hidden" to "Yes" else null,
        if (item.isLink) "Link" to "This is a symbolic link" else null,
    )
    val favorite = state.library.isFavorite(item.ref)
    // The root of a location is not an item that can be saved.
    val canFavorite = hit.parentTrail.isNotEmpty()

    AlertDialog(
        onDismissRequest = host::closeDetails,
        title = { Text(item.name) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                rows.forEach { (label, value) ->
                    Column {
                        SupportingText(label)
                        Text(value)
                    }
                }
                if (item.isDirectory) FolderSize(hit, state, host)
                if (!item.isDirectory) {
                    OutlinedButton(onClick = {
                        host.closeDetails()
                        host.open(hit)
                    }) { Text("Open with another app") }
                }
                if (canFavorite) {
                    OutlinedButton(onClick = { host.controller.toggleFavorite(hit) }) {
                        Text(if (favorite) "Remove from favourites" else "Add to favourites")
                    }
                }
                if (canFavorite && state.destination != Destination.BROWSE) {
                    OutlinedButton(onClick = {
                        host.closeDetails()
                        host.controller.openContainingFolder(hit)
                    }) { Text("Show in folder") }
                }
            }
        },
        confirmButton = { TextButton(onClick = host::closeDetails) { Text("Close") } },
    )
}

@Composable
private fun FolderSize(hit: ScanHit, state: AppUiState, host: ItemHost) {
    val size = state.folderSize?.takeIf { it.folder == hit.item.ref }
    if (size == null) {
        OutlinedButton(onClick = { host.controller.calculateSize(hit) }) { Text("Calculate size") }
        return
    }
    val stats = size.stats
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SupportingText(if (stats.running) "Size so far" else "Size")
        Text(sizeText(stats))
        SupportingText("Files: ${stats.files}, folders: ${stats.folders}")
        if (stats.running) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            TextButton(onClick = host.controller::cancelFolderSize) { Text("Stop calculating") }
        } else if (!stats.isExact) {
            SupportingText("This is a minimum. Some items could not be read or measured.")
        }
    }
}

private fun sizeText(stats: FolderStats): String =
    (if (!stats.running && !stats.isExact) "At least " else "") + formatByteSize(stats.bytes)

package com.fountainpdl.archives.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fountainpdl.archives.core.model.FileCategory
import com.fountainpdl.archives.core.model.formatByteSize
import com.fountainpdl.archives.core.storage.FileItem
import com.fountainpdl.archives.core.storage.LocationKind
import com.fountainpdl.archives.core.storage.SpaceInfo
import com.fountainpdl.archives.core.storage.StorageLocation
import com.fountainpdl.archives.core.storage.TypeFilter

internal fun iconFor(item: FileItem): ImageVector {
    if (item.isDirectory) return FountainIcons.Folder
    return when (FileCategory.fromFileName(item.name)) {
        FileCategory.IMAGE -> FountainIcons.Image
        FileCategory.VIDEO -> FountainIcons.Video
        FileCategory.AUDIO -> FountainIcons.Audio
        FileCategory.DOCUMENT -> FountainIcons.Document
        FileCategory.APP_PACKAGE -> FountainIcons.AppPackage
        FileCategory.ARCHIVE -> FountainIcons.Archive
        FileCategory.OTHER -> FountainIcons.File
    }
}

internal fun iconFor(type: TypeFilter): ImageVector = when (type) {
    TypeFilter.IMAGES -> FountainIcons.Image
    TypeFilter.VIDEOS -> FountainIcons.Video
    TypeFilter.AUDIO -> FountainIcons.Audio
    TypeFilter.DOCUMENTS -> FountainIcons.Document
    TypeFilter.ARCHIVES -> FountainIcons.Archive
    TypeFilter.APPS -> FountainIcons.AppPackage
    TypeFilter.FOLDERS -> FountainIcons.Folder
    TypeFilter.ALL, TypeFilter.OTHER -> FountainIcons.File
}

internal fun iconFor(location: StorageLocation): ImageVector = when (location.kind) {
    LocationKind.INTERNAL, LocationKind.REMOVABLE, LocationKind.FILE_SYSTEM -> FountainIcons.Drive
    LocationKind.HOME -> FountainIcons.Home
    LocationKind.APP_PRIVATE -> FountainIcons.AppPackage
    LocationKind.USER_FOLDER -> FountainIcons.Folder
}

internal fun spaceText(space: SpaceInfo): String =
    "${formatByteSize(space.usedBytes)} used of ${formatByteSize(space.totalBytes)}, " +
        "${formatByteSize(space.freeBytes.coerceAtLeast(0))} free"

@Composable
internal fun ScreenHeader(
    title: String,
    onBack: (() -> Unit)? = null,
    onTitleClick: (() -> Unit)? = null,
    titleSuffix: String? = null,
    actions: @Composable () -> Unit = {},
) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconAction(FountainIcons.Back, "Back", onClick = onBack)
        } else {
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = title + if (titleSuffix != null) "  $titleSuffix" else "",
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(start = 4.dp).semantics { heading() }
                .let { if (onTitleClick != null) it.clickable(onClick = onTitleClick).testTag("header-title") else it },
        )
        actions()
    }
}

@Composable
internal fun IconAction(icon: ImageVector, description: String, enabled: Boolean = true, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(imageVector = icon, contentDescription = description)
    }
}

@Composable
internal fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 8.dp).semantics { heading() },
    )
}

@Composable
internal fun SectionCard(title: String, content: @Composable () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionTitle(title)
            content()
        }
    }
}

@Composable
internal fun LocationCard(
    location: StorageLocation,
    onOpen: () -> Unit,
    onRequestAccess: () -> Unit,
    onForget: (() -> Unit)? = null,
) {
    val accessible = location.root != null
    Card(
        modifier = Modifier.fillMaxWidth().clickable(
            onClickLabel = if (accessible) "Open" else "Allow access",
            onClick = if (accessible) onOpen else onRequestAccess,
        ),
    ) {
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = iconFor(location),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(32.dp),
            )
            Column(
                modifier = Modifier.weight(1f).padding(start = 16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(location.name, style = MaterialTheme.typography.titleSmall)
                location.space?.let { space ->
                    LinearProgressIndicator(
                        progress = { space.usedFraction },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    SupportingText(spaceText(space))
                }
                location.description?.let { SupportingText(it) }
                if (!accessible) SupportingText("Access not allowed yet. Tap to allow.")
            }
            if (onForget != null) {
                IconAction(FountainIcons.Remove, "Forget ${location.name}", onClick = onForget)
            }
        }
    }
}

@Composable
internal fun SupportingText(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AccessButtons(actions: PlatformActions, showFullAccess: Boolean) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showFullAccess) {
            Button(onClick = actions::requestFullAccess) { Text("Allow file access") }
        }
        if (actions.canAddFolders) {
            OutlinedButton(onClick = actions::addFolder) { Text("Add a folder") }
            for (shortcut in actions.appStorageShortcuts) {
                OutlinedButton(onClick = { actions.addAppStorage(shortcut) }, modifier = Modifier.testTag("app-storage-${shortcut.id}")) { Text(shortcut.label) }
            }
        }
    }
}

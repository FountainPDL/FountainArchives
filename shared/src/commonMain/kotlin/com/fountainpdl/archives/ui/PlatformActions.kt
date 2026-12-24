package com.fountainpdl.archives.ui

import com.fountainpdl.archives.core.storage.FileItem
import com.fountainpdl.archives.core.storage.StorageLocation

/** Things only the host platform can do. */
interface PlatformActions {
    /** True when the platform has a system folder picker that grants access (Android SAF). */
    val canAddFolders: Boolean

    /** Null when the platform cannot draw previews. */
    val thumbnails: ThumbnailSource?

    /** PDF pages and audio/video, drawn by the platform. Null when the platform has none. */
    val embedded: EmbeddedViewers? get() = null

    fun addFolder()

    /** Apps whose files can be added with one tap, such as Termux. Empty when none are installed. */
    val appStorageShortcuts: List<AppStorageShortcut> get() = emptyList()

    fun addAppStorage(shortcut: AppStorageShortcut) {}

    /** Withdraws the app's access to an added folder. No files are changed. */
    fun forgetFolder(location: StorageLocation)

    fun requestFullAccess()

    /** Hands a file to another app. Returns null on success, or why it could not be opened. */
    fun openFile(item: FileItem): String?

    /** True when files can be handed to other apps with a share sheet. */
    val canShare: Boolean

    /** Shares files with another app. Returns null on success, or why it could not be done. */
    fun share(items: List<FileItem>): String?

    fun formatDateTime(millis: Long): String
}

/** Viewers that only the platform can provide. */
interface EmbeddedViewers {
    fun supports(item: FileItem): Boolean

    /** Fills the space it is given with the file's content, and stops playing when it leaves the screen. */
    @androidx.compose.runtime.Composable
    fun Content(item: FileItem, modifier: androidx.compose.ui.Modifier)
}

/** A button that opens the folder picker already pointed at another app's files. */
data class AppStorageShortcut(val id: String, val label: String)

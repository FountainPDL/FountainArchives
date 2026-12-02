package com.fountainpdl.archives.ui

import com.fountainpdl.archives.core.storage.FileItem
import com.fountainpdl.archives.core.storage.StorageLocation

/** Things only the host platform can do. */
interface PlatformActions {
    /** True when the platform has a system folder picker that grants access (Android SAF). */
    val canAddFolders: Boolean

    /** Null when the platform cannot draw previews. */
    val thumbnails: ThumbnailSource?

    fun addFolder()

    /** Withdraws the app's access to an added folder. No files are changed. */
    fun forgetFolder(location: StorageLocation)

    fun requestFullAccess()

    /** Hands a file to another app. Returns null on success, or why it could not be opened. */
    fun openFile(item: FileItem): String?

    fun formatDateTime(millis: Long): String
}

package com.fountainpdl.archives.ui

import com.fountainpdl.archives.core.storage.StorageLocation

/** Things only the host platform can do. */
interface PlatformActions {
    /** True when the platform has a system folder picker that grants access (Android SAF). */
    val canAddFolders: Boolean

    fun addFolder()

    /** Withdraws the app's access to an added folder. No files are changed. */
    fun forgetFolder(location: StorageLocation)

    fun requestFullAccess()

    fun formatDateTime(millis: Long): String
}

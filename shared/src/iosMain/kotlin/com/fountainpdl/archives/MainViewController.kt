package com.fountainpdl.archives

import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.window.ComposeUIViewController
import com.fountainpdl.archives.app.AppController
import com.fountainpdl.archives.core.library.Library
import com.fountainpdl.archives.core.library.LibraryStore
import com.fountainpdl.archives.core.storage.FileItem
import com.fountainpdl.archives.core.model.PlatformInfo
import com.fountainpdl.archives.core.model.PlatformKind
import com.fountainpdl.archives.core.settings.AppSettings
import com.fountainpdl.archives.core.settings.SettingsStore
import com.fountainpdl.archives.core.storage.FileRef
import com.fountainpdl.archives.core.storage.ListResult
import com.fountainpdl.archives.core.storage.StorageGateway
import com.fountainpdl.archives.core.storage.StorageLocation
import com.fountainpdl.archives.core.storage.StorageSnapshot
import com.fountainpdl.archives.ui.FountainApp
import com.fountainpdl.archives.ui.PlatformActions
import com.fountainpdl.archives.ui.ThumbnailSource
import platform.UIKit.UIDevice
import platform.UIKit.UIViewController

/**
 * Entry point for a future Xcode host app. No Xcode project is included yet, and iOS
 * storage access is not implemented: no locations are listed and settings are not saved.
 */
fun mainViewController(versionName: String): UIViewController = ComposeUIViewController {
    val scope = rememberCoroutineScope()
    val controller = remember { AppController(NoStorage, SessionSettings(), SessionLibrary(), scope) }
    FountainApp(
        controller = controller,
        actions = NoActions,
        platform = PlatformInfo(
            kind = PlatformKind.IOS,
            osDescription = "${UIDevice.currentDevice.systemName} ${UIDevice.currentDevice.systemVersion}",
        ),
        versionName = versionName,
    )
}

private object NoStorage : StorageGateway {
    override suspend fun snapshot() = StorageSnapshot()

    override suspend fun list(folder: FileRef): ListResult = ListResult.Failed("Not available on iOS yet")
}

private class SessionSettings : SettingsStore {
    private var settings = AppSettings()

    override fun load() = settings

    override fun save(settings: AppSettings) {
        this.settings = settings
    }
}

private class SessionLibrary : LibraryStore {
    private var library = Library()

    override fun load() = library

    override fun save(library: Library) {
        this.library = library
    }
}

private object NoActions : PlatformActions {
    override val canAddFolders = false

    override val thumbnails: ThumbnailSource? = null

    override fun openFile(item: FileItem) = "Opening files is not available on iOS yet"

    override val canShare = false

    override fun share(items: List<FileItem>) = "Sharing is not available on iOS yet"

    override fun addFolder() = Unit

    override fun forgetFolder(location: StorageLocation) = Unit

    override fun requestFullAccess() = Unit

    override fun formatDateTime(millis: Long) = ""
}

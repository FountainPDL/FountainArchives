package com.fountainpdl.archives

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.fountainpdl.archives.app.AppController
import com.fountainpdl.archives.platform.AndroidFileBackend
import com.fountainpdl.archives.platform.AndroidLocalCopy
import com.fountainpdl.archives.platform.JvmArchiveService
import com.fountainpdl.archives.platform.AndroidStorageGateway
import com.fountainpdl.archives.platform.PreferencesLibraryStore
import com.fountainpdl.archives.platform.PreferencesSettingsStore

/** Keeps navigation and browsing state across rotation and other activity restarts. */
class AppViewModel(application: Application) : AndroidViewModel(application) {
    // Anything left in the archive cache by an earlier run is removed first.
    private val archiveService = JvmArchiveService(
        cacheDir = java.io.File(application.cacheDir, "archives"),
        localCopy = AndroidLocalCopy(application),
    ).also { it.clearCache() }

    val controller = AppController(
        storage = AndroidStorageGateway(application),
        settingsStore = PreferencesSettingsStore(application),
        libraryStore = PreferencesLibraryStore(application),
        scope = viewModelScope,
        backend = AndroidFileBackend(application),
        archives = archiveService,
        ioDispatcher = kotlinx.coroutines.Dispatchers.IO,
    )
}

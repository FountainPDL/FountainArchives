package com.fountainpdl.archives.app

import com.fountainpdl.archives.core.settings.AppSettings
import com.fountainpdl.archives.core.settings.SettingsStore
import com.fountainpdl.archives.core.storage.Crumb
import com.fountainpdl.archives.core.storage.FileItem
import com.fountainpdl.archives.core.storage.FolderShortcut
import com.fountainpdl.archives.core.storage.ListResult
import com.fountainpdl.archives.core.storage.StorageGateway
import com.fountainpdl.archives.core.storage.StorageLocation
import com.fountainpdl.archives.core.storage.StorageSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class Destination(val label: String) { HOME("Home"), BROWSE("Browse"), SETTINGS("Settings") }

sealed interface Listing {
    data object Loading : Listing

    data class Done(val result: ListResult) : Listing
}

/** An open folder. [trail] is never empty and ends with the folder being shown. */
data class OpenFolder(
    val locationId: String,
    val trail: List<Crumb>,
    val listing: Listing,
    /** Distinguishes load requests so a slow, outdated one cannot replace newer results. */
    val request: Long,
)

data class AppUiState(
    val destination: Destination = Destination.HOME,
    val settings: AppSettings = AppSettings(),
    val storage: StorageSnapshot = StorageSnapshot(),
    val storageLoading: Boolean = true,
    val storageError: String? = null,
    /** Null while the Browse tab shows the list of locations. */
    val folder: OpenFolder? = null,
) {
    val canGoBack: Boolean get() = destination != Destination.HOME
}

/**
 * Holds navigation, settings and browsing state. Call its functions from one thread
 * (the UI thread); [state] may be observed from anywhere.
 */
class AppController(
    private val storage: StorageGateway,
    private val settingsStore: SettingsStore,
    private val scope: CoroutineScope,
) {
    private val mutableState = MutableStateFlow(AppUiState(settings = settingsStore.load()))
    val state: StateFlow<AppUiState> = mutableState.asStateFlow()

    private var storageJob: Job? = null
    private var listingJob: Job? = null
    private var requestCounter = 0L

    init {
        reloadStorage()
    }

    fun navigate(destination: Destination) {
        // Tapping Browse while already there returns to the list of locations.
        if (destination == Destination.BROWSE && state.value.destination == Destination.BROWSE) {
            closeFolder()
        }
        mutableState.update { it.copy(destination = destination) }
    }

    /** Goes up one level. Returns false when there is nowhere left to go. */
    fun back(): Boolean {
        val current = state.value
        val folder = current.folder
        return when {
            current.destination == Destination.BROWSE && folder != null -> {
                if (folder.trail.size > 1) show(folder.locationId, folder.trail.dropLast(1)) else closeFolder()
                true
            }
            current.destination != Destination.HOME -> {
                mutableState.update { it.copy(destination = Destination.HOME) }
                true
            }
            else -> false
        }
    }

    fun openLocation(location: StorageLocation) {
        val root = location.root ?: return
        mutableState.update { it.copy(destination = Destination.BROWSE) }
        show(location.id, listOf(Crumb(location.name, root)))
    }

    fun openShortcut(shortcut: FolderShortcut) {
        mutableState.update { it.copy(destination = Destination.BROWSE) }
        show(shortcut.locationId, shortcut.trail)
    }

    fun openChild(item: FileItem) {
        val folder = state.value.folder ?: return
        if (item.isDirectory) show(folder.locationId, folder.trail + Crumb(item.name, item.ref))
    }

    fun jumpTo(index: Int) {
        val folder = state.value.folder ?: return
        if (index in 0 until folder.trail.lastIndex) show(folder.locationId, folder.trail.take(index + 1))
    }

    fun refreshFolder() {
        val folder = state.value.folder ?: return
        show(folder.locationId, folder.trail)
    }

    fun closeFolder() {
        listingJob?.cancel()
        mutableState.update { it.copy(folder = null) }
    }

    fun updateSettings(change: (AppSettings) -> AppSettings) {
        val updated = change(state.value.settings)
        mutableState.update { it.copy(settings = updated) }
        settingsStore.save(updated)
    }

    /** Re-reads locations and permissions, for example after returning from system settings. */
    fun reloadStorage() {
        storageJob?.cancel()
        mutableState.update { it.copy(storageLoading = true) }
        storageJob = scope.launch {
            try {
                val snapshot = storage.snapshot()
                mutableState.update { it.copy(storage = snapshot, storageLoading = false, storageError = null) }
                // Leave a folder whose location was removed or whose access was withdrawn.
                val open = state.value.folder
                if (open != null && snapshot.locations.none { it.id == open.locationId && it.root != null }) {
                    closeFolder()
                } else if (open?.listing == Listing.Done(ListResult.PermissionDenied)) {
                    // Permission may have been granted while the app was in the background.
                    refreshFolder()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableState.update {
                    it.copy(storageLoading = false, storageError = error.message ?: "Storage could not be read")
                }
            }
        }
    }

    private fun show(locationId: String, trail: List<Crumb>) {
        listingJob?.cancel()
        val request = ++requestCounter
        mutableState.update { it.copy(folder = OpenFolder(locationId, trail, Listing.Loading, request)) }
        listingJob = scope.launch {
            val result = try {
                storage.list(trail.last().ref)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                ListResult.Failed(error.message ?: "This folder could not be read")
            }
            mutableState.update { current ->
                val folder = current.folder
                if (folder?.request == request) {
                    current.copy(folder = folder.copy(listing = Listing.Done(result)))
                } else {
                    current
                }
            }
        }
    }
}

package com.fountainpdl.archives.app

import com.fountainpdl.archives.core.library.Library
import com.fountainpdl.archives.core.operations.OperationJob
import com.fountainpdl.archives.core.operations.OperationKind
import com.fountainpdl.archives.core.settings.AppSettings
import com.fountainpdl.archives.core.storage.Crumb
import com.fountainpdl.archives.core.storage.FileItem
import com.fountainpdl.archives.core.storage.FileRef
import com.fountainpdl.archives.core.storage.FolderStats
import com.fountainpdl.archives.core.storage.ListResult
import com.fountainpdl.archives.core.storage.ScanProgress
import com.fountainpdl.archives.core.storage.ScanRoot
import com.fountainpdl.archives.core.storage.SearchQuery
import com.fountainpdl.archives.core.storage.StorageSnapshot
import com.fountainpdl.archives.core.storage.TypeFilter

enum class Destination(val label: String) {
    HOME("Home"),
    BROWSE("Browse"),
    SEARCH("Search"),
    SETTINGS("Settings"),
}

/** A screen opened on top of Home. */
sealed interface HomePage {
    data class Category(val type: TypeFilter) : HomePage

    data object Favorites : HomePage

    data object Recent : HomePage
}

sealed interface Listing {
    data object Loading : Listing

    /** [visible] is [result] filtered and sorted, prepared away from the interface thread. */
    data class Done(val result: ListResult, val visible: List<FileItem> = emptyList()) : Listing
}

/** An open folder. [trail] is never empty and ends with the folder being shown. */
data class OpenFolder(
    val locationId: String,
    val trail: List<Crumb>,
    val listing: Listing,
    /** Distinguishes load requests so a slow, outdated one cannot replace newer results. */
    val request: Long,
    val filter: TypeFilter = TypeFilter.ALL,
    /** Where Back returns from the folder this visit started in, if not the location list. */
    val returnTo: Destination? = null,
    val entryDepth: Int = 1,
)

data class SearchState(
    val query: SearchQuery = SearchQuery(),
    /** Null searches every location the app has access to. */
    val scope: ScanRoot? = null,
    /** Null when no search has run for the current query. */
    val results: ScanProgress? = null,
)

/** Items waiting to be pasted. [kind] is COPY or MOVE (cut). */
data class Clipboard(val kind: OperationKind, val items: List<FileItem>, val sourceParent: FileRef)

data class SizeState(val folder: FileRef, val stats: FolderStats)

data class AppUiState(
    val destination: Destination = Destination.HOME,
    val settings: AppSettings = AppSettings(),
    val library: Library = Library(),
    val storage: StorageSnapshot = StorageSnapshot(),
    val storageLoading: Boolean = true,
    val storageError: String? = null,
    /** Null while the Browse tab shows the list of locations. */
    val folder: OpenFolder? = null,
    val page: HomePage? = null,
    val categoryResults: ScanProgress? = null,
    val search: SearchState = SearchState(),
    val folderSize: SizeState? = null,
    /** False on platforms that cannot change files, which hides every editing action. */
    val canModify: Boolean = false,
    /** Selected items in the open folder. */
    val selection: Set<FileRef> = emptySet(),
    val clipboard: Clipboard? = null,
    val jobs: List<OperationJob> = emptyList(),
    /** A short message about something that could not be done. */
    val notice: String? = null,
) {
    val canGoBack: Boolean get() = destination != Destination.HOME || page != null || selection.isNotEmpty()
}

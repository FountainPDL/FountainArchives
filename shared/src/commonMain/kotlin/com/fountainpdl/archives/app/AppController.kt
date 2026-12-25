package com.fountainpdl.archives.app

import com.fountainpdl.archives.core.library.Library
import com.fountainpdl.archives.core.library.LibraryStore
import com.fountainpdl.archives.core.library.SavedEntry
import com.fountainpdl.archives.core.archive.ArchiveFormat
import com.fountainpdl.archives.core.archive.ArchiveOpen
import com.fountainpdl.archives.core.archive.ArchiveService
import com.fountainpdl.archives.core.archive.ArchiveTree
import com.fountainpdl.archives.core.archive.CacheResult
import com.fountainpdl.archives.core.archive.ExtractionLimits
import com.fountainpdl.archives.core.archive.Secret
import com.fountainpdl.archives.core.operations.ConflictDecision
import com.fountainpdl.archives.core.operations.CreateEngine
import com.fountainpdl.archives.core.operations.ExtractEngine
import com.fountainpdl.archives.core.archive.ArchiveCreator
import kotlin.time.TimeSource
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.isActive
import kotlinx.coroutines.currentCoroutineContext
import com.fountainpdl.archives.core.operations.RenameRules
import com.fountainpdl.archives.core.operations.RenamePlan
import com.fountainpdl.archives.core.operations.BatchRename
import com.fountainpdl.archives.core.operations.HashAlgorithm
import com.fountainpdl.archives.core.operations.Checksums
import com.fountainpdl.archives.core.viewer.DocFormat
import com.fountainpdl.archives.core.viewer.Documents
import com.fountainpdl.archives.core.viewer.ViewerRouting
import com.fountainpdl.archives.core.viewer.ViewerKind
import com.fountainpdl.archives.core.viewer.LineEnding
import com.fountainpdl.archives.core.viewer.TextCodec
import com.fountainpdl.archives.core.viewer.Language
import com.fountainpdl.archives.core.viewer.LanguageDetector
import com.fountainpdl.archives.core.archive.ArchiveEditor
import com.fountainpdl.archives.core.archive.CompressionSpec
import com.fountainpdl.archives.core.archive.CompressionLevel
import com.fountainpdl.archives.core.operations.ExtractionSpec
import com.fountainpdl.archives.core.operations.FileBackend
import com.fountainpdl.archives.core.operations.FileOpException
import com.fountainpdl.archives.core.operations.NameRules
import com.fountainpdl.archives.core.operations.OperationEngine
import com.fountainpdl.archives.core.operations.OperationJob
import com.fountainpdl.archives.core.operations.OperationKind
import com.fountainpdl.archives.core.operations.OperationQueue
import com.fountainpdl.archives.core.operations.OperationRequest
import com.fountainpdl.archives.core.settings.AppSettings
import com.fountainpdl.archives.core.settings.SettingsStore
import com.fountainpdl.archives.core.storage.Crumb
import com.fountainpdl.archives.core.storage.FileItem
import com.fountainpdl.archives.core.storage.FileRef
import com.fountainpdl.archives.core.storage.FolderShortcut
import com.fountainpdl.archives.core.storage.FolderStats
import com.fountainpdl.archives.core.storage.ListResult
import com.fountainpdl.archives.core.storage.ListingOptions
import com.fountainpdl.archives.core.storage.LocationKind
import com.fountainpdl.archives.core.storage.ScanHit
import com.fountainpdl.archives.core.storage.ScanProgress
import com.fountainpdl.archives.core.storage.ScanRoot
import com.fountainpdl.archives.core.storage.SearchQuery
import com.fountainpdl.archives.core.storage.StorageGateway
import com.fountainpdl.archives.core.storage.StorageLocation
import com.fountainpdl.archives.core.storage.StorageSnapshot
import com.fountainpdl.archives.core.storage.TreeWalker
import com.fountainpdl.archives.core.storage.TypeFilter
import com.fountainpdl.archives.core.storage.arrange
import com.fountainpdl.archives.core.storage.itemComparator
import kotlin.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val CACHED_FOLDERS = 16
private const val MAX_TABS = 8
private const val ANDROID_PRIMARY_TREE = "com.android.externalstorage.documents/tree/primary%3A"

/**
 * Holds navigation, settings, browsing and search state. Call its functions from one
 * thread (the UI thread); [state] may be observed from anywhere.
 */
class AppController(
    private val storage: StorageGateway,
    private val settingsStore: SettingsStore,
    private val libraryStore: LibraryStore,
    private val scope: CoroutineScope,
    /** Sorting and filtering run here so that they never stall scrolling or animation. */
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val searchDelayMillis: Long = 350,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    /** Null on platforms that cannot change files. */
    private val backend: FileBackend? = null,
    /** Null where archives cannot be read. */
    private val archives: ArchiveService? = null,
    /** Where blocking archive reading runs. */
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    private val mutableState = MutableStateFlow(
        AppUiState(settings = settingsStore.load(), library = libraryStore.load(), canModify = backend != null, canOpenArchives = archives != null, canCreateArchives = archives is ArchiveCreator),
    )
    private val queue: OperationQueue? =
        backend?.let {
            OperationQueue(
                scope,
                OperationEngine(storage, it),
                extractor = archives?.let { service -> ExtractEngine(storage, it, service, ioDispatcher) },
                creator = (archives as? ArchiveCreator)?.let { c -> CreateEngine(storage, it, c, ioDispatcher) },
                onJobFinished = ::operationFinished,
            )
        }
    val state: StateFlow<AppUiState> = mutableState.asStateFlow()

    private val walker = TreeWalker(storage)
    private var storageJob: Job? = null
    private var listingJob: Job? = null
    private var arrangeJob: Job? = null
    private var categoryJob: Job? = null
    private var searchJob: Job? = null
    private var sizeJob: Job? = null
    private var requestCounter = 0L
    private var categoryRequest = 0L
    private var searchRequest = 0L
    private var sizeRequest = 0L

    /** Recently shown listings, oldest first, so that going back is immediate. */
    private val cache = LinkedHashMap<FileRef, Cached>()

    private class Cached(
        val result: ListResult.Success,
        val visible: List<FileItem>,
        val options: ListingOptions,
        val filter: TypeFilter,
    )

    init {
        queue?.let { q -> scope.launch { q.jobs.collect { jobs -> mutableState.update { it.copy(jobs = jobs) } } } }
        reloadStorage()
    }

    // Navigation

    fun navigate(destination: Destination) {
        val current = state.value
        // Tapping the current tab returns to that tab's first screen.
        if (destination == current.destination) {
            if (destination == Destination.BROWSE) {
                if (current.archive != null) closeArchive()
                closeFolder()
            }
            if (destination == Destination.HOME) closePage()
        }
        mutableState.update { it.copy(destination = destination) }
    }

    /** Goes up one level. Returns false when there is nowhere left to go. */
    fun back(): Boolean {
        val current = state.value
        val folder = current.folder
        return when {
            current.viewer != null -> {
                requestCloseViewer()
                true
            }
            current.archive != null -> {
                archiveBack()
                true
            }
            current.selection.isNotEmpty() -> {
                clearSelection()
                true
            }
            current.destination == Destination.BROWSE && folder != null -> {
                val returnTo = folder.returnTo
                if (returnTo != null && folder.trail.size <= folder.entryDepth) {
                    closeFolder()
                    mutableState.update { it.copy(destination = returnTo) }
                } else if (folder.trail.size > 1) {
                    show(folder.copy(trail = folder.trail.dropLast(1), filter = TypeFilter.ALL))
                } else {
                    closeFolder()
                }
                true
            }
            current.destination == Destination.HOME && current.page != null -> {
                closePage()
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
        open(location.id, listOf(Crumb(location.name, root)), returnTo = null)
    }

    fun openShortcut(shortcut: FolderShortcut) = open(shortcut.locationId, shortcut.trail, returnTo = null)

    /** Opens a folder found by search, in a category, or among favourites. */
    fun openFolderHit(hit: ScanHit) =
        open(hit.locationId, hit.parentTrail + Crumb(hit.item.name, hit.item.ref), state.value.destination)

    fun openContainingFolder(hit: ScanHit) {
        if (hit.parentTrail.isNotEmpty()) open(hit.locationId, hit.parentTrail, state.value.destination)
    }

    fun openChild(item: FileItem) {
        val folder = state.value.folder ?: return
        if (!item.isDirectory) return
        show(folder.copy(trail = folder.trail + Crumb(item.name, item.ref), filter = TypeFilter.ALL))
    }

    fun jumpTo(index: Int) {
        val folder = state.value.folder ?: return
        if (index in 0 until folder.trail.lastIndex) {
            val trail = folder.trail.take(index + 1)
            val returnTo = folder.returnTo.takeIf { trail.size >= folder.entryDepth }
            show(folder.copy(trail = trail, filter = TypeFilter.ALL, returnTo = returnTo))
        }
    }

    fun refreshFolder() {
        val folder = state.value.folder ?: return
        cache.remove(folder.trail.last().ref)
        show(folder)
    }

    private var nextTabId = 1L

    fun toggleTabStrip() = mutableState.update { it.copy(tabStripOpen = !it.tabStripOpen) }

    /** Opens another tab at the folder being shown, and switches to it. */
    fun newTab() {
        val current = state.value
        if (current.tabs.size >= MAX_TABS) {
            showNotice("You can have up to $MAX_TABS tabs open.")
            return
        }
        mutableState.update { s ->
            val saved = s.tabs.toMutableList()
            saved[s.activeTab] = saved[s.activeTab].copy(folder = s.folder)
            saved.add(s.activeTab + 1, BrowserTab(nextTabId++, s.folder))
            s.copy(tabs = saved, activeTab = s.activeTab + 1, selection = emptySet(), destination = Destination.BROWSE, archive = null, tabStripOpen = true)
        }
    }

    fun switchTab(index: Int) {
        if (index == state.value.activeTab || index !in state.value.tabs.indices) return
        mutableState.update { s ->
            val saved = s.tabs.toMutableList()
            saved[s.activeTab] = saved[s.activeTab].copy(folder = s.folder)
            // Moving focus inside a split keeps the same two panes.
            val split = if (s.splitTab == saved[index].id) saved[s.activeTab].id else s.splitTab
            s.copy(tabs = saved, activeTab = index, folder = saved[index].folder, selection = emptySet(), archive = null, destination = Destination.BROWSE, splitTab = split)
        }
        if (state.value.splitTab != null) state.value.folder?.let { if (it.listing is Listing.Done) refreshFolder() else reloadIfUnfinished() } else reloadIfUnfinished()
    }

    /** Shows a second folder next to the first (or hides it again). */
    fun toggleSplit() {
        if (state.value.splitTab != null) {
            mutableState.update { it.copy(splitTab = null) }
            return
        }
        if (state.value.tabs.size == 1) newTab()
        mutableState.update { s ->
            val other = s.tabs[if (s.activeTab > 0) s.activeTab - 1 else s.activeTab + 1]
            s.copy(splitTab = other.id)
        }
    }

    private fun otherPaneFolder(): FileRef? {
        val s = state.value
        val id = s.splitTab ?: return null
        return s.tabs.firstOrNull { it.id == id }?.folder?.trail?.last()?.ref
    }

    /** Copies or moves the selected items into the folder shown in the other pane. */
    fun sendToOtherPane(move: Boolean) {
        val queue = queue ?: return
        val items = selectedItems()
        if (items.isEmpty()) return
        val target = otherPaneFolder()
        if (target == null) {
            showNotice("Open a folder in the other pane first.")
            return
        }
        val source = state.value.folder?.trail?.last()?.ref
        if (move && source == target) {
            showNotice("The other pane shows this same folder.")
            return
        }
        queue.enqueue(OperationRequest(if (move) OperationKind.MOVE else OperationKind.COPY, items, target, source))
        clearSelection()
    }

    fun closeTab(index: Int) {
        val current = state.value
        if (current.tabs.size <= 1 || index !in current.tabs.indices) return
        mutableState.update { s ->
            val saved = s.tabs.toMutableList()
            saved[s.activeTab] = saved[s.activeTab].copy(folder = s.folder)
            val removedId = saved[index].id
            saved.removeAt(index)
            val split = if (s.splitTab == removedId || saved.size < 2) null else s.splitTab
            val active = when {
                index < s.activeTab -> s.activeTab - 1
                index == s.activeTab -> minOf(index, saved.size - 1)
                else -> s.activeTab
            }
            if (index == s.activeTab) {
                s.copy(tabs = saved, activeTab = active, folder = saved[active].folder, selection = emptySet(), archive = null, splitTab = split.takeIf { it != saved[active].id })
            } else {
                s.copy(tabs = saved, activeTab = active, splitTab = split)
            }
        }
        reloadIfUnfinished()
    }

    /** A background tab may have been left while its folder was still loading. */
    private fun reloadIfUnfinished() {
        val folder = state.value.folder ?: return
        if (folder.listing is Listing.Loading) show(folder)
    }

    fun closeFolder() {
        listingJob?.cancel()
        arrangeJob?.cancel()
        mutableState.update { it.copy(folder = null, selection = emptySet()) }
    }

    fun setFolderFilter(filter: TypeFilter) {
        mutableState.update { current -> current.copy(folder = current.folder?.copy(filter = filter)) }
        rearrangeFolder()
    }

    private fun open(locationId: String, trail: List<Crumb>, returnTo: Destination?) {
        mutableState.update { it.copy(destination = Destination.BROWSE) }
        show(OpenFolder(locationId, trail, Listing.Loading, 0, returnTo = returnTo, entryDepth = trail.size))
    }

    private fun show(target: OpenFolder) {
        listingJob?.cancel()
        arrangeJob?.cancel()
        val request = ++requestCounter
        val ref = target.trail.last().ref
        val cached = cache[ref]
        val ready = cached?.takeIf {
            it.options == state.value.settings.listing && it.filter == target.filter
        }
        val placeholder = ready?.let { Listing.Done(it.result, it.visible) } ?: Listing.Loading
        val previous = state.value.folder?.trail?.last()?.ref
        mutableState.update {
            it.copy(
                folder = target.copy(listing = placeholder, request = request),
                selection = if (previous == ref) it.selection else emptySet(),
            )
        }
        listingJob = scope.launch {
            if (cached != null && ready == null) publish(request, cached.result)
            val result = try {
                storage.list(ref)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                ListResult.Failed(error.message ?: "This folder could not be read")
            }
            publish(request, result)
        }
    }

    /** Arranges [result] for the open folder and shows it, unless a newer request exists. */
    private suspend fun publish(request: Long, result: ListResult) {
        val folder = state.value.folder?.takeIf { it.request == request } ?: return
        val options = state.value.settings.listing
        val visible = if (result is ListResult.Success) visibleItems(result, options, folder.filter) else emptyList()
        val ref = folder.trail.last().ref
        cache.remove(ref)
        if (result is ListResult.Success) {
            cache[ref] = Cached(result, visible, options, folder.filter)
            while (cache.size > CACHED_FOLDERS) cache.remove(cache.keys.first())
        }
        mutableState.update { current ->
            val open = current.folder
            if (open?.request == request) {
                val present = visible.mapTo(HashSet()) { it.ref }
                current.copy(
                    folder = open.copy(listing = Listing.Done(result, visible)),
                    selection = if (result is ListResult.Success) current.selection.filterTo(HashSet()) { it in present } else emptySet(),
                )
            } else {
                current
            }
        }
    }

    private suspend fun visibleItems(
        result: ListResult.Success,
        options: ListingOptions,
        filter: TypeFilter,
    ): List<FileItem> = withContext(computeDispatcher) {
        // Folders stay visible under a type filter so that it is still possible to navigate.
        val filtered = result.items.filter { filter == TypeFilter.ALL || it.isDirectory || filter.matches(it) }
        // References must be unique because lists use them as keys.
        arrange(filtered, options).distinctBy { it.ref }
    }

    private fun rearrangeFolder() {
        val folder = state.value.folder ?: return
        val done = folder.listing as? Listing.Done ?: return
        val result = done.result as? ListResult.Success ?: return
        arrangeJob?.cancel()
        arrangeJob = scope.launch { publish(folder.request, result) }
    }

    // Archives

    fun isArchive(item: FileItem): Boolean =
        archives != null && !item.isDirectory && ArchiveFormat.detect(item.name) != null

    private var archiveRequest = 0L

    /** Opens an archive for browsing. [parent] is the folder it is in, when known. */
    fun openArchive(item: FileItem, parent: FileRef? = state.value.folder?.trail?.last()?.ref) {
        if (!isArchive(item)) return
        val level = ArchiveLevel(item, parent)
        mutableState.update {
            it.copy(archive = ArchiveUiState(listOf(level)), selection = emptySet(), destination = Destination.BROWSE)
        }
        loadLevel(0, null)
    }

    private fun levelAt(index: Int): ArchiveLevel? = state.value.archive?.levels?.getOrNull(index)

    private fun updateLevel(index: Int, change: (ArchiveLevel) -> ArchiveLevel) {
        mutableState.update { state ->
            val archive = state.archive ?: return@update state
            if (index !in archive.levels.indices) return@update state
            state.copy(archive = archive.copy(levels = archive.levels.mapIndexed { i, l -> if (i == index) change(l) else l }))
        }
    }

    private fun loadLevel(index: Int, password: Secret?) {
        val service = archives ?: return
        val level = levelAt(index) ?: return
        val request = ++archiveRequest
        updateLevel(index) { it.copy(status = ArchiveStatus.Opening, password = password) }
        scope.launch {
            val result = try {
                service.open(level.item.ref, level.item.name, password)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                ArchiveOpen.Failed(error.message ?: "The archive could not be opened")
            }
            if (request != archiveRequest || levelAt(index)?.item != level.item) {
                (result as? ArchiveOpen.Opened)?.handle?.close()
                return@launch
            }
            when (result) {
                is ArchiveOpen.Opened -> {
                    val handle = result.handle
                    val entries = handle.entries
                    val format = handle.format
                    val encrypted = handle.hasEncryptedEntries
                    runCatching { handle.close() }
                    val tree = withContext(computeDispatcher) { ArchiveTree(entries) }
                    updateLevel(index) {
                        it.copy(status = ArchiveStatus.Ready, format = format, tree = tree, hasEncrypted = encrypted, dir = "", selection = emptySet())
                    }
                }
                ArchiveOpen.NeedsPassword -> updateLevel(index) { it.copy(status = ArchiveStatus.NeedsPassword(false), password = null) }
                ArchiveOpen.WrongPassword -> updateLevel(index) { it.copy(status = ArchiveStatus.NeedsPassword(true), password = null) }
                is ArchiveOpen.Unsupported -> updateLevel(index) { it.copy(status = ArchiveStatus.Failed(result.message)) }
                is ArchiveOpen.Corrupt -> updateLevel(index) { it.copy(status = ArchiveStatus.Failed("The archive looks damaged: ${result.message}")) }
                is ArchiveOpen.Failed -> updateLevel(index) { it.copy(status = ArchiveStatus.Failed(result.message)) }
            }
        }
    }

    /** The password stays in memory for this archive only. */
    fun submitArchivePassword(password: String) {
        val archive = state.value.archive ?: return
        if (password.isEmpty()) return
        loadLevel(archive.levels.lastIndex, Secret(password))
    }

    /** Goes up one step inside the archive, or out of it. */
    fun archiveBack() {
        val archive = state.value.archive ?: return
        val level = archive.current
        when {
            level.selection.isNotEmpty() -> updateLevel(archive.levels.lastIndex) { it.copy(selection = emptySet()) }
            level.filter.isNotEmpty() -> updateLevel(archive.levels.lastIndex) { it.copy(filter = "") }
            level.dir.isNotEmpty() -> updateLevel(archive.levels.lastIndex) {
                it.copy(dir = it.dir.substringBeforeLast('/', ""), selection = emptySet())
            }
            archive.levels.size > 1 -> mutableState.update {
                it.copy(archive = archive.copy(levels = archive.levels.dropLast(1), busy = null, warning = null))
            }
            else -> closeArchive()
        }
    }

    fun closeArchive() {
        archiveRequest++
        state.value.archive?.levels?.forEach { it.password?.clear() }
        mutableState.update { it.copy(archive = null) }
        archives?.clearCache()
    }

    fun archiveOpenFolder(path: String) {
        val index = state.value.archive?.levels?.lastIndex ?: return
        updateLevel(index) { it.copy(dir = path, selection = emptySet(), filter = "") }
    }

    fun setArchiveFilter(text: String) {
        val index = state.value.archive?.levels?.lastIndex ?: return
        updateLevel(index) { it.copy(filter = text, selection = emptySet()) }
    }

    fun toggleArchiveSelected(path: String) {
        val index = state.value.archive?.levels?.lastIndex ?: return
        updateLevel(index) { it.copy(selection = if (path in it.selection) it.selection - path else it.selection + path) }
    }

    fun selectAllInArchive() {
        val archive = state.value.archive ?: return
        val level = archive.current
        val tree = level.tree ?: return
        val shown = if (level.filter.isBlank()) tree.children(level.dir) else tree.search(level.filter)
        updateLevel(archive.levels.lastIndex) { it.copy(selection = shown.mapTo(HashSet()) { node -> node.path }) }
    }

    fun clearArchiveSelection() {
        val index = state.value.archive?.levels?.lastIndex ?: return
        updateLevel(index) { it.copy(selection = emptySet()) }
    }

    /**
     * Opens one file from the archive: another archive is browsed as a new level, anything else is
     * extracted to a private cache folder and handed to [open] (which shows it, never runs it).
     */
    fun openArchiveEntry(path: String, name: String, open: (FileItem) -> String?) {
        val service = archives ?: return
        val archive = state.value.archive ?: return
        val level = archive.current
        val nested = ArchiveFormat.detect(name) != null
        val limit = if (nested) MAX_NESTED_BYTES else MAX_PREVIEW_BYTES
        mutableState.update { it.copy(archive = archive.copy(busy = "Opening $name…")) }
        scope.launch {
            val result = try {
                service.extractToCache(level.item.ref, level.item.name, level.password, path, limit)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                CacheResult.Refused(error.message ?: "The file could not be read")
            }
            mutableState.update { s -> s.copy(archive = s.archive?.copy(busy = null)) }
            when (result) {
                is CacheResult.Refused -> showNotice(result.message)
                is CacheResult.Ready -> if (nested) {
                    val next = ArchiveLevel(result.item, null)
                    mutableState.update { s -> s.archive?.let { a -> s.copy(archive = a.copy(levels = a.levels + next)) } ?: s }
                    loadLevel(state.value.archive!!.levels.lastIndex, null)
                } else {
                    open(result.item)?.let(::showNotice)
                }
            }
        }
    }

    /** Checks every file in the archive against its stored checksums, writing nothing. */
    fun testArchive() {
        val queue = queue ?: return showNotice("Checking archives is not available here.")
        val level = state.value.archive?.current ?: return
        queue.enqueue(
            OperationRequest(
                OperationKind.TEST, listOf(level.item), null,
                extraction = ExtractionSpec(level.item, level.password?.let { Secret(it.copy()) }),
            ),
        )
    }

    /** Extracts into [destination] (or beside the archive when null), inside a new folder named after the archive. */
    fun extract(destination: FileRef?, intoFolder: Boolean, selectedOnly: Boolean, allowHighRatio: Boolean = false) {
        val queue = queue ?: return showNotice("Extracting is not available here.")
        val archive = state.value.archive ?: return
        val level = archive.current
        val target = destination ?: level.parent ?: return showNotice("Choose where to extract with \"Extract to…\".")
        val tree = level.tree ?: return
        val selection = if (selectedOnly && level.selection.isNotEmpty()) tree.filesUnder(level.selection) else null
        if (selectedOnly && level.selection.isNotEmpty() && selection.isNullOrEmpty()) {
            return showNotice("Nothing in the selection can be extracted.")
        }
        val files = tree.entries.filter { !it.isDirectory && (selection == null || it.path in selection) }
        val declared = files.sumOf { it.size ?: 0 }
        val limits = ExtractionLimits()
        if (!allowHighRatio) {
            limits.ratioProblem(declared, level.item.sizeBytes ?: 0)?.let { problem ->
                mutableState.update { it.copy(archive = archive.copy(warning = ExtractWarning(problem, target, intoFolder, selectedOnly))) }
                return
            }
        }
        mutableState.update { it.copy(archive = archive.copy(warning = null)) }
        val format = level.format
        val folderName = if (intoFolder) (format?.stem(level.item.name) ?: level.item.name) else null
        queue.enqueue(
            OperationRequest(
                OperationKind.EXTRACT, listOf(level.item), target,
                extraction = ExtractionSpec(
                    archive = level.item,
                    password = level.password?.let { Secret(it.copy()) },
                    selection = selection,
                    baseDir = if (selection != null) level.dir else "",
                    intoFolder = folderName,
                    allowHighRatio = allowHighRatio,
                    limits = limits,
                ),
            ),
        )
    }

    /** Archive formats this device can write, in the order they are offered. */
    val creatableFormats: List<ArchiveFormat> by lazy {
        val creator = archives as? ArchiveCreator ?: return@lazy emptyList()
        listOf(ArchiveFormat.ZIP, ArchiveFormat.SEVEN_Z, ArchiveFormat.TAR_GZ, ArchiveFormat.TAR_XZ, ArchiveFormat.TAR_BZ2, ArchiveFormat.TAR, ArchiveFormat.GZIP, ArchiveFormat.BZIP2, ArchiveFormat.XZ)
            .filter(creator::canCreate)
    }

    fun supportsPassword(format: ArchiveFormat) = (archives as? ArchiveCreator)?.supportsPassword(format) == true

    /** Builds an archive of the selection in the open folder. A blank password means none. */
    fun compress(items: List<FileItem>, format: ArchiveFormat, name: String, level: CompressionLevel, password: String) {
        val queue = queue ?: return showNotice("Creating archives is not available here.")
        val folder = state.value.folder?.trail?.last()?.ref ?: return
        if (items.isEmpty()) return
        val secret = password.takeIf { it.isNotEmpty() && supportsPassword(format) }?.let { Secret(it) }
        queue.enqueue(
            OperationRequest(
                OperationKind.COMPRESS, items, folder, folder,
                compression = CompressionSpec(format, name.trim(), level, secret),
            ),
        )
        clearSelection()
    }

    /** True when the open archive can be changed in place: a zip in an ordinary folder, not one opened from inside another. */
    fun canEditArchive(): Boolean {
        val editor = archives as? ArchiveEditor ?: return false
        val archive = state.value.archive ?: return false
        val level = archive.current
        val format = level.format ?: return false
        return archive.levels.size == 1 && level.status == ArchiveStatus.Ready && editor.canEdit(format, level.item.ref)
    }

    private fun editArchive(busy: String, action: suspend (ArchiveEditor, ArchiveLevel) -> String?) {
        val editor = archives as? ArchiveEditor ?: return
        val archive = state.value.archive ?: return
        if (!canEditArchive() || archive.busy != null) return
        val level = archive.current
        mutableState.update { it.copy(archive = archive.copy(busy = busy)) }
        scope.launch {
            val problem = try {
                action(editor, level)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                error.message ?: "The archive could not be changed"
            }
            mutableState.update { s -> s.copy(archive = s.archive?.copy(busy = null)) }
            problem?.let(::showNotice)
            val index = state.value.archive?.levels?.lastIndex ?: return@launch
            updateLevel(index) { it.copy(selection = emptySet()) }
            loadLevel(index, level.password?.let { Secret(it.copy()) })
        }
    }

    /** Removes the selected files and folders from the archive. The screen must ask first. */
    fun archiveDeleteSelection() {
        val paths = state.value.archive?.current?.selection?.takeIf { it.isNotEmpty() } ?: return
        editArchive("Removing from archive…") { editor, level -> editor.delete(level.item.ref, level.password, paths) }
    }

    fun archiveRename(path: String, newName: String) {
        editArchive("Renaming…") { editor, level -> editor.rename(level.item.ref, level.password, path, newName.trim()) }
    }

    /** Adds the copied or cut items from the clipboard into the folder showing in the archive. */
    fun archiveAddFromClipboard() {
        val clipboard = state.value.clipboard ?: return showNotice("Copy some files first, then add them here.")
        editArchive("Adding to archive…") { editor, level ->
            editor.add(level.item.ref, level.password, level.dir, clipboard.items)
        }
    }

    fun confirmExtractWarning() {
        val warning = state.value.archive?.warning ?: return
        extract(warning.destination, warning.intoFolder, warning.selectedOnly, allowHighRatio = true)
    }

    fun dismissExtractWarning() {
        mutableState.update { s -> s.copy(archive = s.archive?.copy(warning = null)) }
    }

    /** Folders to choose from when picking where to extract. A null [folder] lists the storage locations. */
    suspend fun pickerFolders(folder: FileRef?): List<PickerFolder>? {
        if (folder == null) {
            return state.value.storage.locations.mapNotNull { loc -> loc.root?.let { PickerFolder(loc.name, it) } }
        }
        return when (val result = storage.list(folder)) {
            is ListResult.Success -> result.items.filter { it.isDirectory && !it.isLink }
                .sortedBy { it.name.lowercase() }.map { PickerFolder(it.name, it.ref) }
            else -> null
        }
    }

    // Selection and file operations

    private fun openItems(): List<FileItem> =
        ((state.value.folder?.listing as? Listing.Done)?.visible).orEmpty()

    fun selectedItems(): List<FileItem> {
        val selected = state.value.selection
        return openItems().filter { it.ref in selected }
    }

    fun toggleSelected(item: FileItem) {
        if (backend == null) return
        mutableState.update {
            it.copy(selection = if (item.ref in it.selection) it.selection - item.ref else it.selection + item.ref)
        }
    }

    fun selectAll() {
        mutableState.update { it.copy(selection = openItems().mapTo(HashSet()) { item -> item.ref }) }
    }

    fun clearSelection() {
        mutableState.update { it.copy(selection = emptySet()) }
    }

    fun copySelection() = toClipboard(OperationKind.COPY)

    fun cutSelection() = toClipboard(OperationKind.MOVE)

    private fun toClipboard(kind: OperationKind) {
        val parent = state.value.folder?.trail?.last()?.ref ?: return
        val items = selectedItems()
        if (items.isEmpty()) return
        mutableState.update { it.copy(clipboard = Clipboard(kind, items, parent), selection = emptySet()) }
    }

    fun clearClipboard() {
        mutableState.update { it.copy(clipboard = null) }
    }

    /** Pastes the clipboard into the open folder. Conflicts are asked about, never decided silently. */
    fun paste() {
        val queue = queue ?: return
        val clipboard = state.value.clipboard ?: return
        val target = state.value.folder?.trail?.last()?.ref ?: return
        if (clipboard.kind == OperationKind.MOVE && clipboard.sourceParent == target) {
            showNotice("These items are already in this folder.")
            return
        }
        queue.enqueue(OperationRequest(clipboard.kind, clipboard.items, target, clipboard.sourceParent))
        if (clipboard.kind == OperationKind.MOVE) clearClipboard()
    }

    /** Permanently deletes the selection. The screen must ask for confirmation first. */
    fun deleteSelection() {
        val queue = queue ?: return
        val items = selectedItems()
        if (items.isEmpty()) return
        queue.enqueue(OperationRequest(OperationKind.DELETE, items, null, state.value.folder?.trail?.last()?.ref))
        clearSelection()
    }

    fun rename(item: FileItem, newName: String) {
        val backend = backend ?: return
        val name = newName.trim()
        if (name == item.name) return
        change("rename") {
            requireFreeName(name, except = item)
            backend.rename(item, name)
        }
    }

    fun createFolder(name: String) {
        val backend = backend ?: return
        val parent = state.value.folder?.trail?.last()?.ref ?: return
        change("create") {
            requireFreeName(name.trim())
            backend.createFolder(parent, name.trim())
        }
    }

    fun createFile(name: String) {
        val backend = backend ?: return
        val parent = state.value.folder?.trail?.last()?.ref ?: return
        change("create") {
            requireFreeName(name.trim())
            backend.createFile(parent, name.trim())
        }
    }

    /** Null when [name] can be used in the open folder, otherwise why not. */
    fun nameProblem(name: String, except: FileItem? = null): String? {
        NameRules.problem(name.trim())?.let { return it }
        val items = ((state.value.folder?.listing as? Listing.Done)?.result as? ListResult.Success)?.items.orEmpty()
        val clash = items.any { it.name.equals(name.trim(), ignoreCase = true) && it.ref != except?.ref }
        return if (clash) "Something with that name is already here" else null
    }

    private fun requireFreeName(name: String, except: FileItem? = null) {
        nameProblem(name, except)?.let { throw FileOpException(com.fountainpdl.archives.core.operations.OpErrorKind.INVALID_NAME, it) }
    }

    private fun change(label: String, block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
                clearSelection()
                refreshAfterChange()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                showNotice(error.message ?: "That did not work ($label)")
            }
        }
    }

    fun resolveConflict(jobId: Long, decision: ConflictDecision) = queue?.resolve(jobId, decision) ?: Unit

    fun cancelJob(jobId: Long) = queue?.cancel(jobId) ?: Unit

    fun dismissJob(jobId: Long) = queue?.dismiss(jobId) ?: Unit

    fun dismissFinishedJobs() = queue?.dismissFinished() ?: Unit

    // Checksums and batch rename

    private var checksumJob: Job? = null

    fun canChecksum(): Boolean = backend != null && archives is Checksums

    fun showChecksums(item: FileItem) {
        val files = backend ?: return
        val engine = archives as? Checksums ?: return showNotice("Checksums are not available here.")
        if (item.isDirectory) return showNotice("Checksums are for files, not folders.")
        checksumJob?.cancel()
        mutableState.update { it.copy(checksum = ChecksumState(item)) }
        checksumJob = scope.launch {
            val outcome = try {
                withContext(ioDispatcher) {
                    val active = currentCoroutineContext()
                    var last = TimeSource.Monotonic.markNow()
                    val reader = files.openReader(item)
                    try {
                        engine.compute(reader, HashAlgorithm.entries, { !active.isActive }) { done ->
                            if (last.elapsedNow() >= 200.milliseconds) {
                                last = TimeSource.Monotonic.markNow()
                                mutableState.update { s -> s.checksum?.let { c -> s.copy(checksum = c.copy(bytesDone = done)) } ?: s }
                            }
                        }
                    } finally {
                        reader.close()
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableState.update { s -> s.checksum?.let { c -> s.copy(checksum = c.copy(error = error.message ?: "The file could not be read")) } ?: s }
                return@launch
            }
            if (outcome != null) mutableState.update { s -> s.checksum?.let { c -> s.copy(checksum = c.copy(results = outcome, bytesDone = item.sizeBytes ?: c.bytesDone)) } ?: s }
        }
    }

    fun closeChecksums() {
        checksumJob?.cancel()
        mutableState.update { it.copy(checksum = null) }
    }

    private fun siblingNames(): Set<String> =
        ((state.value.folder?.listing as? Listing.Done)?.result as? ListResult.Success)?.items.orEmpty().map { it.name }.toSet()

    /** What a batch rename would do, for showing before anything changes. */
    fun planBatchRename(items: List<FileItem>, rules: RenameRules): List<RenamePlan> =
        BatchRename.plan(items, rules, siblingNames())

    fun applyBatchRename(plans: List<RenamePlan>) {
        val files = backend ?: return showNotice("Renaming is not available here.")
        if (plans.any { it.changes && !it.ok }) return showNotice("Fix the names marked in red first.")
        val order = BatchRename.order(plans)
        if (order.viaTemporary.isEmpty() && order.direct.isEmpty()) return
        scope.launch {
            var done = 0
            val failures = mutableListOf<String>()
            val parked = mutableMapOf<FileItem, FileItem>()
            suspend fun rename(item: FileItem, name: String, origin: FileItem): Boolean = try {
                val ref = files.rename(item, name)
                parked[origin] = item.copy(name = name, ref = ref)
                true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                failures.add("${origin.name}: ${error.message ?: "could not be renamed"}")
                false
            }
            // Step 1: items that take another's name move aside. Step 2: the rest. Step 3: the parked ones land.
            val moved = mutableListOf<RenamePlan>()
            for ((index, plan) in order.viaTemporary.withIndex()) {
                if (rename(plan.item, ".fountain-rename-$index-${plan.item.name}".take(200), plan.item)) moved.add(plan)
            }
            for (plan in order.direct) if (rename(plan.item, plan.newName, plan.item)) done++
            for (plan in moved) {
                val parkedItem = parked[plan.item] ?: continue
                try {
                    files.rename(parkedItem, plan.newName)
                    done++
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    failures.add("${plan.item.name}: ${error.message ?: "could not be renamed"} (it is kept as \"${parkedItem.name}\")")
                }
            }
            clearSelection()
            refreshAfterChange()
            showNotice(
                if (failures.isEmpty()) "Renamed $done item${if (done == 1) "" else "s"}."
                else "Renamed $done. ${failures.size} failed: ${failures.take(3).joinToString("; ")}",
            )
        }
    }

    // Built-in viewer

    private var viewerJob: Job? = null

    /** Items of the open folder, so a picture can be swiped past to its neighbours. */
    fun currentFolderItems(): List<FileItem> =
        (state.value.folder?.listing as? Listing.Done)?.visible.orEmpty()

    /**
     * Opens [item] in the built-in viewer. Returns false when this kind of file has no built-in
     * viewer yet (or the platform cannot read it), so the caller can hand it to another app.
     */
    fun openInViewer(item: FileItem, parent: FileRef?, siblings: List<FileItem>, canShowImages: Boolean, forceHex: Boolean = false, canEmbed: Boolean = false): Boolean {
        val kind = if (forceHex) ViewerKind.TEXT_OR_HEX else ViewerRouting.kindFor(item.name, canShowImages, canEmbed, canReadDocuments = archives is Documents)
        when (kind) {
            ViewerKind.EXTERNAL -> return false
            ViewerKind.EMBEDDED -> {
                mutableState.update { it.copy(viewer = ViewerState.Embedded(item)) }
                return true
            }
            ViewerKind.IMAGE -> {
                val images = siblings.filter { s ->
                    !s.isDirectory && ViewerRouting.kindFor(s.name, true) == ViewerKind.IMAGE
                }.ifEmpty { listOf(item) }
                val index = images.indexOfFirst { it.ref == item.ref }.coerceAtLeast(0)
                mutableState.update { it.copy(viewer = ViewerState.Images(images[index], images, index)) }
                return true
            }
            ViewerKind.TEXT_OR_HEX -> {
                val files = backend ?: return false
                viewerJob?.cancel()
                mutableState.update { it.copy(viewer = ViewerState.Loading(item)) }
                viewerJob = scope.launch {
                    val shown = try {
                        withContext(ioDispatcher) { loadForViewer(files, item, parent, forceHex) }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: FileOpException) {
                        ViewerState.Failed(item, error.message ?: "The file could not be read")
                    } catch (error: Exception) {
                        ViewerState.Failed(item, error.message ?: "The file could not be read")
                    }
                    // Only show it if the user has not closed or replaced the viewer meanwhile.
                    mutableState.update { s -> if (s.viewer is ViewerState.Loading) s.copy(viewer = shown) else s }
                }
                return true
            }
        }
    }

    private fun loadForViewer(files: FileBackend, item: FileItem, parent: FileRef?, forceHex: Boolean): ViewerState {
        val docs = archives as? Documents
        val docFormat = if (forceHex) null else DocFormat.fromFileName(item.name)
        if (docs != null && docFormat != null) return loadDocument(files, docs, docFormat, item, parent)
        val limit = ViewerRouting.READ_LIMIT_BYTES
        var data = ByteArray(minOf(limit, maxOf(8192, (item.sizeBytes ?: 0L).coerceAtMost(limit.toLong()).toInt() + 1)))
        var length = 0
        var truncated = false
        val reader = files.openReader(item)
        try {
            while (true) {
                if (length == data.size) {
                    if (data.size >= limit) {
                        // Is there more? One byte tells.
                        truncated = reader.read(ByteArray(1), 0, 1) > 0
                        break
                    }
                    data = data.copyOf(minOf(limit, data.size * 2))
                }
                val read = reader.read(data, length, data.size - length)
                if (read < 0) break
                length += read
            }
        } finally {
            reader.close()
        }
        val looksText = !forceHex && TextCodec.looksLikeText(data, minOf(length, 8192))
        if (looksText) {
            // A cut-off file may end inside a character; drop up to three bytes to find a clean end.
            var end = length
            var decoded = TextCodec.decode(data, end)
            var cut = 0
            while (decoded == null && truncated && cut < 3 && end > 0) {
                end--
                cut++
                decoded = TextCodec.decode(data, end)
            }
            if (decoded != null) {
                val language = LanguageDetector.detect(item.name, decoded.text)
                val reason = when {
                    truncated -> "This file is larger than ${ViewerRouting.READ_LIMIT_BYTES / (1024 * 1024)} MB, so only the start is shown and it cannot be edited."
                    length > ViewerRouting.EDIT_LIMIT_BYTES -> "This file is larger than ${ViewerRouting.EDIT_LIMIT_BYTES / 1024} KB, so it can be read but not edited here."
                    parent == null -> "The folder this file is in is not known, so it cannot be saved here."
                    else -> null
                }
                return ViewerState.Text(item, parent, language, decoded.text, decoded.text, decoded.hasBom, decoded.lineEnding, reason)
            }
        }
        val shown = minOf(length, ViewerRouting.HEX_LIMIT_BYTES)
        val why = if (looksText) "It could not be read as text, so the bytes are shown." else null
        return ViewerState.Hex(item, data.copyOf(shown), truncated || length > shown, why)
    }

    private fun readWhole(files: FileBackend, item: FileItem, limit: Int): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        val reader = files.openReader(item)
        try {
            while (true) {
                val n = reader.read(buffer, 0, buffer.size)
                if (n < 0) break
                out.write(buffer, 0, n)
                if (out.size() > limit) return null
            }
        } finally {
            reader.close()
        }
        return out.toByteArray()
    }

    private fun loadDocument(files: FileBackend, docs: Documents, format: DocFormat, item: FileItem, parent: FileRef?): ViewerState {
        val bytes = readWhole(files, item, Documents.LIMIT_BYTES)
            ?: return ViewerState.Failed(item, "This file is larger than ${Documents.LIMIT_BYTES / (1024 * 1024)} MB, which is too big to open here.")
        val text = try {
            docs.read(bytes, format)
        } catch (error: IllegalArgumentException) {
            return ViewerState.Failed(item, error.message ?: "This document could not be read.")
        } catch (error: Exception) {
            return ViewerState.Failed(item, "This document could not be read. It may be damaged or password protected.")
        }
        val reason = when {
            !format.editable -> "This ${format.label.lowercase()} is shown as plain text for reading. Editing it is not supported yet."
            parent == null -> "The folder this file is in is not known, so it cannot be saved here."
            text.length > 200_000 -> "This document is too long to edit here, so it is shown for reading only."
            else -> null
        }
        val language = LanguageDetector.detect("document.txt", "")
        return ViewerState.Text(item, parent, language, text, text, false, LineEnding.LF, reason, document = format)
    }

    fun viewerEdit(text: String) = updateText { if (it.canEdit && !it.saving) it.copy(text = text, error = null) else it }

    fun viewerLanguage(language: Language) = updateText { it.copy(language = language) }

    private fun updateText(change: (ViewerState.Text) -> ViewerState.Text) {
        mutableState.update { s ->
            val v = s.viewer
            if (v is ViewerState.Text) s.copy(viewer = change(v)) else s
        }
    }

    fun viewerImage(index: Int) {
        mutableState.update { s ->
            val v = s.viewer
            if (v is ViewerState.Images && index in v.items.indices) s.copy(viewer = v.copy(item = v.items[index], index = index)) else s
        }
    }

    /** Shows the same file as bytes. */
    fun viewerAsHex() {
        val v = state.value.viewer ?: return
        val parent = (v as? ViewerState.Text)?.parent
        openInViewer(v.item, parent, emptyList(), canShowImages = false, forceHex = true)
    }

    /** Back or close: asks first when there are unsaved changes. */
    fun requestCloseViewer() {
        val v = state.value.viewer
        if (v is ViewerState.Text && v.dirty) updateText { it.copy(askDiscard = true) } else closeViewer()
    }

    fun dismissDiscardPrompt() = updateText { it.copy(askDiscard = false) }

    fun closeViewer() {
        viewerJob?.cancel()
        mutableState.update { it.copy(viewer = null) }
    }

    /**
     * Writes the text back. The new content goes to a temporary file first and replaces the old
     * file only when it is complete, so a failure cannot leave a half-written file.
     */
    fun viewerSave(thenClose: Boolean = false) {
        val files = backend ?: return
        val v = state.value.viewer as? ViewerState.Text ?: return
        val parent = v.parent ?: return
        if (!v.canEdit || v.saving) return
        val text = v.text
        updateText { it.copy(saving = true, error = null, askDiscard = false) }
        scope.launch {
            val problem = try {
                withContext(ioDispatcher) {
                    val format = v.document
                    val docs = archives as? Documents
                    val bytes = if (format != null && docs != null) {
                        val original = readWhole(files, v.item, Documents.LIMIT_BYTES)
                            ?: throw IllegalStateException("The document is too large to save here.")
                        docs.write(original, format, text)
                    } else {
                        TextCodec.encode(text, v.hasBom, v.lineEnding)
                    }
                    replaceContent(files, v.item, parent, bytes)
                }
                null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                error.message ?: "The file could not be saved"
            }
            if (problem == null) {
                mutableState.update { s ->
                    val now = s.viewer
                    when {
                        thenClose && now is ViewerState.Text && now.item.ref == v.item.ref -> s.copy(viewer = null)
                        now is ViewerState.Text -> s.copy(viewer = now.copy(saved = text, saving = false))
                        else -> s
                    }
                }
                refreshAfterChange()
            } else {
                updateText { it.copy(saving = false, error = problem) }
            }
        }
    }

    private suspend fun replaceContent(files: FileBackend, item: FileItem, parent: FileRef, bytes: ByteArray) {
        val temporary = ".${item.name}.fountain-part"
        val writer = files.openWriter(parent, temporary, null)
        val created: FileRef
        try {
            var offset = 0
            while (offset < bytes.size) {
                val count = minOf(64 * 1024, bytes.size - offset)
                writer.write(bytes, offset, count)
                offset += count
            }
            created = writer.commit()
        } catch (error: Throwable) {
            runCatching { writer.abort() }
            throw error
        }
        try {
            files.deleteEntry(item)
            files.rename(FileItem(temporary, created, false, bytes.size.toLong(), null, true), item.name)
        } catch (error: Exception) {
            throw IllegalStateException("The new version could not replace the old one. It was kept as \"$temporary\" in the same folder.")
        }
    }

    fun showNotice(message: String) {
        mutableState.update { it.copy(notice = message) }
    }

    fun dismissNotice() {
        mutableState.update { it.copy(notice = null) }
    }

    private fun operationFinished(job: OperationJob) {
        scope.launch { refreshAfterChange() }
    }

    /** Re-reads what changed without blanking the open folder. */
    private fun refreshAfterChange() {
        val open = state.value.folder
        val keep = open?.trail?.last()?.ref
        cache.keys.filter { it != keep }.forEach { cache.remove(it) }
        if (open != null && open.listing is Listing.Done) show(open)
        val current = state.value
        if (current.page is HomePage.Category) scanCategory(current.page.type)
        if (current.search.results != null) runSearch(delayed = false)
        reloadStorage()
    }

    // Settings and library

    fun updateSettings(change: (AppSettings) -> AppSettings) {
        val old = state.value.settings
        val updated = change(old)
        if (updated == old) return
        mutableState.update { it.copy(settings = updated) }
        settingsStore.save(updated)
        if (updated.listing != old.listing) {
            rearrangeFolder()
            val current = state.value
            if (current.page is HomePage.Category) scanCategory(current.page.type)
            if (current.search.results != null) runSearch(delayed = false)
        }
    }

    private fun updateLibrary(change: (Library) -> Library) {
        val updated = change(state.value.library)
        mutableState.update { it.copy(library = updated) }
        libraryStore.save(updated)
    }

    fun toggleFavorite(hit: ScanHit) = updateLibrary { it.toggleFavorite(SavedEntry.of(hit)) }

    fun recordOpened(hit: ScanHit) = updateLibrary { it.addRecent(SavedEntry.of(hit)) }

    fun rememberSearch() = updateLibrary { it.addSearch(state.value.search.query.text) }

    fun clearRecent() = updateLibrary { it.copy(recent = emptyList()) }

    fun clearSearchHistory() = updateLibrary { it.copy(searches = emptyList()) }

    /** The current folder as a search result, so it can be saved or inspected like any item. */
    fun hitFor(item: FileItem): ScanHit? =
        state.value.folder?.let { ScanHit(item, it.locationId, it.trail) }

    // Home pages and categories

    fun openPage(page: HomePage) {
        mutableState.update { it.copy(destination = Destination.HOME, page = page, categoryResults = null) }
        categoryJob?.cancel()
        if (page is HomePage.Category) scanCategory(page.type)
    }

    fun closePage() {
        categoryJob?.cancel()
        mutableState.update { it.copy(page = null, categoryResults = null) }
    }

    fun rescanCategory() {
        val page = state.value.page as? HomePage.Category ?: return
        scanCategory(page.type)
    }

    fun stopCategoryScan() {
        categoryJob?.cancel()
        categoryRequest++
        mutableState.update { it.copy(categoryResults = it.categoryResults?.copy(running = false, truncated = true)) }
    }

    private fun scanCategory(type: TypeFilter) {
        categoryJob?.cancel()
        val request = ++categoryRequest
        mutableState.update { it.copy(categoryResults = ScanProgress()) }
        categoryJob = scan(accessibleRoots(), type::matches) { progress ->
            mutableState.update {
                if (request == categoryRequest) it.copy(categoryResults = progress) else it
            }
        }
    }

    /** Volumes (or the home folder) and added folders, avoiding obvious double scanning. */
    private fun accessibleRoots(): List<ScanRoot> {
        val usable = state.value.storage.locations.filter { it.root != null }
        val volumes = usable.filter {
            it.kind == LocationKind.INTERNAL || it.kind == LocationKind.REMOVABLE || it.kind == LocationKind.HOME
        }
        val hasInternal = volumes.any { it.kind == LocationKind.INTERNAL }
        val added = usable.filter { location ->
            val root = location.root
            location.kind == LocationKind.USER_FOLDER &&
                !(hasInternal && root is FileRef.Document && ANDROID_PRIMARY_TREE in root.treeUri)
        }
        return (volumes + added).mapNotNull { location ->
            location.root?.let { ScanRoot(location.id, listOf(Crumb(location.name, it))) }
        }
    }

    private fun scan(
        roots: List<ScanRoot>,
        matches: (FileItem) -> Boolean,
        onProgress: (ScanProgress) -> Unit,
    ): Job {
        val options = state.value.settings.listing
        return scope.launch {
            withContext(computeDispatcher) {
                val compare = itemComparator(options)
                walker.find(roots, options.showHidden, matches) { progress ->
                    val sorted = progress.hits.distinctBy { it.item.ref }
                        .sortedWith { a, b -> compare.compare(a.item, b.item) }
                    onProgress(progress.copy(hits = sorted))
                }
            }
        }
    }

    // Search

    fun setSearchQuery(query: SearchQuery) {
        if (query == state.value.search.query) return
        mutableState.update { it.copy(search = it.search.copy(query = query)) }
        runSearch(delayed = true)
    }

    /** Runs the current query now and remembers its text. */
    fun submitSearch() {
        updateLibrary { it.addSearch(state.value.search.query.text) }
        runSearch(delayed = false)
    }

    fun searchInCurrentFolder() {
        val folder = state.value.folder ?: return
        mutableState.update {
            it.copy(
                destination = Destination.SEARCH,
                search = SearchState(scope = ScanRoot(folder.locationId, folder.trail)),
            )
        }
        cancelSearchJob()
    }

    fun searchEverywhere() {
        mutableState.update { it.copy(search = it.search.copy(scope = null)) }
        runSearch(delayed = false)
    }

    fun stopSearch() {
        cancelSearchJob()
        mutableState.update {
            it.copy(search = it.search.copy(results = it.search.results?.copy(running = false, truncated = true)))
        }
    }

    private fun cancelSearchJob() {
        searchJob?.cancel()
        searchRequest++
    }

    private fun runSearch(delayed: Boolean) {
        cancelSearchJob()
        val request = searchRequest
        val search = state.value.search
        mutableState.update { it.copy(search = it.search.copy(results = null)) }
        if (search.query.isEmpty) return
        searchJob = scope.launch {
            // Wait for typing to pause.
            if (delayed) delay(searchDelayMillis)
            val roots = search.scope?.let(::listOf) ?: accessibleRoots()
            val started = now()
            publishSearch(request, ScanProgress())
            scan(roots, { search.query.matches(it, started) }) { publishSearch(request, it) }.also { child ->
                try {
                    child.join()
                } finally {
                    child.cancel()
                }
            }
        }
    }

    private fun publishSearch(request: Long, progress: ScanProgress) {
        mutableState.update {
            if (request == searchRequest) it.copy(search = it.search.copy(results = progress)) else it
        }
    }

    // Folder size

    fun calculateSize(hit: ScanHit) {
        if (!hit.item.isDirectory) return
        cancelFolderSize()
        val request = sizeRequest
        mutableState.update { it.copy(folderSize = SizeState(hit.item.ref, FolderStats())) }
        val root = ScanRoot(hit.locationId, hit.parentTrail + Crumb(hit.item.name, hit.item.ref))
        sizeJob = scope.launch {
            withContext(computeDispatcher) {
                walker.measure(root) { stats ->
                    mutableState.update {
                        if (request == sizeRequest) it.copy(folderSize = SizeState(hit.item.ref, stats)) else it
                    }
                }
            }
        }
    }

    fun cancelFolderSize() {
        sizeJob?.cancel()
        sizeRequest++
        mutableState.update { it.copy(folderSize = null) }
    }

    // Storage

    /** Re-reads locations and permissions, for example after returning from system settings. */
    fun reloadStorage() {
        storageJob?.cancel()
        mutableState.update { it.copy(storageLoading = true) }
        storageJob = scope.launch {
            try {
                val before = state.value.storage
                val snapshot = storage.snapshot()
                mutableState.update { it.copy(storage = snapshot, storageLoading = false, storageError = null) }
                onStorageChanged(before, snapshot)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableState.update {
                    it.copy(storageLoading = false, storageError = error.message ?: "Storage could not be read")
                }
            }
        }
    }

    private fun onStorageChanged(before: StorageSnapshot, after: StorageSnapshot) {
        fun roots(snapshot: StorageSnapshot) = snapshot.locations.mapNotNull { it.root }.toSet()
        val accessChanged = roots(before) != roots(after)
        if (accessChanged) cache.clear()

        // Leave a folder whose location was removed or whose access was withdrawn.
        val open = state.value.folder
        if (open != null) {
            if (after.locations.none { it.id == open.locationId && it.root != null }) {
                closeFolder()
            } else if (open.listing is Listing.Done) {
                // Files or permissions may have changed while the app was in the background.
                show(open)
            }
        }
        if (accessChanged) {
            rescanCategory()
            if (state.value.search.results != null) runSearch(delayed = false)
        }
    }


    private companion object {
        const val MAX_PREVIEW_BYTES = 256L * 1024 * 1024
        const val MAX_NESTED_BYTES = 1024L * 1024 * 1024
    }
}


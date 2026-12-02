package com.fountainpdl.archives.app

import com.fountainpdl.archives.core.library.Library
import com.fountainpdl.archives.core.library.LibraryStore
import com.fountainpdl.archives.core.settings.AppSettings
import com.fountainpdl.archives.core.settings.SettingsStore
import com.fountainpdl.archives.core.settings.ThemeMode
import com.fountainpdl.archives.core.storage.FileItem
import com.fountainpdl.archives.core.storage.FileRef
import com.fountainpdl.archives.core.storage.ListResult
import com.fountainpdl.archives.core.storage.LocationKind
import com.fountainpdl.archives.core.storage.SearchQuery
import com.fountainpdl.archives.core.storage.TypeFilter
import com.fountainpdl.archives.core.storage.StorageGateway
import com.fountainpdl.archives.core.storage.StorageLocation
import com.fountainpdl.archives.core.storage.StorageSnapshot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

class AppControllerTest {
    private val location = StorageLocation("one", "One", LocationKind.HOME, FileRef.Path("/one"))
    private val child = FileItem("child", FileRef.Path("/one/child"), true, null, null, false)

    private class FakeGateway(var snapshot: StorageSnapshot) : StorageGateway {
        val contents = mutableMapOf<FileRef, List<FileItem>>()
        val delayed = mutableMapOf<FileRef, CompletableDeferred<ListResult>>()
        var failure: Exception? = null

        override suspend fun snapshot() = snapshot

        override suspend fun list(folder: FileRef): ListResult {
            failure?.let { throw it }
            val pending = delayed[folder] ?: return ListResult.Success(contents[folder].orEmpty())
            // Deliberately ignores cancellation, like a slow blocking provider.
            return withContext(NonCancellable) { pending.await() }
        }
    }

    private class MemoryStore : SettingsStore {
        var saved = AppSettings()
        override fun load() = saved
        override fun save(settings: AppSettings) {
            saved = settings
        }
    }

    private class MemoryLibrary : LibraryStore {
        var saved = Library()
        override fun load() = saved
        override fun save(library: Library) {
            saved = library
        }
    }

    private val libraryStore = MemoryLibrary()
    private val gateway = FakeGateway(StorageSnapshot(listOf(location)))
    private val store = MemoryStore()

    // Unconfined runs each launched block immediately, which keeps the test deterministic.
    private fun controller() = AppController(
        gateway, store, libraryStore, CoroutineScope(Dispatchers.Unconfined),
        computeDispatcher = Dispatchers.Unconfined, searchDelayMillis = 0, now = { 0 },
    )

    @Test
    fun backWalksUpFoldersThenReturnsHome() {
        val controller = controller()
        controller.openLocation(location)
        controller.openChild(child)
        assertEquals(listOf("One", "child"), controller.state.value.folder?.trail?.map { it.name })

        assertTrue(controller.back())
        assertEquals(1, controller.state.value.folder?.trail?.size)
        assertTrue(controller.back())
        assertNull(controller.state.value.folder)
        assertTrue(controller.back())
        assertEquals(Destination.HOME, controller.state.value.destination)
        assertFalse(controller.back())
    }

    @Test
    fun outdatedListingCannotReplaceNewerOne() {
        val slow = CompletableDeferred<ListResult>()
        gateway.delayed[FileRef.Path("/one")] = slow
        val controller = controller()
        controller.openLocation(location)
        controller.openChild(child)

        slow.complete(ListResult.NotFound)

        assertEquals(Listing.Done(ListResult.Success(emptyList())), controller.state.value.folder?.listing)
        assertEquals(2, controller.state.value.folder?.trail?.size)
    }

    @Test
    fun unexpectedErrorsBecomeVisibleFailures() {
        gateway.failure = IllegalStateException("boom")
        val controller = controller()
        controller.openLocation(location)
        assertEquals(Listing.Done(ListResult.Failed("boom")), controller.state.value.folder?.listing)
    }

    @Test
    fun withdrawnAccessClosesTheOpenFolder() {
        val controller = controller()
        controller.openLocation(location)
        gateway.snapshot = StorageSnapshot(listOf(location.copy(root = null)))
        controller.reloadStorage()
        assertNull(controller.state.value.folder)
    }

    private fun file(name: String, parent: String = "/one") =
        FileItem(name, FileRef.Path("$parent/$name"), false, 10, 0, false)

    private fun populate() {
        gateway.contents[FileRef.Path("/one")] = listOf(child, file("b.png"), file("a.txt"))
        gateway.contents[FileRef.Path("/one/child")] = listOf(file("deep.png", "/one/child"))
    }

    private fun AppController.visibleNames() =
        (state.value.folder?.listing as? Listing.Done)?.visible?.map { it.name }

    @Test
    fun filtersAndResortsTheOpenFolder() {
        populate()
        val controller = controller()
        controller.openLocation(location)
        assertEquals(listOf("child", "a.txt", "b.png"), controller.visibleNames())

        controller.setFolderFilter(TypeFilter.IMAGES)
        assertEquals(listOf("child", "b.png"), controller.visibleNames())

        controller.setFolderFilter(TypeFilter.ALL)
        controller.updateSettings { it.copy(listing = it.listing.copy(ascending = false)) }
        assertEquals(listOf("child", "b.png", "a.txt"), controller.visibleNames())
    }

    @Test
    fun goingBackShowsTheCachedListingWhileReloading() {
        populate()
        val controller = controller()
        controller.openLocation(location)
        controller.openChild(child)
        gateway.delayed[FileRef.Path("/one")] = CompletableDeferred()

        controller.back()

        assertEquals(listOf("child", "a.txt", "b.png"), controller.visibleNames())
    }

    @Test
    fun categoryScanFindsNestedFilesAndBackReturnsToIt() {
        populate()
        val controller = controller()
        controller.openPage(HomePage.Category(TypeFilter.IMAGES))
        val results = controller.state.value.categoryResults!!
        assertEquals(listOf("b.png", "deep.png"), results.hits.map { it.item.name })
        assertFalse(results.running)

        controller.openContainingFolder(results.hits.last())
        assertEquals(listOf("One", "child"), controller.state.value.folder?.trail?.map { it.name })

        controller.back()
        assertEquals(Destination.HOME, controller.state.value.destination)
        assertEquals(HomePage.Category(TypeFilter.IMAGES), controller.state.value.page)
        assertTrue(controller.back())
        assertNull(controller.state.value.page)
    }

    @Test
    fun searchRunsClearsAndRemembersText() {
        populate()
        val controller = controller()
        controller.setSearchQuery(SearchQuery(text = "DEEP"))
        assertEquals(listOf("deep.png"), controller.state.value.search.results?.hits?.map { it.item.name })

        controller.submitSearch()
        assertEquals(listOf("DEEP"), libraryStore.saved.searches)

        controller.setSearchQuery(SearchQuery())
        assertNull(controller.state.value.search.results)
    }

    @Test
    fun searchCanBeLimitedToTheCurrentFolder() {
        populate()
        val controller = controller()
        controller.openLocation(location)
        controller.openChild(child)
        controller.searchInCurrentFolder()
        controller.setSearchQuery(SearchQuery(text = "png"))
        assertEquals(listOf("deep.png"), controller.state.value.search.results?.hits?.map { it.item.name })
    }

    @Test
    fun favouritesAndRecentFilesAreSaved() {
        populate()
        val controller = controller()
        controller.openLocation(location)
        val hit = controller.hitFor(file("a.txt"))!!
        controller.toggleFavorite(hit)
        controller.recordOpened(hit)
        controller.recordOpened(hit)
        assertEquals(listOf("a.txt"), libraryStore.saved.favorites.map { it.name })
        assertEquals(1, libraryStore.saved.recent.size)
        controller.toggleFavorite(hit)
        assertTrue(libraryStore.saved.favorites.isEmpty())
    }

    @Test
    fun measuresAFolder() {
        populate()
        val controller = controller()
        controller.openLocation(location)
        controller.calculateSize(controller.hitFor(child)!!)
        val stats = controller.state.value.folderSize!!.stats
        assertEquals(10L, stats.bytes)
        assertEquals(1, stats.files)
        assertTrue(stats.isExact)
    }

    @Test
    fun settingsChangesAreSaved() {
        controller().updateSettings { it.copy(theme = ThemeMode.AMOLED) }
        assertEquals(ThemeMode.AMOLED, store.saved.theme)
        assertEquals(ThemeMode.AMOLED, controller().state.value.settings.theme)
    }
}

package com.fountainpdl.archives.app

import com.fountainpdl.archives.core.settings.AppSettings
import com.fountainpdl.archives.core.settings.SettingsStore
import com.fountainpdl.archives.core.settings.ThemeMode
import com.fountainpdl.archives.core.storage.FileItem
import com.fountainpdl.archives.core.storage.FileRef
import com.fountainpdl.archives.core.storage.ListResult
import com.fountainpdl.archives.core.storage.LocationKind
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
        val delayed = mutableMapOf<FileRef, CompletableDeferred<ListResult>>()
        var failure: Exception? = null

        override suspend fun snapshot() = snapshot

        override suspend fun list(folder: FileRef): ListResult {
            failure?.let { throw it }
            val pending = delayed[folder] ?: return ListResult.Success(emptyList())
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

    private val gateway = FakeGateway(StorageSnapshot(listOf(location)))
    private val store = MemoryStore()

    // Unconfined runs each launched block immediately, which keeps the test deterministic.
    private fun controller() = AppController(gateway, store, CoroutineScope(Dispatchers.Unconfined))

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

    @Test
    fun settingsChangesAreSaved() {
        controller().updateSettings { it.copy(theme = ThemeMode.AMOLED) }
        assertEquals(ThemeMode.AMOLED, store.saved.theme)
        assertEquals(ThemeMode.AMOLED, controller().state.value.settings.theme)
    }
}

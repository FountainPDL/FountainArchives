package com.fountainpdl.archives.app

import com.fountainpdl.archives.core.library.Library
import com.fountainpdl.archives.core.library.LibraryStore
import com.fountainpdl.archives.core.operations.ConflictChoice
import com.fountainpdl.archives.core.operations.ConflictDecision
import com.fountainpdl.archives.core.settings.AppSettings
import com.fountainpdl.archives.core.settings.SettingsStore
import com.fountainpdl.archives.platform.DesktopStorageGateway
import com.fountainpdl.archives.platform.PathFileBackend
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/** The selection, clipboard and queue wiring, on real folders. */
class AppOperationsTest {
    private val root: File = Files.createTempDirectory("fountain-app-ops").toFile()
    private val scope = CoroutineScope(Dispatchers.Default)

    private val settings = object : SettingsStore {
        override fun load() = AppSettings()
        override fun save(settings: AppSettings) = Unit
    }
    private val library = object : LibraryStore {
        override fun load() = Library()
        override fun save(library: Library) = Unit
    }
    private val controller = AppController(
        DesktopStorageGateway(root), settings, library, scope,
        computeDispatcher = Dispatchers.Unconfined, searchDelayMillis = 0, backend = PathFileBackend(),
    )

    @AfterTest
    fun cleanUp() {
        root.deleteRecursively()
    }

    private fun write(path: String, text: String) = File(root, path).apply { parentFile.mkdirs() }.writeText(text)

    private fun until(condition: (AppUiState) -> Boolean): AppUiState = runBlocking {
        withTimeout(15_000) { controller.state.first(condition) }
    }

    private fun openRoot() {
        until { it.storage.locations.isNotEmpty() }
        controller.openLocation(controller.state.value.storage.locations.first { it.id == "home" })
        until { it.folder?.listing is Listing.Done }
    }

    private fun names(): List<String> =
        (until { it.folder?.listing is Listing.Done }.folder!!.listing as Listing.Done).visible.map { it.name }

    private fun select(vararg names: String) {
        val items = (controller.state.value.folder!!.listing as Listing.Done).visible
        names.forEach { name -> controller.toggleSelected(items.first { it.name == name }) }
    }

    private fun enter(name: String) {
        controller.openChild((controller.state.value.folder!!.listing as Listing.Done).visible.first { it.name == name })
        until { it.folder?.trail?.last()?.name == name && it.folder.listing is Listing.Done }
    }

    @Test
    fun copyThenPasteIntoAnotherFolder() {
        write("a.txt", "A"); write("sub/keep.txt", "K")
        openRoot()
        select("a.txt")
        assertEquals(1, controller.state.value.selection.size)
        controller.copySelection()
        assertTrue(controller.state.value.selection.isEmpty())
        assertNotNull(controller.state.value.clipboard)
        enter("sub")
        controller.paste()
        until { it.jobs.isNotEmpty() && it.jobs.none { job -> job.active } }
        assertEquals("A", File(root, "sub/a.txt").readText())
        assertEquals("A", File(root, "a.txt").readText())
        until { s -> (s.folder?.listing as? Listing.Done)?.visible?.any { it.name == "a.txt" } == true }
    }

    @Test
    fun cutThenPasteMoves() {
        write("a.txt", "A"); write("sub/keep.txt", "K")
        openRoot()
        select("a.txt")
        controller.cutSelection()
        enter("sub")
        controller.paste()
        until { it.jobs.isNotEmpty() && it.jobs.none { job -> job.active } }
        assertFalse(File(root, "a.txt").exists())
        assertEquals("A", File(root, "sub/a.txt").readText())
        assertEquals(null, controller.state.value.clipboard)
    }

    @Test
    fun pastingIntoTheSameFolderIsRefusedForMove() {
        write("a.txt", "A")
        openRoot()
        select("a.txt")
        controller.cutSelection()
        controller.paste()
        assertNotNull(controller.state.value.notice)
        assertTrue(controller.state.value.jobs.isEmpty())
    }

    @Test
    fun conflictWaitsForAnAnswer() {
        write("a.txt", "new"); write("sub/a.txt", "old")
        openRoot()
        select("a.txt")
        controller.copySelection()
        enter("sub")
        controller.paste()
        val waiting = until { s -> s.jobs.any { it.conflict != null } }
        assertEquals("old", File(root, "sub/a.txt").readText())
        controller.resolveConflict(waiting.jobs.first().id, ConflictDecision(ConflictChoice.KEEP_BOTH))
        until { it.jobs.isNotEmpty() && it.jobs.none { job -> job.active } }
        assertEquals("old", File(root, "sub/a.txt").readText())
        assertEquals("new", File(root, "sub/a (1).txt").readText())
    }

    @Test
    fun deleteSelectionRemovesFiles() {
        write("a.txt", "A"); write("b.txt", "B")
        openRoot()
        select("a.txt")
        controller.deleteSelection()
        until { it.jobs.isNotEmpty() && it.jobs.none { job -> job.active } }
        assertFalse(File(root, "a.txt").exists())
        assertTrue(File(root, "b.txt").exists())
    }

    @Test
    fun renameAndCreateUpdateTheListing() {
        write("a.txt", "A")
        openRoot()
        controller.rename((controller.state.value.folder!!.listing as Listing.Done).visible.first(), "renamed.txt")
        until { s -> (s.folder?.listing as? Listing.Done)?.visible?.map { it.name } == listOf("renamed.txt") }
        controller.createFolder("Photos")
        until { s -> (s.folder?.listing as? Listing.Done)?.visible?.any { it.name == "Photos" } == true }
        assertTrue(File(root, "Photos").isDirectory)
    }

    @Test
    fun duplicateOrBadNamesAreRefused() {
        write("a.txt", "A")
        openRoot()
        assertNotNull(controller.nameProblem("A.TXT"))
        assertNotNull(controller.nameProblem("x/y"))
        assertEquals(null, controller.nameProblem("fresh"))
        controller.createFolder("a.txt")
        until { it.notice != null }
        assertFalse(File(root, "a.txt").isDirectory)
    }

    @Test
    fun backClearsSelectionFirst() {
        write("a.txt", "A")
        openRoot()
        select("a.txt")
        assertTrue(controller.back())
        assertTrue(controller.state.value.selection.isEmpty())
        assertEquals("Home", controller.state.value.folder?.trail?.first()?.name)
        assertEquals(listOf("a.txt"), names())
    }
}

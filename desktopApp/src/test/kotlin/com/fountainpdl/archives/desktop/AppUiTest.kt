package com.fountainpdl.archives.desktop

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import com.fountainpdl.archives.app.AppController
import com.fountainpdl.archives.core.library.Library
import com.fountainpdl.archives.core.library.LibraryStore
import com.fountainpdl.archives.core.model.PlatformInfo
import com.fountainpdl.archives.core.model.PlatformKind
import com.fountainpdl.archives.core.settings.AppSettings
import com.fountainpdl.archives.core.settings.SettingsStore
import com.fountainpdl.archives.core.settings.ThemeMode
import com.fountainpdl.archives.core.settings.ViewMode
import com.fountainpdl.archives.core.storage.FileItem
import com.fountainpdl.archives.core.storage.FileRef
import com.fountainpdl.archives.core.storage.ListResult
import com.fountainpdl.archives.core.storage.LocationKind
import com.fountainpdl.archives.core.storage.SpaceInfo
import com.fountainpdl.archives.core.storage.StorageGateway
import com.fountainpdl.archives.core.storage.StorageLocation
import com.fountainpdl.archives.core.storage.StorageSnapshot
import com.fountainpdl.archives.platform.DesktopStorageGateway
import com.fountainpdl.archives.platform.JvmArchiveService
import com.fountainpdl.archives.platform.PathFileBackend
import com.fountainpdl.archives.ui.FountainApp
import com.fountainpdl.archives.ui.PlatformActions
import com.fountainpdl.archives.ui.ThumbnailSource
import kotlin.test.Test
import java.io.File
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

/** Drives the real shared interface against in-memory storage. */
@OptIn(ExperimentalTestApi::class)
class AppUiTest {
    private val location =
        StorageLocation("test", "Test drive", LocationKind.HOME, FileRef.Path("/t"), SpaceInfo(2048, 1024))

    private val gateway = object : StorageGateway {
        override suspend fun snapshot() = StorageSnapshot(listOf(location))

        override suspend fun list(folder: FileRef): ListResult = ListResult.Success(
            if (folder == FileRef.Path("/t")) {
                listOf(
                    FileItem("Projects", FileRef.Path("/t/Projects"), true, null, null, false),
                    FileItem("notes.txt", FileRef.Path("/t/notes.txt"), false, 12, null, false),
                )
            } else {
                emptyList()
            },
        )
    }

    private val store = object : SettingsStore {
        var saved = AppSettings()
        override fun load() = saved
        override fun save(settings: AppSettings) {
            saved = settings
        }
    }

    private val library = object : LibraryStore {
        var saved = Library()
        override fun load() = saved
        override fun save(library: Library) {
            saved = library
        }
    }

    private val opened = mutableListOf<String>()

    private val actions = object : PlatformActions {
        override val canAddFolders = false
        override val thumbnails: ThumbnailSource? = null
        override fun openFile(item: FileItem): String? {
            opened.add(item.name)
            return null
        }
        override fun addFolder() = Unit
        override fun forgetFolder(location: StorageLocation) = Unit
        override fun requestFullAccess() = Unit
        override val canShare = false
        override fun share(items: List<FileItem>) = "no"
        override fun formatDateTime(millis: Long) = ""
    }

    @Test
    fun browsesFoldersAndChangesSettings() = runComposeUiTest {
        val controller = AppController(
            gateway, store, library, CoroutineScope(Dispatchers.Unconfined),
            computeDispatcher = Dispatchers.Unconfined, searchDelayMillis = 0,
        )
        setContent {
            FountainApp(controller, actions, PlatformInfo(PlatformKind.DESKTOP, "test"), "test")
        }

        onNodeWithText("2.0 KB", substring = true).assertExists()
        onNodeWithText("Test drive").performClick()
        onNodeWithText("notes.txt").assertExists()

        onNodeWithContentDescription("Actions for notes.txt").performClick()
        onNodeWithText("Details").performClick()
        onNodeWithText("12 B (12 bytes)").assertExists()
        onNodeWithText("Add to favourites").performScrollTo().performClick()
        onNodeWithText("Close").performClick()
        assertEquals(listOf("notes.txt"), library.saved.favorites.map { it.name })

        onNodeWithText("notes.txt").performClick()
        assertEquals(listOf("notes.txt"), opened)
        assertEquals(listOf("notes.txt"), library.saved.recent.map { it.name })

        onNodeWithText("Projects").performClick()
        onNodeWithText("This folder is empty.").assertExists()
        onNodeWithContentDescription("Back").performClick()

        onNodeWithContentDescription("Change view").performClick()
        onNodeWithText("Grid", substring = true).performClick()
        onNodeWithText("notes.txt").assertExists()
        assertEquals(ViewMode.GRID, store.saved.viewMode)

        onNodeWithTag("nav-SEARCH").performClick()
        onNodeWithTag("search-field").performTextInput("note")
        waitForIdle()
        onNodeWithText("Found: 1").assertExists()

        onNodeWithTag("nav-HOME").performClick()
        onNodeWithText("Documents").performScrollTo().performClick()
        waitForIdle()
        onNodeWithText("Found: 1").assertExists()
        onNodeWithContentDescription("Back").performClick()

        onNodeWithTag("nav-SETTINGS").performClick()
        onNodeWithText("AMOLED").performScrollTo().performClick()
        waitForIdle()
        assertEquals(ThemeMode.AMOLED, store.saved.theme)
    }

    @Test
    fun keepsTwoFoldersOpenInTabs() = runComposeUiTest {
        val controller = AppController(
            gateway, store, library, CoroutineScope(Dispatchers.Unconfined),
            computeDispatcher = Dispatchers.Unconfined, searchDelayMillis = 0,
        )
        setContent {
            FountainApp(controller, actions, PlatformInfo(PlatformKind.DESKTOP, "test"), "test")
        }
        onNodeWithText("Test drive").performClick()
        onNodeWithText("notes.txt").assertExists()

        controller.toggleTabStrip()
        onNodeWithTag("tab-new").performClick()
        assertEquals(2, controller.state.value.tabs.size)
        onNodeWithText("Projects").performClick()
        onNodeWithText("This folder is empty.").assertExists()

        onNodeWithTag("tab-0").performClick()
        onNodeWithText("notes.txt").assertExists()
        assertEquals(0, controller.state.value.activeTab)

        onNodeWithTag("tab-close-1").performClick()
        assertEquals(1, controller.state.value.tabs.size)
        onNodeWithText("notes.txt").assertExists()
    }

    @Test
    fun splitsTheScreenAndCopiesToTheOtherPane() = runComposeUiTest {
        val root = Files.createTempDirectory("fountain-ui-split").toFile()
        try {
            File(root, "a.txt").writeText("alpha")
            File(root, "dest").mkdirs()
            val controller = AppController(
                DesktopStorageGateway(root), store, library, CoroutineScope(Dispatchers.Default),
                computeDispatcher = Dispatchers.Unconfined, searchDelayMillis = 0, backend = PathFileBackend(),
            )
            setContent {
                FountainApp(controller, actions, PlatformInfo(PlatformKind.DESKTOP, "test"), "test")
            }
            waitUntil(timeoutMillis = 10_000) { controller.state.value.storage.locations.isNotEmpty() }
            controller.openLocation(controller.state.value.storage.locations.first { it.id == "home" })
            waitUntil(timeoutMillis = 10_000) { runCatching { onNodeWithText("a.txt").assertExists() }.isSuccess }

            controller.toggleTabStrip()
            onNodeWithTag("tab-split").performClick()
            assertEquals(2, controller.state.value.tabs.size)
            waitUntil(timeoutMillis = 10_000) { onAllNodesWithText("a.txt").fetchSemanticsNodes().size == 2 }
            onNodeWithTag("pane-active").assertExists()
            onNodeWithTag("pane-passive").assertExists()

            // The active (second) pane goes into "dest"; the first pane stays at the top.
            val dest = (controller.state.value.folder!!.listing as com.fountainpdl.archives.app.Listing.Done).visible.first { it.name == "dest" }
            controller.openChild(dest)
            controller.switchTab(0)
            waitUntil(timeoutMillis = 10_000) { controller.state.value.folder?.listing is com.fountainpdl.archives.app.Listing.Done }
            val a = (controller.state.value.folder!!.listing as com.fountainpdl.archives.app.Listing.Done).visible.first { it.name == "a.txt" }
            controller.toggleSelected(a)
            controller.sendToOtherPane(move = false)
            waitUntil(timeoutMillis = 10_000) { File(root, "dest/a.txt").exists() }
            assertTrue(File(root, "a.txt").exists())

            onNodeWithTag("tab-split").performClick()
            assertEquals(null, controller.state.value.splitTab)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun selectsAndDeletesAfterConfirmation() = runComposeUiTest {
        val root = Files.createTempDirectory("fountain-ui-ops").toFile()
        try {
            File(root, "doomed.txt").writeText("x")
            File(root, "kept.txt").writeText("y")
            val controller = AppController(
                DesktopStorageGateway(root), store, library, CoroutineScope(Dispatchers.Default),
                computeDispatcher = Dispatchers.Unconfined, searchDelayMillis = 0, backend = PathFileBackend(),
            )
            setContent {
                FountainApp(controller, actions, PlatformInfo(PlatformKind.DESKTOP, "test"), "test")
            }
            waitUntil(timeoutMillis = 10_000) { controller.state.value.storage.locations.isNotEmpty() }
            // The location's name also appears on the Home tab, so it is opened directly.
            controller.openLocation(controller.state.value.storage.locations.first { it.id == "home" })
            waitUntil(timeoutMillis = 10_000) { runCatching { onNodeWithText("doomed.txt").assertExists() }.isSuccess }

            onNodeWithText("doomed.txt").performTouchInput { longClick() }
            onNodeWithText("1 selected").assertExists()
            onNodeWithContentDescription("Delete").performClick()
            onNodeWithText("Delete \"doomed.txt\"?").assertExists()
            // Nothing is deleted until the person confirms.
            assertTrue(File(root, "doomed.txt").exists())
            onNodeWithTag("confirm-delete").performClick()
            waitUntil(timeoutMillis = 10_000) { !File(root, "doomed.txt").exists() }
            assertFalse(File(root, "doomed.txt").exists())
            assertTrue(File(root, "kept.txt").exists())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun opensAndExtractsAnArchive() = runComposeUiTest {
        val root = Files.createTempDirectory("fountain-ui-zip").toFile()
        try {
            java.util.zip.ZipOutputStream(File(root, "pack.zip").outputStream()).use { zip ->
                for ((name, text) in listOf("inner.txt" to "hello", "dir/x.txt" to "x", "../escape.txt" to "no")) {
                    zip.putNextEntry(java.util.zip.ZipEntry(name))
                    zip.write(text.toByteArray())
                    zip.closeEntry()
                }
            }
            val service = JvmArchiveService(File(root, ".cache"))
            val controller = AppController(
                DesktopStorageGateway(root), store, library, CoroutineScope(Dispatchers.Default),
                computeDispatcher = Dispatchers.Unconfined, searchDelayMillis = 0,
                backend = PathFileBackend(), archives = service, ioDispatcher = Dispatchers.IO,
            )
            setContent {
                FountainApp(controller, actions, PlatformInfo(PlatformKind.DESKTOP, "test"), "test")
            }
            waitUntil(timeoutMillis = 10_000) { controller.state.value.storage.locations.isNotEmpty() }
            controller.openLocation(controller.state.value.storage.locations.first { it.id == "home" })
            waitUntil(timeoutMillis = 10_000) { runCatching { onNodeWithText("pack.zip").assertExists() }.isSuccess }
            onNodeWithText("pack.zip").performClick()
            waitUntil(timeoutMillis = 10_000) { runCatching { onNodeWithText("inner.txt").assertExists() }.isSuccess }
            onNodeWithText("dir").assertExists()

            onNodeWithContentDescription("More actions").performClick()
            onNodeWithText("Extract here").performClick()
            // A file can exist a moment before its content is written, so wait for the content itself.
            waitUntil(timeoutMillis = 10_000) {
                runCatching { File(root, "pack/inner.txt").readText() == "hello" && File(root, "pack/dir/x.txt").readText() == "x" }.getOrDefault(false)
            }
            assertEquals("hello", File(root, "pack/inner.txt").readText())
            assertEquals("x", File(root, "pack/dir/x.txt").readText())
            assertFalse(File(root, "escape.txt").exists())
            assertFalse(File(root, "pack/escape.txt").exists())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun opensEditsAndSavesACodeFile() = runComposeUiTest {
        val root = Files.createTempDirectory("fountain-ui-edit").toFile()
        try {
            val file = File(root, "hello.kt")
            file.writeText("fun main() {}\n")
            val controller = AppController(
                DesktopStorageGateway(root), store, library, CoroutineScope(Dispatchers.Default),
                computeDispatcher = Dispatchers.Unconfined, searchDelayMillis = 0,
                backend = PathFileBackend(), archives = JvmArchiveService(File(root, ".cache")), ioDispatcher = Dispatchers.IO,
            )
            setContent {
                FountainApp(controller, actions, PlatformInfo(PlatformKind.DESKTOP, "test"), "test")
            }
            waitUntil(timeoutMillis = 10_000) { controller.state.value.storage.locations.isNotEmpty() }
            controller.openLocation(controller.state.value.storage.locations.first { it.id == "home" })
            waitUntil(timeoutMillis = 10_000) { runCatching { onNodeWithText("hello.kt").assertExists() }.isSuccess }
            onNodeWithText("hello.kt").performClick()
            waitUntil(timeoutMillis = 10_000) { runCatching { onNodeWithTag("editor").assertExists() }.isSuccess }
            // The language was recognised without being told.
            onNodeWithText("Kotlin").assertExists()

            onNodeWithTag("editor").performTextInput("// edited\n")
            waitUntil(timeoutMillis = 10_000) { runCatching { onNodeWithText("Not saved").assertExists() }.isSuccess }
            onNodeWithTag("viewer-save").performClick()
            waitUntil(timeoutMillis = 10_000) { file.readText().contains("// edited") }
            assertTrue(file.readText().contains("fun main() {}"))
            assertEquals(listOf("hello.kt"), root.list()!!.filter { !it.startsWith(".") })

            onNodeWithTag("viewer-back").performClick()
            waitUntil(timeoutMillis = 10_000) { runCatching { onNodeWithTag("viewer").assertDoesNotExist() }.isSuccess }
        } finally {
            root.deleteRecursively()
        }
    }
}

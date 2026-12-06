package com.fountainpdl.archives.desktop

import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.fountainpdl.archives.app.AppController
import com.fountainpdl.archives.core.model.PlatformInfo
import com.fountainpdl.archives.core.model.PlatformKind
import com.fountainpdl.archives.core.storage.FileItem
import com.fountainpdl.archives.core.storage.FileRef
import com.fountainpdl.archives.core.storage.StorageLocation
import com.fountainpdl.archives.platform.DesktopStorageGateway
import com.fountainpdl.archives.platform.DesktopThumbnails
import com.fountainpdl.archives.platform.FileLibraryStore
import com.fountainpdl.archives.platform.FileSettingsStore
import com.fountainpdl.archives.platform.JvmArchiveService
import com.fountainpdl.archives.platform.PathFileBackend
import com.fountainpdl.archives.ui.FountainApp
import com.fountainpdl.archives.ui.PlatformActions
import com.fountainpdl.archives.ui.appIconPainter
import java.awt.Desktop
import java.io.File
import kotlin.concurrent.thread

fun main() = application {
    val platform = PlatformInfo(
        kind = PlatformKind.DESKTOP,
        osDescription = "${System.getProperty("os.name")} ${System.getProperty("os.version")}",
    )
    val scope = rememberCoroutineScope()
    val controller = remember {
        val directory = settingsDirectory()
        val archiveService = JvmArchiveService(java.nio.file.Files.createTempDirectory("fountain-archives").toFile())
        Runtime.getRuntime().addShutdownHook(Thread { archiveService.clearCache() })
        AppController(
            storage = DesktopStorageGateway(),
            settingsStore = FileSettingsStore(File(directory, "settings.properties")),
            libraryStore = FileLibraryStore(File(directory, "library.properties")),
            scope = scope,
            backend = PathFileBackend(),
            archives = archiveService,
            ioDispatcher = kotlinx.coroutines.Dispatchers.IO,
        )
    }

    Window(
        onCloseRequest = ::exitApplication,
        title = "Fountain Archives",
        icon = appIconPainter(),
        state = rememberWindowState(size = DpSize(1000.dp, 720.dp)),
    ) {
        FountainApp(
            controller = controller,
            actions = DesktopActions,
            platform = platform,
            versionName = System.getProperty("fountain.version") ?: "development",
        )
    }
}

/** Desktop apps already read what the user can read, so there is no access to request. */
private object DesktopActions : PlatformActions {
    override val canAddFolders = false

    override fun addFolder() = Unit

    override fun forgetFolder(location: StorageLocation) = Unit

    override fun requestFullAccess() = Unit

    override val thumbnails = DesktopThumbnails()

    override fun openFile(item: FileItem): String? {
        val ref = item.ref as? FileRef.Path ?: return "This item cannot be opened on desktop"
        val file = File(ref.path)
        val extension = file.extension.lowercase()
        // The desktop "open" action would run these, and the app never executes files.
        if (extension in EXECUTABLE_EXTENSIONS) return "For safety, programs and scripts are not run from here."
        if (!file.isFile) return "The file no longer exists."
        if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
            return "This system does not support opening files from the app."
        }
        // Some systems block until the other program has started.
        thread(isDaemon = true) {
            runCatching { Desktop.getDesktop().open(file) }
                .onFailure { System.err.println("Could not open ${file.name}: ${it.message}") }
        }
        return null
    }

    override val canShare = false

    override fun share(items: List<FileItem>) = "Sharing is not available on desktop."

    override fun formatDateTime(millis: Long) = com.fountainpdl.archives.platform.formatDateTime(millis)
}

private val EXECUTABLE_EXTENSIONS = setOf(
    "exe", "com", "bat", "cmd", "msi", "msp", "scr", "pif", "cpl", "ps1", "vb", "vbs", "vbe", "js", "jse",
    "wsf", "wsh", "hta", "reg", "lnk", "url", "jar", "jnlp", "sh", "bash", "zsh", "csh", "run", "bin",
    "desktop", "appimage", "app", "command", "tool", "workflow", "scpt", "terminal", "py", "pl", "rb",
)

private fun settingsDirectory(): File {
    val home = System.getProperty("user.home")
    val os = System.getProperty("os.name").lowercase()
    val base = when {
        "win" in os && !os.startsWith("darwin") -> System.getenv("APPDATA") ?: "$home/AppData/Roaming"
        "mac" in os -> "$home/Library/Application Support"
        else -> System.getenv("XDG_CONFIG_HOME")?.takeIf { it.isNotBlank() } ?: "$home/.config"
    }
    return File(base, "FountainArchives")
}

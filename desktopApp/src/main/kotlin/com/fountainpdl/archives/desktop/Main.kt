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
import com.fountainpdl.archives.core.storage.StorageLocation
import com.fountainpdl.archives.platform.DesktopStorageGateway
import com.fountainpdl.archives.platform.FileSettingsStore
import com.fountainpdl.archives.ui.FountainApp
import com.fountainpdl.archives.ui.PlatformActions
import com.fountainpdl.archives.ui.brandPainter
import java.io.File

fun main() = application {
    val platform = PlatformInfo(
        kind = PlatformKind.DESKTOP,
        osDescription = "${System.getProperty("os.name")} ${System.getProperty("os.version")}",
    )
    val scope = rememberCoroutineScope()
    val controller = remember { AppController(DesktopStorageGateway(), FileSettingsStore(settingsFile()), scope) }

    Window(
        onCloseRequest = ::exitApplication,
        title = "Fountain Archives",
        icon = brandPainter(),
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

    override fun formatDateTime(millis: Long) = com.fountainpdl.archives.platform.formatDateTime(millis)
}

private fun settingsFile(): File {
    val home = System.getProperty("user.home")
    val os = System.getProperty("os.name").lowercase()
    val base = when {
        "win" in os && !os.startsWith("darwin") -> System.getenv("APPDATA") ?: "$home/AppData/Roaming"
        "mac" in os -> "$home/Library/Application Support"
        else -> System.getenv("XDG_CONFIG_HOME")?.takeIf { it.isNotBlank() } ?: "$home/.config"
    }
    return File(base, "FountainArchives/settings.properties")
}

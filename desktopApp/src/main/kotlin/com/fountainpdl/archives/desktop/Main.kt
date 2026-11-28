package com.fountainpdl.archives.desktop

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.fountainpdl.archives.core.model.PlatformInfo
import com.fountainpdl.archives.core.model.PlatformKind
import com.fountainpdl.archives.ui.FountainApp
import com.fountainpdl.archives.ui.brandPainter

fun main() = application {
    val platform = PlatformInfo(
        kind = PlatformKind.DESKTOP,
        osDescription = "${System.getProperty("os.name")} ${System.getProperty("os.version")}",
    )
    Window(
        onCloseRequest = ::exitApplication,
        title = "Fountain Archives",
        icon = brandPainter(),
        state = rememberWindowState(size = DpSize(1000.dp, 720.dp)),
    ) {
        FountainApp(
            platform = platform,
            versionName = System.getProperty("fountain.version") ?: "development",
        )
    }
}

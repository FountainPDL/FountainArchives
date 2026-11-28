package com.fountainpdl.archives

import androidx.compose.ui.window.ComposeUIViewController
import com.fountainpdl.archives.core.model.PlatformInfo
import com.fountainpdl.archives.core.model.PlatformKind
import com.fountainpdl.archives.ui.FountainApp
import platform.UIKit.UIDevice
import platform.UIKit.UIViewController

/** Entry point for a future Xcode host app. No Xcode project is included yet. */
fun mainViewController(versionName: String): UIViewController = ComposeUIViewController {
    FountainApp(
        platform = PlatformInfo(
            kind = PlatformKind.IOS,
            osDescription = "${UIDevice.currentDevice.systemName} ${UIDevice.currentDevice.systemVersion}",
        ),
        versionName = versionName,
    )
}

package com.fountainpdl.archives

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.fountainpdl.archives.core.model.PlatformInfo
import com.fountainpdl.archives.core.model.PlatformKind
import com.fountainpdl.archives.ui.FountainApp

class MainActivity : ComponentActivity() {
    private val viewModel: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val platform = PlatformInfo(
            kind = PlatformKind.ANDROID,
            osDescription = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
        )
        val version = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
        val controller = viewModel.controller
        // Result launchers must be registered before the activity is started.
        val platformActions = AndroidActions(this) { controller.reloadStorage() }

        setContent {
            val state by controller.state.collectAsState()
            BackHandler(enabled = state.canGoBack) { controller.back() }
            FountainApp(
                controller = controller,
                actions = platformActions,
                platform = platform,
                versionName = version,
                onDarkThemeChanged = ::applySystemBarStyle,
            )
        }
    }

    override fun onResume() {
        super.onResume()
        // Access and storage volumes can change while the app is in the background.
        viewModel.controller.reloadStorage()
    }

    /** Keeps status and navigation bar icons readable when the in-app theme differs from the system. */
    private fun applySystemBarStyle(dark: Boolean) {
        val style = if (dark) {
            SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        }
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }
}

package com.fountainpdl.archives.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.fountainpdl.archives.app.AppController
import com.fountainpdl.archives.app.AppUiState
import com.fountainpdl.archives.app.Destination
import com.fountainpdl.archives.core.model.PlatformInfo

private val RAIL_MIN_WIDTH = 600.dp

private fun Destination.icon(): ImageVector = when (this) {
    Destination.HOME -> FountainIcons.Home
    Destination.BROWSE -> FountainIcons.Folder
    Destination.SEARCH -> FountainIcons.Search
    Destination.SETTINGS -> FountainIcons.Settings
}

/** Root of the shared interface: bottom bar on narrow windows, side rail on wide ones. */
@Composable
fun FountainApp(
    controller: AppController,
    actions: PlatformActions,
    platform: PlatformInfo,
    versionName: String,
    onDarkThemeChanged: (Boolean) -> Unit = {},
) {
    val state by controller.state.collectAsState()
    val systemDark = isSystemInDarkTheme()
    val dark = state.settings.theme.isDark(systemDark)

    LaunchedEffect(dark) { onDarkThemeChanged(dark) }

    val host = remember(controller, actions) {
        ItemHost(controller, actions, actions.thumbnails?.let { ThumbnailCache(it) })
    }
    // Keeps each screen's scroll position while moving around.
    val screenStates = rememberSaveableStateHolder()

    MaterialTheme(colorScheme = fountainColorScheme(state.settings.theme, state.settings.accent, systemDark)) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            BoxWithConstraints {
                val wide = maxWidth >= RAIL_MIN_WIDTH
                val screen: @Composable () -> Unit = {
                    AnimatedContent(
                        targetState = state,
                        contentKey = ::screenKey,
                        transitionSpec = { screenTransition(initialState, targetState) },
                        label = "screen",
                        modifier = Modifier.fillMaxSize(),
                    ) { shown ->
                        // A screen that is animating out keeps drawing the state it had.
                        screenStates.SaveableStateProvider(screenKey(shown)) {
                            Screen(shown, host, platform, versionName)
                        }
                    }
                }
                if (wide) {
                    Row(Modifier.fillMaxSize()) {
                        NavigationRail {
                            Destination.entries.forEach { destination ->
                                NavigationRailItem(
                                    selected = state.destination == destination,
                                    onClick = { controller.navigate(destination) },
                                    icon = { Icon(destination.icon(), contentDescription = null) },
                                    label = { Text(destination.label) },
                                    modifier = Modifier.testTag("nav-${destination.name}"),
                                )
                            }
                        }
                        Column(
                            Modifier.weight(1f).windowInsetsPadding(
                                WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.End),
                            ),
                        ) {
                            Box(Modifier.weight(1f)) { screen() }
                            OperationsBar(state, host)
                        }
                    }
                } else {
                    Column(Modifier.fillMaxSize()) {
                        Box(
                            Modifier.weight(1f).fillMaxWidth().windowInsetsPadding(
                                WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                            ),
                        ) { screen() }
                        OperationsBar(state, host)
                        NavigationBar {
                            Destination.entries.forEach { destination ->
                                NavigationBarItem(
                                    selected = state.destination == destination,
                                    onClick = { controller.navigate(destination) },
                                    icon = { Icon(destination.icon(), contentDescription = null) },
                                    label = { Text(destination.label) },
                                    modifier = Modifier.testTag("nav-${destination.name}"),
                                )
                            }
                        }
                    }
                }
            }
            ItemDialogs(state, host)
            state.viewer?.let { ViewerScreen(it, host) }
            state.checksum?.let { ChecksumDialog(it, host.controller) }
        }
    }
}

@Composable
private fun Screen(state: AppUiState, host: ItemHost, platform: PlatformInfo, versionName: String) {
    when (state.destination) {
        Destination.HOME -> state.page.let { page ->
            if (page == null) HomeScreen(state, host) else HomePageScreen(page, state, host)
        }
        Destination.BROWSE -> BrowseScreen(state, host)
        Destination.SEARCH -> SearchScreen(state, host)
        Destination.SETTINGS -> SettingsScreen(state, host.controller, host.actions, platform, versionName)
    }
}

package com.fountainpdl.archives.ui

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import com.fountainpdl.archives.app.AppUiState
import com.fountainpdl.archives.app.Destination

/** Identifies a screen. A change of key is animated; other state changes update in place. */
internal fun screenKey(state: AppUiState): String = when (state.destination) {
    Destination.HOME -> "home/${state.page ?: ""}"
    Destination.BROWSE -> if (state.archive != null) "archive/${state.archive.levels.size}" else state.folder?.let { folder ->
        "browse/${folder.locationId}/${folder.trail.size}/${folder.trail.last().ref.key}"
    } ?: "browse"
    Destination.SEARCH -> "search"
    Destination.SETTINGS -> "settings"
}

private fun depth(state: AppUiState): Int = when (state.destination) {
    Destination.HOME -> if (state.page == null) 0 else 1
    Destination.BROWSE -> (state.folder?.trail?.size ?: 0) + (state.archive?.let { 100 + it.levels.size } ?: 0)
    Destination.SEARCH, Destination.SETTINGS -> 0
}

/** Tabs cross-fade; moving deeper or back within a tab slides in that direction. */
internal fun screenTransition(from: AppUiState, to: AppUiState): ContentTransform {
    if (from.destination != to.destination) {
        return fadeIn(tween(210, delayMillis = 60)) togetherWith fadeOut(tween(90))
    }
    val direction = if (depth(to) >= depth(from)) 1 else -1
    val movement = tween<androidx.compose.ui.unit.IntOffset>(280, easing = FastOutSlowInEasing)
    val enter = slideInHorizontally(movement) { width -> direction * width / 5 } +
        fadeIn(tween(220, delayMillis = 40))
    val exit = slideOutHorizontally(movement) { width -> -direction * width / 5 } + fadeOut(tween(110))
    return enter togetherWith exit
}

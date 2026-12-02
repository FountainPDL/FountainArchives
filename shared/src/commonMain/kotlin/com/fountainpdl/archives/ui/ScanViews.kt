package com.fountainpdl.archives.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.fountainpdl.archives.app.AppUiState
import com.fountainpdl.archives.app.HomePage
import com.fountainpdl.archives.core.library.SavedEntry
import com.fountainpdl.archives.core.storage.FullAccess
import com.fountainpdl.archives.core.storage.ScanProgress

/** Live results of a storage scan, with its progress and limitations. */
@Composable
internal fun ScanResults(
    progress: ScanProgress,
    state: AppUiState,
    host: ItemHost,
    emptyText: String,
    onStop: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        if (progress.running) LinearProgressIndicator(Modifier.fillMaxWidth())
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val found = "Found: ${progress.hits.size}"
            SupportingText(
                if (progress.running) "$found  ·  Folders scanned: ${progress.foldersScanned}" else found,
                Modifier.weight(1f),
            )
            if (progress.running) TextButton(onClick = onStop) { Text("Stop") }
        }
        if (!progress.running) {
            val notes = listOfNotNull(
                "The scan stopped early, so results are incomplete.".takeIf { progress.truncated },
                "Folders that could not be fully read: ${progress.unreadableFolders}"
                    .takeIf { progress.unreadableFolders > 0 },
                "Only folders you have allowed were searched.".takeIf {
                    state.storage.fullAccess == FullAccess.NOT_GRANTED
                },
            )
            notes.forEach { SupportingText(it, Modifier.padding(horizontal = 16.dp, vertical = 2.dp)) }
        }
        if (progress.hits.isEmpty() && !progress.running) {
            Text(emptyText, Modifier.fillMaxWidth().padding(24.dp), textAlign = TextAlign.Center)
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                items(progress.hits, key = { it.item.ref.key }) { hit -> HitRow(hit, state, host) }
            }
        }
    }
}

@Composable
internal fun HomePageScreen(page: HomePage, state: AppUiState, host: ItemHost) {
    val controller = host.controller
    Column(Modifier.fillMaxSize()) {
        when (page) {
            is HomePage.Category -> {
                ScreenHeader(page.type.label, onBack = { controller.back() }) {
                    IconAction(FountainIcons.Refresh, "Scan again", onClick = controller::rescanCategory)
                }
                if (state.storage.fullAccess == FullAccess.NOT_GRANTED) {
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        AccessButtons(host.actions, showFullAccess = true)
                    }
                }
                state.categoryResults?.let {
                    ScanResults(
                        it, state, host,
                        "No ${page.type.label.lowercase()} were found.",
                        controller::stopCategoryScan,
                    )
                }
            }
            HomePage.Favorites -> SavedList(
                "Favourites", state.library.favorites, state, host,
                "Add favourites from an item's details. Long press an item to open them.",
                onClear = null,
            )
            HomePage.Recent -> SavedList(
                "Recently opened", state.library.recent, state, host,
                "Files you open from Fountain Archives appear here.",
                onClear = controller::clearRecent,
            )
        }
    }
}

@Composable
private fun SavedList(
    title: String,
    entries: List<SavedEntry>,
    state: AppUiState,
    host: ItemHost,
    emptyText: String,
    onClear: (() -> Unit)?,
) {
    ScreenHeader(title, onBack = { host.controller.back() }) {
        if (onClear != null && entries.isNotEmpty()) TextButton(onClick = onClear) { Text("Clear") }
    }
    if (entries.isEmpty()) {
        Text(emptyText, Modifier.fillMaxWidth().padding(24.dp), textAlign = TextAlign.Center)
    } else {
        LazyColumn(
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.Top,
        ) {
            items(entries, key = { it.ref.key }) { entry -> HitRow(entry.toHit(), state, host) }
        }
    }
}

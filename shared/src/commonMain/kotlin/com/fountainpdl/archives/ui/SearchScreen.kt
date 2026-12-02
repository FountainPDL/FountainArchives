package com.fountainpdl.archives.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.fountainpdl.archives.app.AppUiState
import com.fountainpdl.archives.core.storage.AgeFilter
import com.fountainpdl.archives.core.storage.SizeFilter
import com.fountainpdl.archives.core.storage.TypeFilter

@Composable
internal fun SearchScreen(state: AppUiState, host: ItemHost) {
    val controller = host.controller
    val query = state.search.query
    // Held locally so the cursor never waits for a state round trip.
    var text by remember { mutableStateOf(query.text) }
    val focus = LocalFocusManager.current

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Search")
        OutlinedTextField(
            value = text,
            onValueChange = {
                text = it
                controller.setSearchQuery(query.copy(text = it))
            },
            placeholder = { Text("File or folder name") },
            leadingIcon = { Icon(FountainIcons.Search, contentDescription = null) },
            trailingIcon = if (text.isEmpty()) {
                null
            } else {
                {
                    IconAction(FountainIcons.Remove, "Clear search text") {
                        text = ""
                        controller.setSearchQuery(query.copy(text = ""))
                    }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = {
                focus.clearFocus()
                controller.submitSearch()
            }),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("search-field"),
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ChoiceChip(TypeFilter.entries, query.type, { it.label }, query.type != TypeFilter.ALL) {
                controller.setSearchQuery(query.copy(text = text, type = it))
            }
            ChoiceChip(SizeFilter.entries, query.size, { it.label }, query.size != SizeFilter.ANY) {
                controller.setSearchQuery(query.copy(text = text, size = it))
            }
            ChoiceChip(AgeFilter.entries, query.age, { it.label }, query.age != AgeFilter.ANY) {
                controller.setSearchQuery(query.copy(text = text, age = it))
            }
        }
        state.search.scope?.let { scope ->
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                SupportingText("Searching in ${scope.trail.last().name}", Modifier.weight(1f))
                TextButton(onClick = controller::searchEverywhere) { Text("Search everywhere") }
            }
        }

        val results = state.search.results
        when {
            results != null -> ScanResults(results, state, host, "Nothing matched.", controller::stopSearch)
            query.isEmpty -> History(state, host) {
                text = it
                controller.setSearchQuery(query.copy(text = it))
            }
        }
    }
}

@Composable
private fun History(state: AppUiState, host: ItemHost, onPick: (String) -> Unit) {
    if (state.library.searches.isEmpty()) {
        Text(
            "Search file and folder names in the places you have allowed.",
            Modifier.fillMaxWidth().padding(24.dp),
            textAlign = TextAlign.Center,
        )
        return
    }
    Row(Modifier.padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { SectionTitle("Recent searches") }
        TextButton(onClick = host.controller::clearSearchHistory) { Text("Clear") }
    }
    LazyColumn {
        items(state.library.searches, key = { it }) { past ->
            Row(
                modifier = Modifier.fillMaxWidth().clickable { onPick(past) }.heightIn(min = 48.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(FountainIcons.Clock, contentDescription = null)
                Text(past, Modifier.padding(start = 16.dp))
            }
        }
    }
}

@Composable
private fun <T> ChoiceChip(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    active: Boolean,
    onSelect: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(selected = active, onClick = { open = true }, label = { Text(label(selected)) })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text((if (option == selected) "✓  " else "     ") + label(option)) },
                    onClick = {
                        open = false
                        onSelect(option)
                    },
                )
            }
        }
    }
}

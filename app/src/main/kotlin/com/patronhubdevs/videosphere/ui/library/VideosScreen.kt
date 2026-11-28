package com.patronhubdevs.videosphere.ui.library

import com.patronhubdevs.videosphere.ui.components.DrawerMenuButton
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.patronhubdevs.videosphere.core.model.SortDirection
import com.patronhubdevs.videosphere.core.model.SortField
import com.patronhubdevs.videosphere.core.model.SortOrder
import com.patronhubdevs.videosphere.ui.AppViewModel
import com.patronhubdevs.videosphere.ui.components.EmptyState
import com.patronhubdevs.videosphere.ui.components.LoadingState
import com.patronhubdevs.videosphere.ui.components.PermissionCard

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideosScreen(vm: AppViewModel, onRequestPermission: () -> Unit, onPickFolder: () -> Unit) {
    val videos by vm.videos.collectAsState()
    val settings by vm.settings.collectAsState()
    val search by vm.search.collectAsState()
    val refreshing by vm.refreshing.collectAsState()
    val pending by vm.pendingMetadata.collectAsState()
    val hasAccess by vm.hasVideoAccess.collectAsState()
    var sortMenu by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { DrawerMenuButton() },
                title = {
                    if (searching) {
                        OutlinedTextField(
                            search, { vm.search.value = it }, singleLine = true, placeholder = { Text("Search videos") },
                            modifier = Modifier.fillMaxWidth().padding(end = 8.dp),
                        )
                    } else Text("Videos")
                },
                actions = {
                    IconButton({ searching = !searching; if (!searching) vm.search.value = "" }) {
                        Icon(if (searching) Icons.Rounded.Close else Icons.Rounded.Search, if (searching) "Close search" else "Search")
                    }
                    Box {
                        IconButton({ sortMenu = true }) { Icon(Icons.AutoMirrored.Rounded.Sort, "Sort") }
                        DropdownMenu(sortMenu, { sortMenu = false }) {
                            SortField.entries.forEach { f ->
                                val current = settings.sort
                                val selected = current.field == f
                                DropdownMenuItem(
                                    text = { Text(sortLabel(f) + if (selected) (if (current.direction == SortDirection.ASC) "  ↑" else "  ↓") else "") },
                                    onClick = {
                                        vm.updateSettings {
                                            val dir = if (selected && it.sort.direction == SortDirection.DESC) SortDirection.ASC
                                            else if (selected) SortDirection.DESC
                                            else if (f == SortField.NAME) SortDirection.ASC else SortDirection.DESC
                                            it.copy(sort = SortOrder(f, dir))
                                        }
                                        sortMenu = false
                                    },
                                )
                            }
                        }
                    }
                    IconButton({ vm.updateSettings { it.copy(gridLayout = !it.gridLayout) } }) {
                        Icon(if (settings.gridLayout) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.GridView, "Switch layout")
                    }
                    IconButton(vm::refresh, enabled = !refreshing) { Icon(Icons.Rounded.Refresh, "Refresh library") }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (refreshing || pending > 0) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (!hasAccess || vm.partialAccess) PermissionCard(vm.partialAccess, onRequestPermission, onPickFolder)
            val list = videos
            when {
                list == null -> LoadingState()
                list.isEmpty() && search.isNotBlank() -> EmptyState(Icons.Rounded.Search, "No matches", "Nothing matches \"$search\".")
                list.isEmpty() -> EmptyState(
                    Icons.Rounded.Movie, "No videos yet",
                    if (hasAccess) "No videos were found. Pull a refresh or add a folder in the Folders tab." else "Grant access or choose a folder to build your library.",
                )
                else -> VideoListWithActions(vm, list, settings.gridLayout, Modifier.fillMaxSize())
            }
        }
    }
}

private fun sortLabel(f: SortField) = when (f) {
    SortField.NAME -> "Name"
    SortField.SIZE -> "Size"
    SortField.DATE -> "Date"
    SortField.DURATION -> "Duration"
}

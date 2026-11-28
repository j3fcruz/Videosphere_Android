package com.patronhubdevs.videosphere.ui.playlists

import com.patronhubdevs.videosphere.ui.components.DrawerMenuButton
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.patronhubdevs.videosphere.ui.AppViewModel
import com.patronhubdevs.videosphere.ui.components.EmptyState
import com.patronhubdevs.videosphere.ui.components.LoadingState
import com.patronhubdevs.videosphere.ui.library.NameDialog
import com.patronhubdevs.videosphere.ui.library.VideoListWithActions

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistsScreen(vm: AppViewModel, onOpen: () -> Unit) {
    val playlists by vm.playlists.collectAsState()
    var creating by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Playlists") },
                navigationIcon = { DrawerMenuButton() },
                actions = { IconButton({ creating = true }) { Icon(Icons.Rounded.Add, "New playlist") } },
            )
        },
    ) { padding ->
        val list = playlists
        when {
            list == null -> LoadingState(Modifier.padding(padding))
            list.isEmpty() -> EmptyState(
                Icons.AutoMirrored.Rounded.PlaylistPlay, "No playlists", "Create a playlist, then add videos from any video's long-press menu.",
                Modifier.padding(padding), actionLabel = "New playlist", onAction = { creating = true },
            )
            else -> LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                items(list, key = { it.id }) { p ->
                    ListItem(
                        headlineContent = { Text(p.name) },
                        supportingContent = { Text("${p.itemCount} videos") },
                        leadingContent = { Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, null) },
                        modifier = Modifier.clickable { vm.selectedPlaylist.value = p; onOpen() },
                    )
                }
            }
        }
    }
    if (creating) NameDialog("New playlist", "", "Create", { creating = false }) { vm.createPlaylist(it) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistDetailScreen(vm: AppViewModel, onBack: () -> Unit) {
    val selected by vm.selectedPlaylist.collectAsState()
    val p = selected
    if (p == null) { LaunchedEffect(Unit) { onBack() }; return }
    val live by vm.playlists.collectAsState()
    val current = live?.firstOrNull { it.id == p.id }
    if (live != null && current == null) { LaunchedEffect(Unit) { onBack() }; return } // deleted
    val name = current?.name ?: p.name
    val videosFlow = remember(p.id) { vm.playlistVideos(p.id) }
    val videos by videosFlow.collectAsState(initial = null)
    val settings by vm.settings.collectAsState()
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(name) },
                navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
                actions = {
                    IconButton({ renaming = true }) { Icon(Icons.Rounded.Edit, "Rename playlist") }
                    IconButton({ confirmDelete = true }) { Icon(Icons.Rounded.Delete, "Delete playlist") }
                },
            )
        },
    ) { padding ->
        val list = videos
        when {
            list == null -> LoadingState(Modifier.padding(padding))
            list.isEmpty() -> EmptyState(Icons.AutoMirrored.Rounded.PlaylistPlay, "Empty playlist", "Add videos from their long-press menu.", Modifier.padding(padding))
            else -> VideoListWithActions(
                vm, list, settings.gridLayout, Modifier.fillMaxSize(), contentPadding = padding,
                extraLabel = "Remove from playlist", onExtra = { vm.removeFromPlaylist(p.id, it) },
            )
        }
    }
    if (renaming) NameDialog("Rename playlist", name, "Rename", { renaming = false }) { vm.renamePlaylist(p.id, it) }
    if (confirmDelete) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete \"$name\"?") },
            text = { Text("The videos themselves are not deleted.") },
            confirmButton = { androidx.compose.material3.TextButton({ vm.deletePlaylist(p.id); confirmDelete = false }) { Text("Delete") } },
            dismissButton = { androidx.compose.material3.TextButton({ confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

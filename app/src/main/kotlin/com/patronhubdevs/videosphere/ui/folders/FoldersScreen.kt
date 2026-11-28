package com.patronhubdevs.videosphere.ui.folders

import com.patronhubdevs.videosphere.ui.components.DrawerMenuButton
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.patronhubdevs.videosphere.core.format.TimeFormat
import com.patronhubdevs.videosphere.ui.AppViewModel
import com.patronhubdevs.videosphere.ui.components.EmptyState
import com.patronhubdevs.videosphere.ui.components.LoadingState
import com.patronhubdevs.videosphere.ui.library.VideoListWithActions

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoldersScreen(vm: AppViewModel, onOpenFolder: () -> Unit, onPickFolder: () -> Unit) {
    val context = LocalContext.current
    val folders by vm.folders.collectAsState()
    val roots by vm.safRoots.collectAsState()
    var showHidden by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Folders") },
                navigationIcon = { DrawerMenuButton() },
                actions = {
                    IconButton({ showHidden = !showHidden }) {
                        Icon(if (showHidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff, if (showHidden) "Hide hidden folders" else "Show hidden folders")
                    }
                    IconButton(onPickFolder) { Icon(Icons.Rounded.Add, "Add a folder") }
                },
            )
        },
    ) { padding ->
        val list = folders
        if (list == null) { LoadingState(Modifier.padding(padding)); return@Scaffold }
        val shown = list.filter { showHidden || !it.isHidden }
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            if (roots.isNotEmpty()) {
                item { Text("Added locations", Modifier.padding(16.dp, 8.dp), style = MaterialTheme.typography.titleSmall) }
                items(roots, key = { it.treeUri }) { r ->
                    ListItem(
                        headlineContent = { Text(r.label) },
                        supportingContent = { Text("Added via folder picker") },
                        leadingContent = { Icon(Icons.Rounded.Folder, null) },
                        trailingContent = { IconButton({ vm.removeStorageRoot(context, r) }) { Icon(Icons.Rounded.Close, "Remove ${r.label}") } },
                    )
                }
                item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }
            }
            if (shown.isEmpty()) {
                item { EmptyState(Icons.Rounded.Folder, "No folders", "Folders with videos appear here. Use + to add one without granting broad access.", Modifier.padding(top = 32.dp)) }
            }
            items(shown, key = { it.key }) { f ->
                ListItem(
                    headlineContent = { Text(f.name) },
                    supportingContent = { Text("${f.videoCount} videos · ${TimeFormat.bytes(f.totalBytes)}") },
                    leadingContent = { Icon(Icons.Rounded.Folder, null) },
                    trailingContent = {
                        Switch(
                            checked = f.isHidden, onCheckedChange = { vm.hideFolder(f, it) },
                            modifier = Modifier.semantics { contentDescription = "Hide folder ${f.name}" },
                        )
                    },
                    modifier = Modifier.clickable { vm.selectedFolder.value = f; onOpenFolder() },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderDetailScreen(vm: AppViewModel, onBack: () -> Unit) {
    val folder by vm.selectedFolder.collectAsState()
    val f = folder
    if (f == null) { LaunchedEffect(Unit) { onBack() }; return }
    val videosFlow = remember(f.key, f.isHidden) { vm.folderVideos(f) }
    val videos by videosFlow.collectAsState(initial = null)
    val settings by vm.settings.collectAsState()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(f.name) },
                navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        val list = videos
        when {
            list == null -> LoadingState(Modifier.padding(padding))
            list.isEmpty() -> EmptyState(Icons.Rounded.Folder, "Empty folder", "No videos here.", Modifier.padding(padding))
            else -> VideoListWithActions(vm, list, settings.gridLayout, Modifier.fillMaxSize(), contentPadding = padding)
        }
    }
}

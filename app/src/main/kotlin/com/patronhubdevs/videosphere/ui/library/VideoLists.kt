package com.patronhubdevs.videosphere.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.patronhubdevs.videosphere.core.format.TimeFormat
import com.patronhubdevs.videosphere.core.model.Video
import com.patronhubdevs.videosphere.ui.AppViewModel
import com.patronhubdevs.videosphere.ui.components.VideoActionsSheet
import com.patronhubdevs.videosphere.ui.components.VideoCollection
import java.text.DateFormat
import java.util.Date

/**
 * Video grid/list with the long-press actions sheet, "add to playlist" picker and info dialog wired up.
 * Shared by Videos, Folder detail, Favorites and Playlist detail so behaviour stays identical everywhere.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoListWithActions(
    vm: AppViewModel,
    videos: List<Video>,
    grid: Boolean,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    extraLabel: String? = null,
    onExtra: ((Video) -> Unit)? = null,
) {
    val context = LocalContext.current
    val favorites by vm.favoriteUris.collectAsState()
    val playlists by vm.playlists.collectAsState()
    var actions by remember { mutableStateOf<Video?>(null) }
    var picking by remember { mutableStateOf<Video?>(null) }
    var info by remember { mutableStateOf<Video?>(null) }
    var newPlaylistFor by remember { mutableStateOf<Video?>(null) }

    VideoCollection(
        videos = videos, grid = grid, favorites = favorites,
        onPlay = { vm.play(context, videos, it) }, onActions = { actions = it },
        modifier = modifier, contentPadding = contentPadding,
    )

    actions?.let { v ->
        VideoActionsSheet(
            video = v, favorite = v.uri in favorites,
            onDismiss = { actions = null },
            onFavorite = { vm.toggleFavorite(v) },
            onAddToPlaylist = { picking = v; actions = null },
            onHide = { vm.hideVideo(v) },
            onInfo = { info = v; actions = null },
            extraLabel = extraLabel, onExtra = onExtra?.let { f -> { f(v) } },
        )
    }

    picking?.let { v ->
        ModalBottomSheet(onDismissRequest = { picking = null }) {
            Column(Modifier.padding(bottom = 32.dp)) {
                Text("Add to playlist", Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
                LazyColumn {
                    item { ListItem(headlineContent = { Text("New playlist…") }, modifier = Modifier.clickable { newPlaylistFor = v; picking = null }) }
                    items(playlists.orEmpty(), key = { it.id }) { p ->
                        ListItem(
                            headlineContent = { Text(p.name) }, supportingContent = { Text("${p.itemCount} videos") },
                            modifier = Modifier.clickable { vm.addToPlaylist(p.id, v); picking = null },
                        )
                    }
                }
            }
        }
    }

    newPlaylistFor?.let { v ->
        NameDialog("New playlist", "", "Create", onDismiss = { newPlaylistFor = null }) { vm.createPlaylist(it, v) }
    }

    info?.let { v ->
        AlertDialog(
            onDismissRequest = { info = null },
            confirmButton = { TextButton({ info = null }) { Text("Close") } },
            title = { Text("File information") },
            text = {
                Column {
                    Text("Name: ${v.displayName}")
                    Text("Size: ${TimeFormat.bytes(v.sizeBytes)}")
                    if (v.durationMs > 0) Text("Duration: ${TimeFormat.clock(v.durationMs)}")
                    v.resolutionLabel?.let { Text("Resolution: $it") }
                    v.mimeType?.let { Text("Type: $it") }
                    Text("Folder: ${v.folderName}")
                    Text("Modified: ${DateFormat.getDateTimeInstance().format(Date(v.dateModifiedSec * 1000))}")
                    Text("Location: ${v.origin.name.lowercase().replace('_', ' ')}")
                    Text(
                        "Codec details are shown by the player only once the file is opened.",
                        Modifier.padding(top = 8.dp), style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                    )
                }
            },
        )
    }
}

@Composable
fun NameDialog(title: String, initial: String, confirm: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(text, { text = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { TextButton({ if (text.isNotBlank()) { onConfirm(text); onDismiss() } }, enabled = text.isNotBlank()) { Text(confirm) } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

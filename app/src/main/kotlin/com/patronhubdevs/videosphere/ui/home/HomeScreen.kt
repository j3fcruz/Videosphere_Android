package com.patronhubdevs.videosphere.ui.home

import com.patronhubdevs.videosphere.ui.components.DrawerMenuButton
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.patronhubdevs.videosphere.core.model.Video
import com.patronhubdevs.videosphere.ui.AppViewModel
import com.patronhubdevs.videosphere.ui.components.EmptyState
import com.patronhubdevs.videosphere.ui.components.PermissionCard
import com.patronhubdevs.videosphere.ui.components.VideoThumbnail

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    vm: AppViewModel,
    onRequestPermission: () -> Unit, onPickFolder: () -> Unit,
    onFavorites: () -> Unit, onHistory: () -> Unit, onVault: () -> Unit,
) {
    val context = LocalContext.current
    val recent by vm.recent.collectAsState()
    val continueWatching by vm.continueWatching.collectAsState()
    val hasAccess by vm.hasVideoAccess.collectAsState()
    val videos by vm.videos.collectAsState()

    Scaffold(topBar = { TopAppBar(title = { Text("Overview") }, navigationIcon = { DrawerMenuButton() }) }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!hasAccess || vm.partialAccess) item { PermissionCard(vm.partialAccess, onRequestPermission, onPickFolder) }

            item {
                // FlowRow: if the three chips do not fit on one line the last one moves to the next line instead of
                // squeezing its label into a narrow column ("Priva-te vault").
                FlowRow(
                    Modifier.padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AssistChip(onFavorites, { Text("Favorites", maxLines = 1, softWrap = false) }, leadingIcon = { Icon(Icons.Rounded.Favorite, null) })
                    AssistChip(onHistory, { Text("History", maxLines = 1, softWrap = false) }, leadingIcon = { Icon(Icons.Rounded.History, null) })
                    AssistChip(onVault, { Text("Private vault", maxLines = 1, softWrap = false) }, leadingIcon = { Icon(Icons.Rounded.Lock, null) })
                }
            }

            if (continueWatching.isNotEmpty()) {
                item { SectionTitle("Continue watching") }
                item {
                    LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(continueWatching, key = { it.uri }) { h ->
                            val video = videos?.firstOrNull { it.uri == h.uri }
                            Column(
                                Modifier.width(220.dp).clickable(
                                    onClickLabel = "Resume ${h.displayName}", role = androidx.compose.ui.semantics.Role.Button,
                                ) { vm.playHistory(context, h) },
                            ) {
                                if (video != null) VideoThumbnail(video, Modifier.fillMaxWidth().aspectRatio(16f / 9f), progress = h.progress)
                                else androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
                                    Icon(Icons.Rounded.Movie, null, Modifier.padding(16.dp))
                                }
                                Text(h.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }

            if (recent.isNotEmpty()) {
                item { SectionTitle("Recently added") }
                item { VideoRow(recent) { vm.play(context, recent, it) } }
            }

            if (continueWatching.isEmpty() && recent.isEmpty()) {
                item {
                    EmptyState(
                        Icons.Rounded.Movie, "Your library is empty",
                        "Videos you add or watch will show up here.",
                        Modifier.padding(top = 48.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, Modifier.padding(start = 16.dp, top = 8.dp), style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun VideoRow(videos: List<Video>, onPlay: (Int) -> Unit) {
    LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(videos.size, key = { videos[it].uri }) { i ->
            val v = videos[i]
            Column(Modifier.width(220.dp).clickable { onPlay(i) }) {
                VideoThumbnail(v, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
                Text(v.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

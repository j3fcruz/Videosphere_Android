package com.patronhubdevs.videosphere.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.patronhubdevs.videosphere.core.format.TimeFormat
import com.patronhubdevs.videosphere.core.model.Video
import com.patronhubdevs.videosphere.data.thumb.ThumbnailLoader

val LocalThumbnails = compositionLocalOf<ThumbnailLoader?> { null }

@Composable
fun VideoThumbnail(video: Video, modifier: Modifier = Modifier, progress: Float? = null) {
    val loader = LocalThumbnails.current
    val bitmap: Bitmap? by produceState<Bitmap?>(null, video.uri, video.sizeBytes, video.dateModifiedSec) {
        value = loader?.load(video)
    }
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
        val b = bitmap
        if (b != null) {
            Image(b.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(Icons.Rounded.Movie, null, Modifier.align(Alignment.Center).size(32.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (video.durationMs > 0) {
            Text(
                TimeFormat.clock(video.durationMs),
                Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(RoundedCornerShape(6.dp))
                    .background(Color(0xB3000000)).padding(horizontal = 6.dp, vertical = 2.dp),
                color = Color.White, style = MaterialTheme.typography.labelSmall,
            )
        }
        if (progress != null && progress > 0f) {
            LinearProgressIndicator({ progress }, Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoGridCard(
    video: Video, favorite: Boolean, onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier = Modifier,
) {
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        VideoThumbnail(video, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
        Row(Modifier.padding(top = 6.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(video.displayName, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                Text(subtitleOf(video), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            if (favorite) Icon(Icons.Rounded.Favorite, "Favorite", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoListRow(video: Video, favorite: Boolean, onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VideoThumbnail(video, Modifier.width(128.dp).aspectRatio(16f / 9f))
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(video.displayName, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            Text(subtitleOf(video), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (favorite) Icon(Icons.Rounded.Favorite, "Favorite", tint = MaterialTheme.colorScheme.primary)
    }
}

fun subtitleOf(v: Video): String = listOfNotNull(
    TimeFormat.bytes(v.sizeBytes).takeIf { v.sizeBytes > 0 },
    v.resolutionLabel,
    v.extension.uppercase().takeIf { it.isNotEmpty() },
).joinToString(" · ")

/** Grid or list of videos with lazy rendering; long-press opens the actions sheet. */
@Composable
fun VideoCollection(
    videos: List<Video>, grid: Boolean, favorites: Set<String>,
    onPlay: (Int) -> Unit, onActions: (Video) -> Unit,
    modifier: Modifier = Modifier, contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    if (grid) {
        LazyVerticalGrid(
            GridCells.Adaptive(minSize = 180.dp), modifier,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp + contentPadding.calculateTopPadding(), bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(videos.size, key = { videos[it].uri }) { i ->
                val v = videos[i]
                VideoGridCard(v, v.uri in favorites, { onPlay(i) }, { onActions(v) })
            }
        }
    } else {
        LazyColumn(modifier, contentPadding = contentPadding) {
            items(videos.size, key = { videos[it].uri }) { i ->
                val v = videos[i]
                VideoListRow(v, v.uri in favorites, { onPlay(i) }, { onActions(v) })
            }
        }
    }
}

@Composable
fun LoadingState(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

@Composable
fun EmptyState(
    icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, message: String,
    modifier: Modifier = Modifier, actionLabel: String? = null, onAction: (() -> Unit)? = null,
) {
    Column(
        modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(title, Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(message, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (actionLabel != null && onAction != null) Button(onAction, Modifier.padding(top = 20.dp)) { Text(actionLabel) }
    }
}

/** Explains why storage access is needed and offers the no-permission alternative (pick a folder via SAF). */
@Composable
fun PermissionCard(partial: Boolean, onGrant: () -> Unit, onPickFolder: () -> Unit, modifier: Modifier = Modifier) {
    Card(modifier.fillMaxWidth().padding(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (partial) "Limited video access" else "Allow access to your videos", style = MaterialTheme.typography.titleMedium)
            Text(
                if (partial) "You shared only some videos. Grant full access to see everything, or add a folder below."
                else "VideoSphere reads video files on this device to build your library. Nothing leaves your device. " +
                    "Prefer not to grant it? Choose a folder instead; no permission is needed for that.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onGrant) { Text("Grant access") }
                OutlinedButton(onPickFolder) { Text("Choose a folder") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoActionsSheet(
    video: Video, favorite: Boolean,
    onDismiss: () -> Unit, onFavorite: () -> Unit, onAddToPlaylist: () -> Unit, onHide: () -> Unit, onInfo: () -> Unit,
    extraLabel: String? = null, onExtra: (() -> Unit)? = null,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
            Text(video.displayName, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer8()
            ActionRow(if (favorite) "Remove from favorites" else "Add to favorites", Icons.Rounded.FavoriteBorder) { onFavorite(); onDismiss() }
            ActionRow("Add to playlist…", null) { onAddToPlaylist() }
            ActionRow("File information", null) { onInfo() }
            ActionRow("Hide this video", null) { onHide(); onDismiss() }
            if (extraLabel != null && onExtra != null) ActionRow(extraLabel, null) { onExtra(); onDismiss() }
        }
    }
}

@Composable
private fun Spacer8() = Box(Modifier.height(8.dp))

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ActionRow(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().combinedClickable(onClick = onClick).padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, Modifier.padding(end = 16.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

/** Set by MainScaffold on compact screens (modal drawer). Null on wide screens where the drawer is permanent. */
val LocalOpenDrawer = androidx.compose.runtime.staticCompositionLocalOf<(() -> Unit)?> { null }

@androidx.compose.runtime.Composable
fun DrawerMenuButton() {
    val open = LocalOpenDrawer.current ?: return
    androidx.compose.material3.IconButton(open) { androidx.compose.material3.Icon(Icons.Rounded.Menu, "Open navigation menu") }
}

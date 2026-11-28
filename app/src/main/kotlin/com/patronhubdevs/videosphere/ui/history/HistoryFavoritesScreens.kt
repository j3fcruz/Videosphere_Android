package com.patronhubdevs.videosphere.ui.history

import com.patronhubdevs.videosphere.ui.components.DrawerMenuButton
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import com.patronhubdevs.videosphere.ui.AppViewModel
import com.patronhubdevs.videosphere.ui.components.EmptyState
import com.patronhubdevs.videosphere.ui.components.LoadingState
import com.patronhubdevs.videosphere.ui.library.VideoListWithActions
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FavoritesScreen(vm: AppViewModel, onBack: (() -> Unit)?) {
    val favorites by vm.favorites.collectAsState()
    val settings by vm.settings.collectAsState()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Favorites") },
                navigationIcon = { if (onBack != null) IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } else DrawerMenuButton() },
            )
        },
    ) { padding ->
        val list = favorites
        when {
            list == null -> LoadingState(Modifier.padding(padding))
            list.isEmpty() -> EmptyState(Icons.Rounded.Favorite, "No favorites", "Long-press a video and choose \"Add to favorites\".", Modifier.padding(padding))
            else -> VideoListWithActions(vm, list, settings.gridLayout, Modifier.fillMaxSize(), contentPadding = padding)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(vm: AppViewModel, onBack: (() -> Unit)?) {
    val context = LocalContext.current
    val history by vm.history.collectAsState()
    val settings by vm.settings.collectAsState()
    var confirmClear by remember { mutableStateOf(false) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("History") },
                navigationIcon = { if (onBack != null) IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } else DrawerMenuButton() },
                actions = {
                    if (!history.isNullOrEmpty()) IconButton({ confirmClear = true }) { Icon(Icons.Rounded.DeleteSweep, "Clear history") }
                },
            )
        },
    ) { padding ->
        val list = history
        when {
            list == null -> LoadingState(Modifier.padding(padding))
            list.isEmpty() -> EmptyState(
                Icons.Rounded.History, "No history",
                if (settings.privateHistory) "Private history is on, so nothing is being recorded." else "Videos you watch appear here. History never leaves this device.",
                Modifier.padding(padding),
            )
            else -> LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                items(list, key = { it.uri }) { h ->
                    ListItem(
                        headlineContent = { Text(h.displayName, maxLines = 2) },
                        supportingContent = {
                            androidx.compose.foundation.layout.Column {
                                Text(
                                    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(h.lastPlayedAt)) +
                                        if (h.completed) " · Watched" else if (h.durationMs > 0) " · ${TimeFormat.clock(h.positionMs)} / ${TimeFormat.clock(h.durationMs)}" else "",
                                )
                                if (!h.completed && h.progress > 0f) LinearProgressIndicator({ h.progress }, Modifier.fillMaxWidth().padding(top = 6.dp))
                            }
                        },
                        trailingContent = { IconButton({ vm.removeHistory(h.uri) }) { Icon(Icons.Rounded.Close, "Remove from history") } },
                        modifier = Modifier.clickable { vm.playHistory(context, h) },
                    )
                }
            }
        }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear all history?") },
            text = { Text("This also forgets resume positions.") },
            confirmButton = { TextButton({ vm.clearHistory(); confirmClear = false }) { Text("Clear") } },
            dismissButton = { TextButton({ confirmClear = false }) { Text("Cancel") } },
        )
    }
}

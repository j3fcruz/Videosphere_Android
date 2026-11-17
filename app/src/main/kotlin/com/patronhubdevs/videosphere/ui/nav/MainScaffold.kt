package com.patronhubdevs.videosphere.ui.nav

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.patronhubdevs.videosphere.ui.AppViewModel
import com.patronhubdevs.videosphere.ui.components.LocalThumbnails
import com.patronhubdevs.videosphere.ui.folders.FolderDetailScreen
import com.patronhubdevs.videosphere.ui.folders.FoldersScreen
import com.patronhubdevs.videosphere.ui.history.FavoritesScreen
import com.patronhubdevs.videosphere.ui.history.HistoryScreen
import com.patronhubdevs.videosphere.ui.home.HomeScreen
import com.patronhubdevs.videosphere.ui.library.VideosScreen
import com.patronhubdevs.videosphere.ui.playlists.PlaylistDetailScreen
import com.patronhubdevs.videosphere.ui.playlists.PlaylistsScreen
import com.patronhubdevs.videosphere.ui.settings.AboutScreen
import com.patronhubdevs.videosphere.ui.settings.SettingsScreen
import com.patronhubdevs.videosphere.ui.vault.VaultScreen

private enum class Dest(val route: String, val label: String, val icon: ImageVector, val primary: Boolean) {
    HOME("home", "Home", Icons.Rounded.Home, true),
    VIDEOS("videos", "Videos", Icons.Rounded.VideoLibrary, true),
    FOLDERS("folders", "Folders", Icons.Rounded.Folder, true),
    PLAYLISTS("playlists", "Playlists", Icons.AutoMirrored.Rounded.PlaylistPlay, true),
    FAVORITES("favorites", "Favorites", Icons.Rounded.Favorite, false),
    HISTORY("history", "History", Icons.Rounded.History, false),
    VAULT("vault", "Vault", Icons.Rounded.Lock, false),
    SETTINGS("settings", "Settings", Icons.Rounded.Settings, true),
}

private const val FOLDER_DETAIL = "folder"
private const val ABOUT = "about"
private const val PLAYLIST_DETAIL = "playlist"

@Composable
fun MainScaffold(widthClass: WindowWidthSizeClass, vm: AppViewModel = hiltViewModel()) {
    val nav = rememberNavController()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val backStack by nav.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route

    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { vm.onPermissionResult() }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) vm.addStorageRoot(context, uri)
    }
    val requestPermission = { permissionLauncher.launch(vm.requiredPermissions) }
    val pickFolder = { folderPicker.launch(null) }

    val wide = widthClass != WindowWidthSizeClass.Compact
    // Compact phones show the 5 primary tabs; Favorites/History/Vault are one tap away from Home.
    val items = if (wide) Dest.entries else Dest.entries.filter { it.primary }

    fun go(d: Dest) = nav.navigate(d.route) {
        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }

    fun selected(d: Dest) = backStack?.destination?.hierarchy?.any { it.route == d.route } == true ||
        (d == Dest.FOLDERS && currentRoute == FOLDER_DETAIL) || (d == Dest.PLAYLISTS && currentRoute == PLAYLIST_DETAIL) ||
        (d == Dest.SETTINGS && currentRoute == ABOUT)

    CompositionLocalProvider(LocalThumbnails provides vm.thumbnails) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                if (!wide) NavigationBar {
                    items.forEach { d ->
                        NavigationBarItem(selected(d), { go(d) }, { Icon(d.icon, null) }, label = { Text(d.label) })
                    }
                }
            },
        ) { padding ->
            Row(Modifier.fillMaxSize().padding(padding)) {
                if (wide) NavigationRail {
                    items.forEach { d ->
                        NavigationRailItem(selected(d), { go(d) }, { Icon(d.icon, null) }, label = { Text(d.label) })
                    }
                }
                NavHost(nav, startDestination = Dest.HOME.route, modifier = Modifier.weight(1f)) {
                    composable(Dest.HOME.route) {
                        HomeScreen(
                            vm, requestPermission, pickFolder,
                            onFavorites = { nav.navigate(Dest.FAVORITES.route) },
                            onHistory = { nav.navigate(Dest.HISTORY.route) },
                            onVault = { nav.navigate(Dest.VAULT.route) },
                        )
                    }
                    composable(Dest.VIDEOS.route) { VideosScreen(vm, requestPermission, pickFolder) }
                    composable(Dest.FOLDERS.route) { FoldersScreen(vm, onOpenFolder = { nav.navigate(FOLDER_DETAIL) }, onPickFolder = pickFolder) }
                    composable(FOLDER_DETAIL) { FolderDetailScreen(vm) { nav.popBackStack() } }
                    composable(Dest.PLAYLISTS.route) { PlaylistsScreen(vm) { nav.navigate(PLAYLIST_DETAIL) } }
                    composable(PLAYLIST_DETAIL) { PlaylistDetailScreen(vm) { nav.popBackStack() } }
                    composable(Dest.FAVORITES.route) { FavoritesScreen(vm, onBack = if (wide) null else ({ nav.popBackStack() })) }
                    composable(Dest.HISTORY.route) { HistoryScreen(vm, onBack = if (wide) null else ({ nav.popBackStack() })) }
                    composable(Dest.VAULT.route) { VaultScreen(vm) { nav.popBackStack() } }
                    composable(Dest.SETTINGS.route) { SettingsScreen(vm, onAbout = { nav.navigate(ABOUT) }) }
                    composable(ABOUT) { AboutScreen { nav.popBackStack() } }
                }
            }
        }
    }
}

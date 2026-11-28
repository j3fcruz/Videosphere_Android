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
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.PermanentDrawerSheet
import androidx.compose.material3.PermanentNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.patronhubdevs.videosphere.ui.components.rememberReducedMotion
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import com.patronhubdevs.videosphere.ui.components.LocalOpenDrawer
import com.patronhubdevs.videosphere.ui.security.SecurityCenterScreen
import com.patronhubdevs.videosphere.ui.settings.SettingsMode
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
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

/** Dashboard destinations, in the order shown in the left panel. [route] null = an action, not a screen. */
private enum class Dest(val route: String?, val label: String, val icon: ImageVector) {
    OVERVIEW("home", "Overview", Icons.Rounded.Home),
    LIBRARY("videos", "Media Library", Icons.Rounded.VideoLibrary),
    FOLDERS("folders", "Folders", Icons.Rounded.Folder),
    PLAYER(null, "Video Player", Icons.Rounded.PlayCircle),
    PLAYLISTS("playlists", "Playlists", Icons.AutoMirrored.Rounded.PlaylistPlay),
    HISTORY("history", "Playback History", Icons.Rounded.History),
    FAVORITES("favorites", "Favorites", Icons.Rounded.Favorite),
    VAULT("vault", "Private Vault", Icons.Rounded.Lock),
    SECURITY("security", "Security Center", Icons.Rounded.Security),
    APPEARANCE("appearance", "Appearance", Icons.Rounded.Palette),
    PLAYBACK("settings", "Playback Settings", Icons.Rounded.Tune),
    ABOUT("about", "About VideoSphere", Icons.Rounded.Info),
}

private const val FOLDER_DETAIL = "folder"
private const val PLAYLIST_DETAIL = "playlist"

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun MainScaffold(widthClass: WindowWidthSizeClass, vm: AppViewModel = hiltViewModel()) {
    val nav = rememberNavController()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val reducedMotion = rememberReducedMotion()
    val fadeMs = if (reducedMotion) 0 else 180
    val snackbar = remember { SnackbarHostState() }
    val backStack by nav.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    val continueWatching by vm.continueWatching.collectAsState()

    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { vm.onPermissionResult() }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) vm.addStorageRoot(context, uri)
    }
    val requestPermission = { permissionLauncher.launch(vm.requiredPermissions) }
    val pickFolder = { folderPicker.launch(null) }

    val wide = widthClass != WindowWidthSizeClass.Compact
    val drawerState = rememberDrawerState(DrawerValue.Closed)

    fun go(route: String) = nav.navigate(route) {
        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }

    fun select(d: Dest) {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        scope.launch { if (!wide) drawerState.close() }
        val r = d.route
        if (r != null) { go(r); return }
        // "Video Player": the player is its own full-screen activity, so this resumes the most recent video.
        val last = continueWatching.firstOrNull()
        if (last != null) vm.playHistory(context, last)
        else scope.launch { snackbar.showSnackbar("Nothing to resume yet. Pick a video in Media Library.") }
    }

    fun selected(d: Dest): Boolean {
        val r = d.route ?: return false
        return backStack?.destination?.hierarchy?.any { it.route == r } == true ||
            (d == Dest.FOLDERS && currentRoute == FOLDER_DETAIL) || (d == Dest.PLAYLISTS && currentRoute == PLAYLIST_DETAIL)
    }

    @Composable
    fun DrawerContent() {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 16.dp)) {
            Text("VideoSphere", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text("PatronHubDevs IT Services", Modifier.padding(horizontal = 16.dp, vertical = 2.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(16.dp))
            Dest.entries.forEach { d ->
                NavigationDrawerItem(
                    label = { Text(d.label) }, icon = { Icon(d.icon, null) }, selected = selected(d), onClick = { select(d) },
                    modifier = Modifier.testTag("nav_" + d.name.lowercase()),
                )
            }
        }
    }

    val content: @Composable () -> Unit = {
        CompositionLocalProvider(LocalThumbnails provides vm.thumbnails, LocalOpenDrawer provides if (wide) null else ({ scope.launch { drawerState.open() }; Unit })) {
            Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
                NavHost(
                    nav, startDestination = "home", modifier = Modifier.fillMaxSize().padding(padding),
                    enterTransition = { fadeIn(tween(fadeMs)) }, exitTransition = { fadeOut(tween(fadeMs)) },
                    popEnterTransition = { fadeIn(tween(fadeMs)) }, popExitTransition = { fadeOut(tween(fadeMs)) },
                ) {
                    composable("home") {
                        HomeScreen(
                            vm, requestPermission, pickFolder,
                            onFavorites = { go("favorites") }, onHistory = { go("history") }, onVault = { go("vault") },
                        )
                    }
                    composable("videos") { VideosScreen(vm, requestPermission, pickFolder) }
                    composable("folders") { FoldersScreen(vm, onOpenFolder = { nav.navigate(FOLDER_DETAIL) }, onPickFolder = pickFolder) }
                    composable(FOLDER_DETAIL) { FolderDetailScreen(vm) { nav.popBackStack() } }
                    composable("playlists") { PlaylistsScreen(vm) { nav.navigate(PLAYLIST_DETAIL) } }
                    composable(PLAYLIST_DETAIL) { PlaylistDetailScreen(vm) { nav.popBackStack() } }
                    composable("favorites") { FavoritesScreen(vm, onBack = null) }
                    composable("history") { HistoryScreen(vm, onBack = null) }
                    composable("vault") { VaultScreen(vm) { nav.popBackStack() } }
                    composable("security") { SecurityCenterScreen(onOpenVault = { go("vault") }) }
                    composable("appearance") { SettingsScreen(vm, SettingsMode.APPEARANCE, onAbout = { go("about") }) }
                    composable("settings") { SettingsScreen(vm, SettingsMode.PLAYBACK, onAbout = { go("about") }) }
                    composable("about") { AboutScreen { nav.popBackStack() } }
                }
            }
        }
    }

    if (wide) {
        PermanentNavigationDrawer(drawerContent = { PermanentDrawerSheet(Modifier.width(280.dp)) { DrawerContent() } }, content = content)
    } else {
        ModalNavigationDrawer(drawerContent = { ModalDrawerSheet { DrawerContent() } }, drawerState = drawerState, content = content)
    }
}

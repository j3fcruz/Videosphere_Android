package com.patronhubdevs.videosphere

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import com.patronhubdevs.videosphere.ui.AppViewModel
import com.patronhubdevs.videosphere.ui.nav.MainScaffold
import com.patronhubdevs.videosphere.ui.theme.VideoSphereTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
// FragmentActivity (a ComponentActivity) is required by BiometricPrompt.
class MainActivity : androidx.fragment.app.FragmentActivity() {
    @javax.inject.Inject lateinit var playbackSession: com.patronhubdevs.videosphere.player.PlaybackSession
    @javax.inject.Inject lateinit var vaultRepository: com.patronhubdevs.videosphere.core.repository.VaultRepository

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val lockVault = Runnable {
        // Not while a video is open: vault audio / PiP / the player activity must keep working.
        if (playbackSession.coordinator.value == null) vaultRepository.lock()
    }

    /**
     * Locks the vault 30 s after the app leaves the foreground (the grace period lets the system file picker finish a
     * vault import). Coming back within 30 s keeps it unlocked; rotation never locks.
     */
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) handler.postDelayed(lockVault, LOCK_GRACE_MS)
    }

    override fun onStart() {
        super.onStart()
        handler.removeCallbacks(lockVault)
    }

    private companion object { const val LOCK_GRACE_MS = 30_000L }

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class, ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            // The view model is scoped to this activity, so tab switches never reload the library.
            val vm: AppViewModel = hiltViewModel()
            val settings by vm.settings.collectAsState()
            VideoSphereTheme(settings.themeMode, settings.dynamicColor) {
                MainScaffold(calculateWindowSizeClass(this).widthSizeClass, vm)
            }
        }
    }
}

package com.patronhubdevs.videosphere

import android.os.Bundle
import androidx.activity.ComponentActivity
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
class MainActivity : ComponentActivity() {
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

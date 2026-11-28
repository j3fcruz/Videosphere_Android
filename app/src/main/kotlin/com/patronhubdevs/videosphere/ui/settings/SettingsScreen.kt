package com.patronhubdevs.videosphere.ui.settings

import com.patronhubdevs.videosphere.ui.components.DrawerMenuButton
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.patronhubdevs.videosphere.BuildConfig
import com.patronhubdevs.videosphere.core.model.DecoderMode
import com.patronhubdevs.videosphere.core.model.ThemeMode
import com.patronhubdevs.videosphere.ui.AppViewModel

enum class SettingsMode { APPEARANCE, PLAYBACK }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: AppViewModel, mode: SettingsMode, onAbout: () -> Unit) {
    val s by vm.settings.collectAsState()
    val hidden by vm.hidden.collectAsState()
    var showHidden by remember { mutableStateOf(false) }

    // Notification permission is only requested when the user turns background audio ON (Android 13+).
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    Scaffold(topBar = { TopAppBar(title = { Text(if (mode == SettingsMode.APPEARANCE) "Appearance" else "Playback Settings") }, navigationIcon = { DrawerMenuButton() }) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            if (mode == SettingsMode.APPEARANCE) {
            Section("Appearance")
            Choice("Theme", ThemeMode.entries, s.themeMode, { themeLabel(it) }) { m -> vm.updateSettings { it.copy(themeMode = m) } }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Toggle("Dynamic colour", "Use your wallpaper colours (not used by AMOLED)", s.dynamicColor) { v -> vm.updateSettings { it.copy(dynamicColor = v) } }
            }
            Toggle("Grid layout", null, s.gridLayout) { v -> vm.updateSettings { it.copy(gridLayout = v) } }

            }
            if (mode == SettingsMode.PLAYBACK) {
            Section("Playback")
            Choice("Decoder", DecoderMode.entries, s.decoderMode, { decoderLabel(it) }) { m -> vm.updateSettings { it.copy(decoderMode = m) } }
            Text(
                "Automatic uses hardware decoding and falls back to software once if a file fails. Hardware-only never falls back.",
                Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Toggle("Resume playback", "Continue from where you stopped", s.resumePlayback) { v -> vm.updateSettings { it.copy(resumePlayback = v) } }
            SliderRow("Default speed: ${"%.2f".format(s.defaultSpeed)}x", s.defaultSpeed, 0.25f..4f) { v ->
                vm.updateSettings { it.copy(defaultSpeed = (Math.round(v / 0.05f) * 0.05f).coerceIn(0.25f, 4f)) }
            }
            Toggle("Background audio", "Keep audio playing when you leave the app. Shows a playback notification.", s.backgroundAudio) { v ->
                if (v && Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                vm.updateSettings { it.copy(backgroundAudio = v) }
            }
            Toggle("Picture-in-picture", "Shrink to a floating window when you leave while playing", s.autoPip) { v -> vm.updateSettings { it.copy(autoPip = v) } }
            Toggle("Keep screen on", "While video is playing", s.keepScreenOn) { v -> vm.updateSettings { it.copy(keepScreenOn = v) } }

            Section("Subtitles")
            Toggle("Auto-load subtitles", "Match files next to the video (needs the folder added via the picker)", s.autoLoadSubtitles) { v -> vm.updateSettings { it.copy(autoLoadSubtitles = v) } }
            SliderRow("Size: ${s.subtitleStyle.sizePercent}%", s.subtitleStyle.sizePercent.toFloat(), 50f..300f) { v ->
                vm.updateSettings { it.copy(subtitleStyle = it.subtitleStyle.copy(sizePercent = v.toInt())) }
            }
            SliderRow("Bottom margin: ${s.subtitleStyle.bottomMarginPercent}", s.subtitleStyle.bottomMarginPercent.toFloat(), 0f..100f) { v ->
                vm.updateSettings { it.copy(subtitleStyle = it.subtitleStyle.copy(bottomMarginPercent = v.toInt())) }
            }
            Toggle("Bold", null, s.subtitleStyle.bold) { v -> vm.updateSettings { it.copy(subtitleStyle = it.subtitleStyle.copy(bold = v)) } }
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("White" to 0xFFFFFFFF, "Yellow" to 0xFFFFEB3B, "Cyan" to 0xFF4FC3F7, "Green" to 0xFF9CCC65).forEach { (name, argb) ->
                    FilterChip(s.subtitleStyle.colorArgb == argb.toInt(), { vm.updateSettings { it.copy(subtitleStyle = it.subtitleStyle.copy(colorArgb = argb.toInt())) } }, { Text(name) })
                }
            }
            Text(
                "Subtitle style applies from the next video you open. Embedded ASS/SSA subtitles keep their own styling.",
                Modifier.padding(16.dp, 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Section("Gestures")
            Toggle("Brightness (left edge, swipe vertically)", null, s.gestures.brightness) { v -> vm.updateSettings { it.copy(gestures = it.gestures.copy(brightness = v)) } }
            Toggle("Volume (right edge, swipe vertically)", null, s.gestures.volume) { v -> vm.updateSettings { it.copy(gestures = it.gestures.copy(volume = v)) } }
            Toggle("Swipe horizontally to seek", null, s.gestures.horizontalSeek) { v -> vm.updateSettings { it.copy(gestures = it.gestures.copy(horizontalSeek = v)) } }
            Toggle("Double-tap to seek", null, s.gestures.doubleTapSeek) { v -> vm.updateSettings { it.copy(gestures = it.gestures.copy(doubleTapSeek = v)) } }
            SliderRow("Double-tap step: ${s.gestures.doubleTapSeekSeconds}s", s.gestures.doubleTapSeekSeconds.toFloat(), 5f..60f) { v ->
                vm.updateSettings { it.copy(gestures = it.gestures.copy(doubleTapSeekSeconds = (Math.round(v / 5f) * 5))) }
            }
            Toggle("Pinch to zoom", null, s.gestures.pinchZoom) { v -> vm.updateSettings { it.copy(gestures = it.gestures.copy(pinchZoom = v)) } }

            Section("Privacy")
            Toggle("Private history", "Don't record history or resume positions", s.privateHistory) { v -> vm.updateSettings { it.copy(privateHistory = v) } }
            ListItem(headlineContent = { Text("Clear history") }, modifier = Modifier.clickable { vm.clearHistory() })
            ListItem(headlineContent = { Text("Clear thumbnail cache") }, modifier = Modifier.clickable { vm.clearThumbnailCache() })
            ListItem(
                headlineContent = { Text("Hidden items") }, supportingContent = { Text("${hidden.size} hidden") },
                modifier = Modifier.clickable { showHidden = true },
            )

            }
            Section("About")
            ListItem(
                headlineContent = { Text("PatronHubDevs VideoSphere ${BuildConfig.VERSION_NAME}") },
                supportingContent = { Text("Version ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE}) · details, what is new, official links") },
                modifier = Modifier.clickable(onClick = onAbout),
            )
        }
    }

    if (showHidden) {
        AlertDialog(
            onDismissRequest = { showHidden = false },
            title = { Text("Hidden items") },
            text = {
                if (hidden.isEmpty()) Text("Nothing is hidden.")
                else Column {
                    hidden.forEach { h ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(h.label, Modifier.weight(1f))
                            TextButton({ vm.unhide(h.key) }) { Text("Unhide") }
                        }
                    }
                }
            },
            confirmButton = { TextButton({ showHidden = false }) { Text("Done") } },
        )
    }
}

@Composable
private fun Section(title: String) {
    HorizontalDivider(Modifier.padding(top = 8.dp))
    Text(title, Modifier.padding(16.dp, 12.dp, 16.dp, 4.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun Toggle(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = subtitle?.let { { Text(it) } },
        trailingContent = { Switch(checked, onChange) },
        modifier = Modifier.clickable { onChange(!checked) },
    )
}

@Composable
private fun SliderRow(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Slider(value.coerceIn(range), onChange, valueRange = range)
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun <T> Choice(title: String, options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Text(title, style = MaterialTheme.typography.bodyMedium)
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { o -> FilterChip(o == selected, { onSelect(o) }, { Text(label(o)) }) }
        }
    }
}

private fun themeLabel(m: ThemeMode) = when (m) {
    ThemeMode.SYSTEM -> "System"
    ThemeMode.LIGHT -> "Light"
    ThemeMode.DARK -> "Dark"
    ThemeMode.AMOLED -> "AMOLED black"
}

private fun decoderLabel(m: DecoderMode) = when (m) {
    DecoderMode.AUTO -> "Automatic"
    DecoderMode.HARDWARE -> "Hardware"
    DecoderMode.SOFTWARE -> "Software"
}

package com.patronhubdevs.videosphere.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.automirrored.rounded.NavigateNext
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.patronhubdevs.videosphere.core.engine.AspectMode
import com.patronhubdevs.videosphere.core.engine.PlaybackStatus
import com.patronhubdevs.videosphere.core.engine.PlayerState
import com.patronhubdevs.videosphere.core.format.TimeFormat
import com.patronhubdevs.videosphere.core.model.AppSettings
import com.patronhubdevs.videosphere.core.model.DecoderMode
import com.patronhubdevs.videosphere.core.playback.AbRepeatController
import com.patronhubdevs.videosphere.core.playback.PlaybackCoordinator
import kotlinx.coroutines.delay
import kotlin.math.abs

private enum class Sheet { AUDIO, SUBTITLES, SPEED, SYNC, SLEEP, ASPECT, DECODER }

private enum class DragMode { NONE, SEEK, BRIGHTNESS, VOLUME }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    host: PlayerHost,
    session: PlaybackSession,
    settings: AppSettings,
    inPip: Boolean,
    onPickSubtitle: () -> Unit,
) {
    val coordinator by session.coordinator.collectAsStateWithLifecycle()
    val c = coordinator
    if (c == null) {
        Box(Modifier.fillMaxSize().background(Color.Black))
        return
    }
    val ps by session.engine.state.collectAsStateWithLifecycle()
    val cs by c.state.collectAsStateWithLifecycle()
    val ab by c.abRepeat.state.collectAsStateWithLifecycle()
    val sleepLeft by c.sleepTimer.remainingMs.collectAsStateWithLifecycle()

    var controlsVisible by remember { mutableStateOf(true) }
    var locked by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    var osd by remember { mutableStateOf<String?>(null) }
    var interaction by remember { mutableIntStateOf(0) }
    var scrubbing by remember { mutableStateOf<Float?>(null) }

    // Auto-hide controls while playing; any interaction restarts the timer.
    LaunchedEffect(controlsVisible, ps.isPlaying, sheet, interaction, scrubbing) {
        if (controlsVisible && ps.isPlaying && sheet == null && scrubbing == null) {
            delay(3500)
            controlsVisible = false
        }
    }
    LaunchedEffect(osd) {
        if (osd != null) { delay(900); osd = null }
    }

    val gestures = settings.gestures
    val latestState by rememberUpdatedState(ps)
    val latestGestures by rememberUpdatedState(gestures)
    val latestLocked by rememberUpdatedState(locked)

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { session.engine.setWindowSize(it.width, it.height) },
    ) {
        AndroidView(
            factory = { ctx -> android.view.SurfaceView(ctx).also(host::onVideoView) },
            onRelease = { host.onVideoView(null) },
            modifier = Modifier.fillMaxSize(),
        )

        if (!inPip) {
            // Gesture layer (disabled while the screen lock is on).
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = { controlsVisible = !controlsVisible },
                            onDoubleTap = { offset ->
                                val g = latestGestures
                                if (latestLocked || !g.doubleTapSeek) return@detectTapGestures
                                val forward = offset.x > size.width / 2
                                val ms = g.doubleTapSeekSeconds * 1000L
                                c.seekBy(if (forward) ms else -ms)
                                osd = (if (forward) "+" else "-") + "${g.doubleTapSeekSeconds}s"
                            },
                        )
                    }
                    .pointerInput(Unit) {
                        var mode = DragMode.NONE
                        var accX = 0f
                        var accY = 0f
                        var startBright = 0f
                        var startVol = 0f
                        var leftSide = true
                        var seekTarget: Long? = null
                        detectDragGestures(
                            onDragStart = { start ->
                                mode = DragMode.NONE; accX = 0f; accY = 0f; seekTarget = null
                                leftSide = start.x < size.width / 2
                                startBright = host.brightness(); startVol = host.volume()
                            },
                            onDragEnd = {
                                seekTarget?.let { c.engine.seekTo(it) }
                                mode = DragMode.NONE
                            },
                            onDragCancel = { mode = DragMode.NONE },
                        ) { change, drag ->
                            val g = latestGestures
                            if (latestLocked) return@detectDragGestures
                            accX += drag.x; accY += drag.y
                            if (mode == DragMode.NONE) {
                                mode = when {
                                    abs(accX) > abs(accY) && g.horizontalSeek && latestState.isSeekable -> DragMode.SEEK
                                    abs(accY) >= abs(accX) && leftSide && g.brightness -> DragMode.BRIGHTNESS
                                    abs(accY) >= abs(accX) && !leftSide && g.volume -> DragMode.VOLUME
                                    else -> DragMode.NONE
                                }
                            }
                            when (mode) {
                                DragMode.SEEK -> {
                                    val st = latestState
                                    // A full-width swipe moves 90 seconds.
                                    val delta = (accX / size.width * 90_000).toLong()
                                    val t = (st.positionMs + delta).coerceIn(0, st.durationMs.coerceAtLeast(0))
                                    seekTarget = t
                                    osd = "${TimeFormat.clock(t)}  (${if (delta >= 0) "+" else "-"}${abs(delta) / 1000}s)"
                                }
                                DragMode.BRIGHTNESS -> {
                                    val v = (startBright - accY / size.height * 1.2f).coerceIn(0.01f, 1f)
                                    host.setBrightness(v); osd = "Brightness ${(v * 100).toInt()}%"
                                }
                                DragMode.VOLUME -> {
                                    val v = (startVol - accY / size.height * 1.2f).coerceIn(0f, 1f)
                                    host.setVolume(v); osd = "Volume ${(v * 100).toInt()}%"
                                }
                                DragMode.NONE -> Unit
                            }
                            if (mode != DragMode.NONE) change.consume()
                        }
                    }
                    .pointerInput(Unit) {
                        // Pinch-to-zoom: only reacts to two or more fingers so it never fights the drag gestures.
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            do {
                                val ev = awaitPointerEvent()
                                if (latestGestures.pinchZoom && !latestLocked && ev.changes.size >= 2) {
                                    val z = ev.calculateZoom()
                                    if (z != 1f) {
                                        val nz = (latestState.zoom * z).coerceIn(1f, 4f)
                                        c.engine.setZoom(nz)
                                        osd = "Zoom ${"%.1f".format(nz)}x"
                                        ev.changes.forEach { it.consume() }
                                    }
                                }
                            } while (ev.changes.any { it.pressed })
                        }
                    },
            )

            // Gesture feedback
            osd?.let {
                Surface(
                    Modifier.align(Alignment.Center),
                    shape = RoundedCornerShape(12.dp), color = Color(0xB3000000),
                ) { Text(it, Modifier.padding(horizontal = 18.dp, vertical = 10.dp), color = Color.White, style = MaterialTheme.typography.titleMedium) }
            }

            // Buffering spinner
            if (ps.status == PlaybackStatus.OPENING || ps.status == PlaybackStatus.BUFFERING) {
                androidx.compose.material3.CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
            }

            if (ps.status == PlaybackStatus.ERROR) {
                ErrorPanel(ps, c, onClose = host::closePlayer, modifier = Modifier.align(Alignment.Center))
            }

            if (locked) {
                AnimatedVisibility(controlsVisible, Modifier.align(Alignment.CenterStart), enter = fadeIn(), exit = fadeOut()) {
                    FilledRoundIcon(Icons.Rounded.LockOpen, "Unlock controls", Modifier.padding(24.dp)) {
                        locked = false; interaction++
                    }
                }
            } else {
                AnimatedVisibility(controlsVisible, enter = fadeIn(), exit = fadeOut()) {
                    Controls(
                        ps = ps, title = cs.current?.title.orEmpty(), hasNext = cs.hasNext, hasPrev = cs.hasPrevious,
                        ab = ab, sleepLeft = sleepLeft, scrubbing = scrubbing,
                        onScrub = { scrubbing = it; interaction++ },
                        onScrubEnd = { v -> v?.let { c.engine.seekTo((it * ps.durationMs).toLong()) }; scrubbing = null },
                        onBack = host::closePlayer,
                        onToggle = { c.togglePlayPause(); interaction++ },
                        onNext = c::next, onPrev = c::previous,
                        onPip = host::enterPip,
                        onOrientation = { osd = host.cycleOrientation() },
                        onLock = { locked = true; interaction++ },
                        onAb = { c.toggleAbRepeat(); interaction++ },
                        onFrame = { if (!c.engine.stepFrame()) osd = "Frame step not supported" },
                        onSheet = { sheet = it },
                    )
                }
            }
        }
    }

    sheet?.let { s ->
        ModalBottomSheet(onDismissRequest = { sheet = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp).navigationBarsPadding()) {
                when (s) {
                    Sheet.AUDIO -> TrackSheet("Audio track", ps.audioTracks.map { it.id to it.name }, ps.selectedAudioId, allowOff = false) {
                        it?.let(c.engine::selectAudioTrack)
                    }
                    Sheet.SUBTITLES -> SubtitleSheet(ps, c, onPickSubtitle, cs.subtitleCandidates.size)
                    Sheet.SPEED -> SpeedSheet(ps.speed, c.engine::setSpeed)
                    Sheet.SYNC -> SyncSheet(ps, c)
                    Sheet.SLEEP -> SleepSheet(sleepLeft, c) { sheet = null }
                    Sheet.ASPECT -> AspectSheet(ps, c)
                    Sheet.DECODER -> DecoderSheet(ps, c)
                }
            }
        }
    }
}

@Composable
private fun Controls(
    ps: PlayerState, title: String, hasNext: Boolean, hasPrev: Boolean,
    ab: AbRepeatController.State, sleepLeft: Long?, scrubbing: Float?,
    onScrub: (Float) -> Unit, onScrubEnd: (Float?) -> Unit,
    onBack: () -> Unit, onToggle: () -> Unit, onNext: () -> Unit, onPrev: () -> Unit,
    onPip: () -> Unit, onOrientation: () -> Unit, onLock: () -> Unit, onAb: () -> Unit,
    onFrame: () -> Unit, onSheet: (Sheet) -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().align(Alignment.TopCenter)
                .background(Brush.verticalGradient(listOf(Color(0xCC000000), Color.Transparent)))
                .statusBarsPadding().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ControlIcon(Icons.AutoMirrored.Rounded.ArrowBack, "Close player", onBack)
            Text(title, Modifier.weight(1f).padding(horizontal = 8.dp), color = Color.White, maxLines = 1,
                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
            if (ps.softwareFallbackActive) {
                Text("SW decode", color = Color(0xFFFFD54F), style = MaterialTheme.typography.labelMedium)
            }
            ControlIcon(Icons.Rounded.PictureInPictureAlt, "Picture in picture", onPip)
            ControlIcon(Icons.Rounded.ScreenRotation, "Change orientation", onOrientation)
            ControlIcon(Icons.Rounded.Lock, "Lock controls", onLock)
        }

        Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
            ControlIcon(Icons.Rounded.SkipPrevious, "Previous video", onPrev, enabled = hasPrev || ps.positionMs > 3000, big = true)
            FilledRoundIcon(if (ps.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (ps.isPlaying) "Pause" else "Play", size = 72.dp, onClick = onToggle)
            ControlIcon(Icons.Rounded.SkipNext, "Next video", onNext, enabled = hasNext, big = true)
        }

        Column(
            Modifier.fillMaxWidth().align(Alignment.BottomCenter)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000))))
                .navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            val duration = ps.durationMs.coerceAtLeast(1)
            val frac = scrubbing ?: (ps.positionMs.toFloat() / duration).coerceIn(0f, 1f)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(TimeFormat.clock((frac * duration).toLong()), color = Color.White, style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = frac, onValueChange = onScrub, onValueChangeFinished = { onScrubEnd(scrubbing) },
                    enabled = ps.isSeekable && ps.durationMs > 0,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                        .semantics { contentDescription = "Seek bar" },
                )
                Text(TimeFormat.clock(ps.durationMs), color = Color.White, style = MaterialTheme.typography.labelMedium)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                ControlIcon(Icons.Rounded.Audiotrack, "Audio tracks", { onSheet(Sheet.AUDIO) })
                ControlIcon(Icons.Rounded.Subtitles, "Subtitles", { onSheet(Sheet.SUBTITLES) })
                SpeedChip(ps.speed) { onSheet(Sheet.SPEED) }
                ControlIcon(Icons.Rounded.AspectRatio, "Aspect ratio and zoom", { onSheet(Sheet.ASPECT) })
                ControlIcon(
                    Icons.Rounded.Repeat,
                    when (ab.phase) {
                        AbRepeatController.Phase.OFF -> "Set A-B repeat start"
                        AbRepeatController.Phase.A_SET -> "Set A-B repeat end"
                        AbRepeatController.Phase.ACTIVE -> "Clear A-B repeat"
                    },
                    onAb,
                    tint = if (ab.phase == AbRepeatController.Phase.OFF) Color.White else Color(0xFF4FC3F7),
                )
                ControlIcon(Icons.AutoMirrored.Rounded.NavigateNext, "Next frame", onFrame)
                ControlIcon(Icons.Rounded.Tune, "Audio and subtitle sync", { onSheet(Sheet.SYNC) })
                ControlIcon(
                    Icons.Rounded.Bedtime,
                    if (sleepLeft != null) "Sleep timer ${TimeFormat.clock(sleepLeft)} left" else "Sleep timer",
                    { onSheet(Sheet.SLEEP) },
                    tint = if (sleepLeft != null) Color(0xFF4FC3F7) else Color.White,
                )
                ControlIcon(Icons.Rounded.Speed, "Decoder settings", { onSheet(Sheet.DECODER) })
            }
        }
    }
}

@Composable
private fun SpeedChip(speed: Float, onClick: () -> Unit) {
    Text(
        "${"%.2f".format(speed).trimEnd('0').trimEnd('.')}x",
        color = Color.White,
        style = MaterialTheme.typography.labelLarge,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick)
            .semantics { contentDescription = "Playback speed" }.padding(horizontal = 10.dp, vertical = 12.dp),
    )
}

@Composable
private fun ControlIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, onClick: () -> Unit,
    enabled: Boolean = true, big: Boolean = false, tint: Color = Color.White,
) {
    IconButton(onClick, enabled = enabled, modifier = Modifier.size(if (big) 56.dp else 48.dp)) {
        Icon(icon, description, tint = if (enabled) tint else tint.copy(alpha = 0.35f), modifier = Modifier.size(if (big) 36.dp else 24.dp))
    }
}

@Composable
private fun FilledRoundIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, modifier: Modifier = Modifier,
    size: androidx.compose.ui.unit.Dp = 56.dp, onClick: () -> Unit,
) {
    IconButton(
        onClick, modifier.size(size),
        colors = IconButtonDefaults.iconButtonColors(containerColor = Color(0x99000000), contentColor = Color.White),
    ) { Icon(icon, description, Modifier.size(size / 2)) }
}

@Composable
private fun ErrorPanel(ps: PlayerState, c: PlaybackCoordinator, onClose: () -> Unit, modifier: Modifier) {
    val queue by c.state.collectAsStateWithLifecycle() // observed, so "Skip" appears/disappears with the queue
    Surface(modifier.padding(24.dp), shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Can't play this video", style = MaterialTheme.typography.titleLarge)
            Text(ps.error?.message ?: "Unknown error", style = MaterialTheme.typography.bodyMedium)
            Text(
                "The file may be corrupted, partially downloaded, DRM-protected, or use a codec this device cannot decode.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (ps.decoderMode != DecoderMode.SOFTWARE) {
                    Button({ c.changeDecoder(DecoderMode.SOFTWARE) }) { Text("Try software decoder") }
                }
                if (queue.hasNext) OutlinedButton(c::next) { Text("Skip") }
                TextButton(onClose) { Text("Close") }
            }
        }
    }
}

// --- sheets ------------------------------------------------------------------------------------------

@Composable
private fun TrackSheet(title: String, tracks: List<Pair<Int, String>>, selected: Int?, allowOff: Boolean, onSelect: (Int?) -> Unit) {
    Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 8.dp))
    if (tracks.isEmpty() && !allowOff) Text("No tracks available", color = MaterialTheme.colorScheme.onSurfaceVariant)
    LazyColumn {
        if (allowOff) item { TrackRow("Off", selected == null) { onSelect(null) } }
        items(tracks) { (id, name) -> TrackRow(name, selected == id) { onSelect(id) } }
    }
}

@Composable
private fun TrackRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected, onClick = null)
        Text(label, Modifier.padding(start = 12.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SubtitleSheet(ps: PlayerState, c: PlaybackCoordinator, onPick: () -> Unit, autoFound: Int) {
    TrackSheet("Subtitles", ps.subtitleTracks.map { it.id to it.name }, ps.selectedSubtitleId, allowOff = true) {
        c.engine.selectSubtitleTrack(it)
    }
    if (autoFound > 0) Text("$autoFound matching file(s) found next to the video", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    OutlinedButton(onPick, Modifier.padding(top = 12.dp)) { Text("Load subtitle file…") }
    Text(
        "Size, colour and position are set in Settings → Subtitles and apply from the next video.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun SpeedSheet(speed: Float, onChange: (Float) -> Unit) {
    Text("Playback speed", style = MaterialTheme.typography.titleLarge)
    Text("${"%.2f".format(speed)}x", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(vertical = 8.dp))
    Slider(speed, { onChange((Math.round(it / 0.05f) * 0.05f).coerceIn(0.25f, 4f)) }, valueRange = 0.25f..4f)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(0.25f, 0.5f, 1f, 1.5f, 2f, 3f, 4f).forEach { v ->
            FilterChip(speed == v, { onChange(v) }, { Text("${v}x") })
        }
    }
}

@Composable
private fun SyncSheet(ps: PlayerState, c: PlaybackCoordinator) {
    Text("Synchronisation", style = MaterialTheme.typography.titleLarge)
    DelayRow("Audio delay", ps.audioDelayMs) { c.engine.setAudioDelayMs(it) }
    DelayRow("Subtitle delay", ps.subtitleDelayMs) { c.engine.setSubtitleDelayMs(it) }
    Text("Positive audio delay plays audio later. Positive subtitle delay shows subtitles later.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun DelayRow(label: String, valueMs: Long, onChange: (Long) -> Unit) {
    Column(Modifier.padding(vertical = 8.dp)) {
        Text("$label: ${if (valueMs > 0) "+" else ""}${valueMs} ms")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ onChange(valueMs - 100) }) { Text("-100") }
            OutlinedButton({ onChange(valueMs - 10) }) { Text("-10") }
            OutlinedButton({ onChange(0) }) { Text("Reset") }
            OutlinedButton({ onChange(valueMs + 10) }) { Text("+10") }
            OutlinedButton({ onChange(valueMs + 100) }) { Text("+100") }
        }
    }
}

@Composable
private fun SleepSheet(left: Long?, c: PlaybackCoordinator, dismiss: () -> Unit) {
    Text("Sleep timer", style = MaterialTheme.typography.titleLarge)
    if (left != null) Text("Pauses in ${TimeFormat.clock(left)}", Modifier.padding(vertical = 8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
        listOf(15, 30, 45, 60, 90).forEach { m ->
            FilterChip(false, { c.sleepTimer.start(m * 60_000L); dismiss() }, { Text("${m}m") })
        }
    }
    if (left != null) TextButton({ c.sleepTimer.cancel(); dismiss() }) { Text("Cancel timer") }
}

@Composable
private fun AspectSheet(ps: PlayerState, c: PlaybackCoordinator) {
    Text("Aspect ratio & zoom", style = MaterialTheme.typography.titleLarge)
    val modes = listOf(
        AspectMode.FIT to "Fit", AspectMode.FILL to "Stretch to fill", AspectMode.CROP to "Crop to fill",
        AspectMode.RATIO_16_9 to "16:9", AspectMode.RATIO_4_3 to "4:3", AspectMode.ORIGINAL to "Original size",
    )
    modes.forEach { (m, label) -> TrackRow(label, ps.aspectMode == m) { c.engine.setAspectMode(m) } }
    Text("Zoom: ${"%.1f".format(ps.zoom)}x (pinch on the video also zooms)", Modifier.padding(top = 12.dp))
    Slider(ps.zoom, { c.engine.setZoom(it) }, valueRange = 1f..4f)
}

@Composable
private fun DecoderSheet(ps: PlayerState, c: PlaybackCoordinator) {
    Text("Decoder", style = MaterialTheme.typography.titleLarge)
    listOf(
        DecoderMode.AUTO to "Automatic (hardware, falls back to software)",
        DecoderMode.HARDWARE to "Hardware only",
        DecoderMode.SOFTWARE to "Software only",
    ).forEach { (m, label) -> TrackRow(label, ps.decoderMode == m) { if (ps.decoderMode != m) c.changeDecoder(m) } }
    Text(
        "Changing the decoder reloads the video at the current position. Set the default in Settings.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp),
    )
}

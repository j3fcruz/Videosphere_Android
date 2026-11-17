package com.patronhubdevs.videosphere.player

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import com.patronhubdevs.videosphere.R
import com.patronhubdevs.videosphere.ui.components.SecureWindow
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.provider.Settings
import android.util.Rational
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.patronhubdevs.videosphere.core.engine.PlaybackStatus
import com.patronhubdevs.videosphere.core.model.AppSettings
import com.patronhubdevs.videosphere.core.playback.toQueueItem
import com.patronhubdevs.videosphere.core.repository.LibraryRepository
import com.patronhubdevs.videosphere.core.repository.SettingsRepository
import com.patronhubdevs.videosphere.data.repo.SubtitleFinderImpl
import com.patronhubdevs.videosphere.ui.theme.VideoSphereTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import javax.inject.Inject

interface PlayerHost {
    fun enterPip()
    fun cycleOrientation(): String
    fun brightness(): Float
    fun setBrightness(value: Float)
    fun volume(): Float
    fun setVolume(fraction: Float)
    fun onVideoView(view: SurfaceView?)
    fun closePlayer()
    fun saveProgress()
}

@AndroidEntryPoint
class PlayerActivity : ComponentActivity(), PlayerHost {
    @Inject lateinit var session: PlaybackSession
    @Inject lateinit var settingsRepo: SettingsRepository
    @Inject lateinit var library: LibraryRepository
    @Inject lateinit var subtitleFinder: SubtitleFinderImpl

    private var videoView: SurfaceView? = null
    private var inPip by mutableStateOf(false)
    private var keepAliveInBackground = false
    private var orientationIndex = 0

    private val pipReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            session.coordinator.value?.togglePlayPause()
        }
    }

    private val audioManager get() = getSystemService(Context.AUDIO_SERVICE) as AudioManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (savedInstanceState == null) handleIntent(intent)

        ContextCompat.registerReceiver(
            this, pipReceiver, IntentFilter(PipActionReceiver.ACTION), ContextCompat.RECEIVER_NOT_EXPORTED,
        )

        setContent {
            val settings by settingsRepo.settings.collectAsState(initial = AppSettings())
            VideoSphereTheme(settings.themeMode, settings.dynamicColor) {
                val subtitlePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    uri?.let(::loadSubtitle)
                }
                BackHandler { closePlayer() }
                PlayerScreen(
                    host = this@PlayerActivity,
                    session = session,
                    settings = settings,
                    inPip = inPip,
                    onPickSubtitle = { subtitlePicker.launch(arrayOf("*/*")) },
                )
            }
        }

        // Decrypted vault playback: block screenshots / Recents thumbnails; cleared again for ordinary videos.
        lifecycleScope.launch {
            session.secureWindowRequired.collect { SecureWindow.apply(window, it) }
        }

        // Keep PiP params (aspect ratio, auto-enter, play/pause action) in sync with playback.
        lifecycleScope.launch {
            session.engine.state.collectLatest { updatePipParams() }
        }
        lifecycleScope.launch {
            session.engine.state.collectLatest { s ->
                val keepOn = settingsRepo.current.value.keepScreenOn && s.isPlaying
                if (keepOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent) {
        // Nothing from an external intent is trusted: the URI must pass the allow-list before it reaches the library
        // layer or LibVLC. Android's own URI grants (flags on the intent) still decide whether a content:// URI is readable.
        val raw: Uri? = runCatching {
            when (intent.action) {
                Intent.ACTION_VIEW -> intent.data
                Intent.ACTION_SEND ->
                    if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                    else @Suppress("DEPRECATION") intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                else -> null
            }
        }.getOrNull() // a wrong-typed EXTRA_STREAM must not crash the activity
        if (raw == null) {
            // Launched from the app UI (session already opened) or from the notification. Nothing to play: leave.
            if (session.coordinator.value == null) finish()
            return
        }
        val uri = UriGuard.validate(raw)
        if (uri == null) {
            Toast.makeText(this, R.string.unsupported_video_link, Toast.LENGTH_SHORT).show()
            if (session.coordinator.value == null) finish()
            return
        }
        lifecycleScope.launch {
            val video = library.describeExternal(uri.toString())
            session.open(listOf(video.toQueueItem()), 0)
        }
    }

    private fun loadSubtitle(uri: Uri) {
        lifecycleScope.launch {
            var name = uri.lastPathSegment ?: "subtitle.srt"
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0)?.let { n -> name = n }
            }
            val file = subtitleFinder.copyToCache(uri, name)
            if (file != null) session.coordinator.value?.addExternalSubtitle(Uri.fromFile(file).toString())
        }
    }

    // --- lifecycle -------------------------------------------------------------------------------

    override fun onStart() {
        super.onStart()
        stopService(Intent(this, PlaybackService::class.java))
        keepAliveInBackground = false
        videoView?.let { session.engine.attachSurface(it) }
        hideSystemBars()
    }

    override fun onStop() {
        super.onStop()
        session.coordinator.value?.saveProgress()
        if (isInPictureInPictureMode) return // handled in onPictureInPictureModeChanged
        val engine = session.engine
        val s = settingsRepo.current.value
        if (!isFinishing && s.backgroundAudio && engine.state.value.isPlaying) {
            engine.detachSurface(videoView) // audio keeps playing, video output stops
            keepAliveInBackground = true
            // May throw on Android 12+ (ForegroundServiceStartNotAllowedException) or if the FGS permission is denied.
            // Fall back to pausing rather than crashing; audio would otherwise be killed with the process anyway.
            val started = runCatching {
                ContextCompat.startForegroundService(this, Intent(this, PlaybackService::class.java))
            }.isSuccess
            if (!started) {
                keepAliveInBackground = false
                engine.pause()
            }
        } else if (engine.state.value.status == PlaybackStatus.PLAYING) {
            session.coordinator.value?.engine?.pause()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        runCatching { unregisterReceiver(pipReceiver) }
        videoView?.let { session.engine.detachSurface(it) }
        if (!isChangingConfigurations && !keepAliveInBackground) session.close()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // Android 12+ uses setAutoEnterEnabled; older versions must enter explicitly.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && shouldAutoPip()) enterPip()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPip = isInPictureInPictureMode
        // Leaving PiP while only CREATED (not STARTED) means the user closed the PiP window.
        if (!isInPictureInPictureMode && lifecycle.currentState == Lifecycle.State.CREATED) {
            session.close()
            finish()
        }
    }

    // --- PlayerHost ------------------------------------------------------------------------------

    private fun shouldAutoPip() =
        settingsRepo.current.value.autoPip && session.engine.state.value.isPlaying

    override fun enterPip() {
        if (!packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        runCatching { enterPictureInPictureMode(buildPipParams()) }
    }

    private fun buildPipParams(): PictureInPictureParams {
        val s = session.engine.state.value
        val b = PictureInPictureParams.Builder()
        if (s.videoWidth > 0 && s.videoHeight > 0) {
            // Android rejects ratios outside 1:2.39 .. 2.39:1.
            val ratio = (s.videoWidth.toFloat() / s.videoHeight).coerceIn(0.42f, 2.39f)
            b.setAspectRatio(Rational((ratio * 1000).toInt(), 1000))
        }
        val playing = s.isPlaying
        val pi = PendingIntent.getBroadcast(
            this, 0, Intent(PipActionReceiver.ACTION).setPackage(packageName),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val icon = Icon.createWithResource(
            this, if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
        )
        b.setActions(listOf(RemoteAction(icon, if (playing) "Pause" else "Play", "Toggle playback", pi)))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            b.setAutoEnterEnabled(shouldAutoPip())
            b.setSeamlessResizeEnabled(false)
        }
        return b.build()
    }

    private fun updatePipParams() {
        if (!packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        runCatching { setPictureInPictureParams(buildPipParams()) }
    }

    override fun cycleOrientation(): String {
        val modes = listOf(
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED to "Auto rotate",
            ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE to "Landscape",
            ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT to "Portrait",
            ActivityInfo.SCREEN_ORIENTATION_LOCKED to "Locked",
        )
        orientationIndex = (orientationIndex + 1) % modes.size
        requestedOrientation = modes[orientationIndex].first
        return modes[orientationIndex].second
    }

    override fun brightness(): Float {
        val w = window.attributes.screenBrightness
        if (w >= 0f) return w
        return runCatching { Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f }.getOrDefault(0.5f)
    }

    override fun setBrightness(value: Float) {
        val lp = window.attributes
        lp.screenBrightness = value.coerceIn(0.01f, 1f)
        window.attributes = lp
    }

    override fun volume(): Float {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
    }

    override fun setVolume(fraction: Float) {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, (fraction.coerceIn(0f, 1f) * max).toInt(), 0)
    }

    override fun onVideoView(view: SurfaceView?) {
        videoView = view
        if (view != null) session.engine.attachSurface(view)
    }

    override fun closePlayer() {
        session.close()
        finish()
    }

    override fun saveProgress() {
        session.coordinator.value?.saveProgress()
    }

    private fun hideSystemBars() {
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }
}

/** Holds the PiP action name. The live receiver is registered at runtime (not exported) by [PlayerActivity]; this class is not declared in the manifest. */
class PipActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Unit

    companion object {
        const val ACTION = "com.patronhubdevs.videosphere.PIP_TOGGLE"
    }
}

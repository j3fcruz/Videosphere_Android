package com.patronhubdevs.videosphere.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.patronhubdevs.videosphere.R
import com.patronhubdevs.videosphere.core.engine.PlaybackStatus
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Foreground service that exists ONLY while the user has opted into background audio and video playback was
 * sent to the background. It holds no playback logic: it keeps the process alive and shows transport controls.
 * It stops itself as soon as playback ends, errors, or the session is closed.
 */
@AndroidEntryPoint
class PlaybackService : Service() {
    @Inject lateinit var session: PlaybackSession

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.playback_channel), NotificationManager.IMPORTANCE_LOW),
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // The service is started with startForegroundService(); Android requires startForeground() within a few
        // seconds even if we are about to stop, otherwise the process is killed with ForegroundServiceDidNotStart.
        val coordinator = session.coordinator.value
        if (coordinator == null) {
            startForegroundCompat(build("", false))
            stopSelf()
            return START_NOT_STICKY
        }
        when (intent?.action) {
            ACTION_TOGGLE -> coordinator.togglePlayPause()
            ACTION_NEXT -> coordinator.next()
            ACTION_PREV -> coordinator.previous()
            ACTION_CLOSE -> {
                startForegroundCompat(build("", false))
                session.close()
                stopSelf()
                return START_NOT_STICKY
            }
        }
        startForegroundCompat(build(coordinator.state.value.current?.title.orEmpty(), session.engine.state.value.isPlaying))
        if (job == null) {
            job = scope.launch {
                combine(session.coordinator, session.engine.state) { c, s -> c to s }.collectLatest { (c, s) ->
                    if (c == null || s.status == PlaybackStatus.ERROR || s.status == PlaybackStatus.ENDED && !c.state.value.hasNext) {
                        stopSelf()
                    } else {
                        getSystemService(NotificationManager::class.java)
                            .notify(ID, build(c.state.value.current?.title.orEmpty(), s.isPlaying))
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun startForegroundCompat(n: Notification) {
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else startForeground(ID, n)
    }

    private fun action(act: String, label: String, icon: Int): NotificationCompat.Action {
        val pi = PendingIntent.getService(
            this, act.hashCode(), Intent(this, PlaybackService::class.java).setAction(act),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Action(icon, label, pi)
    }

    private fun build(title: String, playing: Boolean): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, PlayerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title.ifEmpty { getString(R.string.app_name) })
            .setContentText(if (playing) "Playing" else "Paused")
            .setContentIntent(open)
            .setOnlyAlertOnce(true)
            .setOngoing(playing)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE) // no video titles on the lock screen
            .addAction(action(ACTION_PREV, "Previous", android.R.drawable.ic_media_previous))
            .addAction(action(ACTION_TOGGLE, if (playing) "Pause" else "Play",
                if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play))
            .addAction(action(ACTION_NEXT, "Next", android.R.drawable.ic_media_next))
            .addAction(action(ACTION_CLOSE, "Close", android.R.drawable.ic_menu_close_clear_cancel))
            .build()
    }

    companion object {
        private const val CHANNEL = "playback"
        private const val ID = 1
        const val ACTION_TOGGLE = "com.patronhubdevs.videosphere.TOGGLE"
        const val ACTION_NEXT = "com.patronhubdevs.videosphere.NEXT"
        const val ACTION_PREV = "com.patronhubdevs.videosphere.PREV"
        const val ACTION_CLOSE = "com.patronhubdevs.videosphere.CLOSE"
    }
}

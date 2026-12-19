package com.example.rtmp.service

import android.app.Notification
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.example.rtmp.MainActivity
import com.example.rtmp.R
import com.example.rtmp.stream.LiveStats
import com.example.rtmp.stream.RtmpEngine
import com.example.rtmp.stream.StreamConfig
import com.example.rtmp.stream.StreamState
import com.example.rtmp.stream.VideoSourceType
import com.example.rtmp.util.AppLog
import com.example.rtmp.util.formatBitrate
import com.example.rtmp.util.formatDuration
import com.example.rtmp.util.text
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** Foreground service that keeps the RTMP session alive while the app is in the background. */
class StreamService : Service() {

    inner class LocalBinder : Binder() {
        val engine: RtmpEngine get() = this@StreamService.engine
        val service: StreamService get() = this@StreamService
    }

    private val binder = LocalBinder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    lateinit var engine: RtmpEngine
        private set

    private var projection: MediaProjection? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var isForeground = false
    private var appliedTypes = 0
    private var lastNotificationText = ""
    private var clientCount = 0

    override fun onCreate() {
        super.onCreate()
        engine = RtmpEngine(this)
        createChannel()
        scope.launch {
            engine.state.collectLatest { state ->
                syncForeground(state)
                updateNotification(state, engine.config.value, engine.stats.value)
            }
        }
        scope.launch {
            engine.stats.collectLatest { stats ->
                updateNotification(engine.state.value, engine.config.value, stats)
            }
        }
        scope.launch {
            engine.hasProjection.collectLatest { syncForeground(engine.state.value) }
        }
    }

    override fun onBind(intent: Intent?): IBinder {
        clientCount++
        return binder
    }

    override fun onUnbind(intent: Intent?): Boolean {
        clientCount--
        if (clientCount <= 0 && !engine.isStreaming) stopSelf()
        return false
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            engine.stop()
            stopForegroundCompat()
            stopSelf()
        }
        return START_NOT_STICKY
    }

    /** Must be called while the app is visible; the projection token is single-use. */
    @SuppressLint("InlinedApi")
    fun startScreenCapture(resultCode: Int, data: Intent): Boolean {
        ensureForeground(foregroundTypes(engine.config.value) or
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        val manager = getSystemService(MediaProjectionManager::class.java)
        val mediaProjection = runCatching { manager.getMediaProjection(resultCode, data) }.getOrNull()
            ?: return false
        mediaProjection.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                mainHandler.post { handleProjectionStopped() }
            }
        }, mainHandler)
        projection = mediaProjection
        engine.setProjection(mediaProjection)
        return true
    }

    private fun handleProjectionStopped() {
        projection = null
        engine.onProjectionStopped()
        stopForegroundCompat()
    }

    private fun syncForeground(state: StreamState) {
        val streaming = state is StreamState.Connecting ||
            state is StreamState.Live ||
            state is StreamState.Reconnecting
        // A live MediaProjection session dies when its foreground service type goes away,
        // so the service must stay in the foreground while a projection token is held.
        val keepAlive = streaming || engine.hasProjection.value
        if (streaming) acquireWakeLock() else releaseWakeLock()
        if (keepAlive) {
            ensureForeground(foregroundTypes(engine.config.value))
        } else {
            if (isForeground) stopForegroundCompat()
        }
    }

    @SuppressLint("WakelockTimeout")
    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val power = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "rtmp:stream").apply {
            setReferenceCounted(false)
            acquire()
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
    }

    private fun ensureForeground(types: Int) {
        // Re-asserting an unchanged type is both pointless and, for mediaProjection, rejected by
        // Android 14+ once the app is in the background.
        if (isForeground && types == appliedTypes) return
        val config = engine.config.value
        val notification = buildNotification(engine.state.value, config, engine.stats.value)
        val started = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notification, types)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }.onFailure { AppLog.e(TAG, "startForeground failed (types=$types)", it) }.isSuccess
        if (!started) return
        isForeground = true
        appliedTypes = types
    }

    private fun stopForegroundCompat() {
        if (!isForeground) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        isForeground = false
        appliedTypes = 0
        lastNotificationText = ""
    }

    private fun updateNotification(state: StreamState, config: StreamConfig, stats: LiveStats) {
        if (!isForeground) return
        val text = notificationText(state, stats)
        if (text == lastNotificationText) return
        lastNotificationText = text
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification(state, config, stats))
    }

    private fun notificationText(state: StreamState, stats: LiveStats): String = when (state) {
        is StreamState.Live -> getString(
            R.string.notification_live,
            formatDuration(stats.durationMs),
            formatBitrate(stats.bitrateBps),
        )
        is StreamState.Connecting -> getString(R.string.notification_connecting)
        is StreamState.Reconnecting -> getString(R.string.notification_reconnecting)
        is StreamState.Error -> state.reason.text(this)
        else -> getString(R.string.notification_preparing)
    }

    private fun buildNotification(
        state: StreamState,
        config: StreamConfig,
        stats: LiveStats,
    ): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, StreamService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val title = when {
            config.videoEnabled -> getString(R.string.notification_video_title)
            else -> getString(R.string.notification_audio_title)
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_stream)
            .setContentTitle(title)
            .setContentText(notificationText(state, stats))
            .setOngoing(state !is StreamState.Error)
            .setSilent(true)
            .setContentIntent(openApp)
            .addAction(0, getString(R.string.notification_action_stop), stopIntent)
            .build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.channel_stream_status),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.channel_stream_status_desc)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    @SuppressLint("InlinedApi")
    private fun foregroundTypes(config: StreamConfig): Int {
        var types = 0
        if (config.videoEnabled) {
            types = types or if (config.videoSource == VideoSourceType.SCREEN) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
            }
        }
        if (config.audio.micEnabled) types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        if (config.audio.internalEnabled) types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        return if (types == 0) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else types
    }

    override fun onDestroy() {
        scope.cancel()
        runCatching { engine.release() }
        runCatching { projection?.stop() }
        projection = null
        releaseWakeLock()
        super.onDestroy()
    }

    private companion object {
        const val CHANNEL_ID = "stream_status"
        const val NOTIFICATION_ID = 42
        const val ACTION_STOP = "com.example.rtmp.action.STOP"
        const val TAG = "StreamService"

    }
}

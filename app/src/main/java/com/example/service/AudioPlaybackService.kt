package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.Build
import android.os.IBinder
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import com.example.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class AudioPlaybackState(
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val title: String = "",
    val url: String = "",
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 1L,
    val error: String? = null
)

class AudioPlaybackService : Service() {

    inner class LocalBinder : Binder() {
        fun getService(): AudioPlaybackService = this@AudioPlaybackService
    }

    private val binder = LocalBinder()
    private var exoPlayer: ExoPlayer? = null

    private val serviceScope = CoroutineScope(Dispatchers.Main + Job())
    private var positionTrackerJob: Job? = null

    private val _playbackState = MutableStateFlow(AudioPlaybackState())
    val playbackState: StateFlow<AudioPlaybackState> = _playbackState.asStateFlow()

    companion object {
        const val CHANNEL_ID = "archive_audio_playback_channel"
        private const val CHANNEL_NAME = "Archive Audio Playback"
        private const val NOTIFICATION_ID = 2002

        const val ACTION_PLAY = "com.example.action.PLAY"
        const val ACTION_PAUSE = "com.example.action.PAUSE"
        const val ACTION_REWIND = "com.example.action.REWIND"
        const val ACTION_STOP = "com.example.action.STOP"

        const val EXTRA_URL = "extra_audio_url"
        const val EXTRA_TITLE = "extra_audio_title"

        fun startAudio(context: Context, url: String, title: String) {
            val intent = Intent(context, AudioPlaybackService::class.java).apply {
                action = ACTION_PLAY
                putExtra(EXTRA_URL, url)
                putExtra(EXTRA_TITLE, title)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopAudio(context: Context) {
            val intent = Intent(context, AudioPlaybackService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()

        val renderersFactory = DefaultRenderersFactory(applicationContext).apply {
            setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)
            setMediaCodecSelector(MediaCodecSelector.DEFAULT)
            setEnableDecoderFallback(true)
        }

        exoPlayer = ExoPlayer.Builder(applicationContext, renderersFactory).build().apply {
            addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(state: Int) {
                    val isBuffering = state == Player.STATE_BUFFERING
                    val duration = if (duration > 0) duration else 1L
                    _playbackState.value = _playbackState.value.copy(
                        isBuffering = isBuffering,
                        durationMs = duration
                    )
                    updateNotification()
                }

                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    _playbackState.value = _playbackState.value.copy(isPlaying = isPlaying)
                    if (isPlaying) {
                        startTrackingPosition()
                    } else {
                        stopTrackingPosition()
                    }
                    updateNotification()
                }

                override fun onPlayerError(error: PlaybackException) {
                    _playbackState.value = _playbackState.value.copy(
                        isBuffering = false,
                        error = error.localizedMessage ?: "Audio playback failed"
                    )
                    updateNotification()
                }
            })
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY -> {
                val newUrl = intent.getStringExtra(EXTRA_URL)
                val newTitle = intent.getStringExtra(EXTRA_TITLE) ?: "Internet Archive Audio"

                if (!newUrl.isNullOrBlank()) {
                    val isDifferentUrl = newUrl != _playbackState.value.url
                    _playbackState.value = _playbackState.value.copy(
                        title = newTitle,
                        url = newUrl,
                        error = null
                    )

                    startForegroundWithNotification()

                    if (isDifferentUrl) {
                        exoPlayer?.setMediaItem(MediaItem.fromUri(newUrl))
                        exoPlayer?.prepare()
                    }
                    exoPlayer?.play()
                } else {
                    exoPlayer?.play()
                    updateNotification()
                }
            }

            ACTION_PAUSE -> {
                exoPlayer?.pause()
                updateNotification()
            }

            ACTION_REWIND -> {
                exoPlayer?.let { player ->
                    val newPos = (player.currentPosition - 10000L).coerceAtLeast(0L)
                    player.seekTo(newPos)
                }
                updateNotification()
            }

            ACTION_STOP -> {
                stopPlaybackAndForeground()
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder = binder

    fun play() {
        exoPlayer?.play()
    }

    fun pause() {
        exoPlayer?.pause()
    }

    fun seekTo(positionMs: Long) {
        exoPlayer?.seekTo(positionMs)
    }

    fun rewind10Seconds() {
        exoPlayer?.let { player ->
            val newPos = (player.currentPosition - 10000L).coerceAtLeast(0L)
            player.seekTo(newPos)
        }
    }

    private fun startForegroundWithNotification() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification() {
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        notificationManager?.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun buildNotification(): Notification {
        val state = _playbackState.value
        val isPlaying = state.isPlaying
        val title = state.title.ifBlank { "Archive Audio Stream" }

        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openAppPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val playPauseActionIntent = Intent(this, AudioPlaybackService::class.java).apply {
            action = if (isPlaying) ACTION_PAUSE else ACTION_PLAY
        }
        val playPausePendingIntent = PendingIntent.getService(
            this,
            1,
            playPauseActionIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val rewindActionIntent = Intent(this, AudioPlaybackService::class.java).apply {
            action = ACTION_REWIND
        }
        val rewindPendingIntent = PendingIntent.getService(
            this,
            2,
            rewindActionIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopActionIntent = Intent(this, AudioPlaybackService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            3,
            stopActionIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val playPauseIcon = if (isPlaying) {
            android.R.drawable.ic_media_pause
        } else {
            android.R.drawable.ic_media_play
        }
        val playPauseLabel = if (isPlaying) "Pause" else "Play"

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(title)
            .setContentText(if (state.error != null) state.error else if (isPlaying) "Playing in background" else "Paused")
            .setContentIntent(openAppPendingIntent)
            .setOngoing(isPlaying)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(android.R.drawable.ic_media_rew, "Rewind 10s", rewindPendingIntent)
            .addAction(playPauseIcon, playPauseLabel, playPausePendingIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Close", stopPendingIntent)
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(if (state.error != null) state.error else if (isPlaying) "Streaming in background with persistent notification controls" else "Playback paused")
            )
            .build()
    }

    private fun startTrackingPosition() {
        positionTrackerJob?.cancel()
        positionTrackerJob = serviceScope.launch {
            while (isActive) {
                exoPlayer?.let { player ->
                    _playbackState.value = _playbackState.value.copy(
                        currentPositionMs = player.currentPosition,
                        durationMs = if (player.duration > 0) player.duration else 1L
                    )
                }
                delay(500L)
            }
        }
    }

    private fun stopTrackingPosition() {
        positionTrackerJob?.cancel()
    }

    private fun stopPlaybackAndForeground() {
        stopTrackingPosition()
        exoPlayer?.stop()
        _playbackState.value = AudioPlaybackState()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Controls background audio playback with system notifications"
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        stopTrackingPosition()
        exoPlayer?.release()
        exoPlayer = null
    }
}

package com.example.aivlc

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder

class AudioService : Service() {

    companion object {
        const val CHANNEL_ID = "aivlc_playback"
        const val NOTIF_ID = 1201
        const val ACTION_START = "com.example.aivlc.START"
        const val ACTION_STOP = "com.example.aivlc.STOP"
        const val ACTION_PLAY = "com.example.aivlc.PLAY"
        const val ACTION_PAUSE = "com.example.aivlc.PAUSE"
        const val ACTION_NEXT = "com.example.aivlc.NEXT"
        const val ACTION_PREV = "com.example.aivlc.PREV"

        var onPlay: (() -> Unit)? = null
        var onPause: (() -> Unit)? = null
        var onNext: (() -> Unit)? = null
        var onPrev: (() -> Unit)? = null
        var onStop: (() -> Unit)? = null
        var isRunning = false

        fun start(context: Context, title: String, subtitle: String) {
            val intent = Intent(context, AudioService::class.java).apply {
                action = ACTION_START
                putExtra("title", title)
                putExtra("subtitle", subtitle)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                context.startForegroundService(intent)
            else context.startService(intent)
        }

        fun update(context: Context, title: String, subtitle: String) {
            if (!isRunning) return
            val intent = Intent(context, AudioService::class.java).apply {
                action = ACTION_START
                putExtra("title", title)
                putExtra("subtitle", subtitle)
            }
            context.startService(intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, AudioService::class.java))
        }
    }

    private lateinit var session: MediaSession
    private var title = "AI VLC"
    private var subtitle = "Live TV"

    override fun onCreate() {
        super.onCreate()
        session = MediaSession(this, "AIVLC").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() { AudioService.onPlay?.invoke() }
                override fun onPause() { AudioService.onPause?.invoke() }
                override fun onStop() { AudioService.onStop?.invoke(); stopSelf() }
                override fun onSkipToNext() { AudioService.onNext?.invoke() }
                override fun onSkipToPrevious() { AudioService.onPrev?.invoke() }
            })
            isActive = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY -> onPlay?.invoke()
            ACTION_PAUSE -> onPause?.invoke()
            ACTION_NEXT -> onNext?.invoke()
            ACTION_PREV -> onPrev?.invoke()
            ACTION_STOP -> { onStop?.invoke(); stopSelf(); return START_NOT_STICKY }
        }
        title = intent?.getStringExtra("title") ?: title
        subtitle = intent?.getStringExtra("subtitle") ?: subtitle

        createChannel()
        startForeground(NOTIF_ID, buildNotification())
        isRunning = true
        session.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, subtitle)
                .build()
        )
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
                    PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_SKIP_TO_NEXT or
                    PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_STOP)
                .setState(PlaybackState.STATE_PLAYING, 0, 1f)
                .build()
        )
        return START_NOT_STICKY
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val ch = NotificationChannel(CHANNEL_ID, "Playback", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Live TV and radio playback"
                setShowBadge(false)
            }
            nm.createNotificationChannel(ch)
        }
    }

    private fun pending(action: String, code: Int): PendingIntent {
        val intent = Intent(this, AudioService::class.java).apply { this.action = action }
        return PendingIntent.getService(this, code, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            Notification.Builder(this, CHANNEL_ID)
        else Notification.Builder(this)

        builder.setContentTitle(title)
            .setContentText(subtitle)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentIntent(open)
            .setOngoing(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(Notification.Action.Builder(
                android.graphics.drawable.Icon.createWithResource(this, android.R.drawable.ic_media_previous),
                "Previous", pending(ACTION_PREV, 1)).build())
            .addAction(Notification.Action.Builder(
                android.graphics.drawable.Icon.createWithResource(this, android.R.drawable.ic_media_play),
                "Play", pending(ACTION_PLAY, 2)).build())
            .addAction(Notification.Action.Builder(
                android.graphics.drawable.Icon.createWithResource(this, android.R.drawable.ic_media_pause),
                "Pause", pending(ACTION_PAUSE, 3)).build())
            .addAction(Notification.Action.Builder(
                android.graphics.drawable.Icon.createWithResource(this, android.R.drawable.ic_media_next),
                "Next", pending(ACTION_NEXT, 4)).build())

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            builder.setStyle(Notification.MediaStyle().setMediaSession(session.sessionToken).setShowActionsInCompactView(1, 2, 3))
        }
        return builder.build()
    }

    override fun onDestroy() {
        isRunning = false
        session.isActive = false
        session.release()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}

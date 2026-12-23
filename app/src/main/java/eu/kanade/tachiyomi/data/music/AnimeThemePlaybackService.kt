package eu.kanade.tachiyomi.data.music

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.os.IBinder
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.media.app.NotificationCompat.MediaStyle
import coil3.imageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Size
import coil3.toBitmap
import eu.kanade.presentation.home.upgradeThemeArtworkUrl
import eu.kanade.tachiyomi.data.notification.Notifications
import eu.kanade.tachiyomi.ui.main.MainActivity
import eu.kanade.tachiyomi.util.system.notificationBuilder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import mihon.icons.materialsymbols.R as MaterialSymbolsR

/**
 * Foreground media service that keeps AnimeThemes playback alive in background
 * and publishes a MediaSession media-style notification with album art & transport controls.
 */
class AnimeThemePlaybackService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var mediaSession: MediaSessionCompat
    private var cachedArtUrl: String? = null
    private var cachedArtBitmap: Bitmap? = null
    private var artLoadJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        mediaSession = MediaSessionCompat(this, "AnimeThemePlayback").apply {
            setCallback(
                object : MediaSessionCompat.Callback() {
                    override fun onPlay() {
                        AnimeThemePlaybackManager.play()
                    }

                    override fun onPause() {
                        AnimeThemePlaybackManager.pause()
                    }

                    override fun onSkipToNext() {
                        AnimeThemePlaybackManager.skipNext()
                    }

                    override fun onSkipToPrevious() {
                        AnimeThemePlaybackManager.skipPrevious()
                    }

                    override fun onSeekTo(pos: Long) {
                        AnimeThemePlaybackManager.seekToMs(pos)
                    }

                    override fun onStop() {
                        AnimeThemePlaybackManager.stop()
                    }
                },
            )
            isActive = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Must invoke startForeground right away on Android 12+ before handling actions
        val initialSong = AnimeThemePlaybackManager.currentSong
        if (initialSong == null && intent?.action != ACTION_STOP) {
            promoteEmptyForegroundAndStop()
            return START_NOT_STICKY
        }

        // Promote to foreground immediately so Android 12+ FGS timeouts never trigger
        val initialNotification = buildMediaNotification()
        runCatching {
            ServiceCompat.startForeground(
                this,
                Notifications.ID_THEME_PLAYER,
                initialNotification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
            )
        }

        when (intent?.action) {
            ACTION_TOGGLE_PLAY -> AnimeThemePlaybackManager.togglePlay()
            ACTION_PREV -> AnimeThemePlaybackManager.skipPrevious()
            ACTION_NEXT -> AnimeThemePlaybackManager.skipNext()
            ACTION_STOP -> {
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
                AnimeThemePlaybackManager.stop()
                return START_NOT_STICKY
            }
        }

        val current = AnimeThemePlaybackManager.currentSong
        if (current == null) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val artUrl = upgradeThemeArtworkUrl(current.artworkUrl) ?: AnimeThemePlaybackManager.fallbackArtworkUrl
        if (artUrl != cachedArtUrl) {
            cachedArtUrl = artUrl
            cachedArtBitmap = null
            fetchAlbumArtBitmap(artUrl)
        }

        updateSessionMetadataAndState()
        val notification = buildMediaNotification()
        runCatching {
            NotificationManagerCompat.from(this).notify(Notifications.ID_THEME_PLAYER, notification)
        }
        return START_NOT_STICKY
    }

    private fun promoteEmptyForegroundAndStop() {
        val fallback = notificationBuilder(Notifications.CHANNEL_THEME_PLAYER) {
            setSmallIcon(MaterialSymbolsR.drawable.rounded_music_note)
            setContentTitle("Anime Music Player")
            setSilent(true)
        }.build()
        runCatching {
            ServiceCompat.startForeground(
                this,
                Notifications.ID_THEME_PLAYER,
                fallback,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
            )
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun fetchAlbumArtBitmap(artUrl: String?) {
        artLoadJob?.cancel()
        if (artUrl.isNullOrBlank()) return
        artLoadJob = serviceScope.launch(Dispatchers.IO) {
            val loaded = runCatching {
                val request = ImageRequest.Builder(this@AnimeThemePlaybackService)
                    .data(artUrl)
                    .size(Size(320, 320))
                    .allowHardware(false)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .build()
                val result = this@AnimeThemePlaybackService.imageLoader.execute(request)
                (result as? SuccessResult)?.image?.toBitmap()
            }.getOrNull() ?: return@launch

            launch(Dispatchers.Main.immediate) {
                if (cachedArtUrl == artUrl && AnimeThemePlaybackManager.hasActiveTrack) {
                    cachedArtBitmap = loaded
                    updateSessionMetadataAndState()
                    val notification = buildMediaNotification()
                    runCatching {
                        NotificationManagerCompat.from(this@AnimeThemePlaybackService)
                            .notify(Notifications.ID_THEME_PLAYER, notification)
                    }
                }
            }
        }
    }

    private fun updateSessionMetadataAndState() {
        val song = AnimeThemePlaybackManager.currentSong ?: return
        val animeTitle = AnimeThemePlaybackManager.animeTitle
        val artistText = listOfNotNull(song.artist ?: song.albumName, animeTitle.takeIf { it.isNotBlank() })
            .joinToString(" · ")
        val durMs = if (AnimeThemePlaybackManager.durationSec > 0f) {
            (AnimeThemePlaybackManager.durationSec * 1000f).toLong()
        } else {
            song.durationMs ?: 0L
        }

        val metadata = MediaMetadataCompat.Builder()
            .putString(MediaMetadataCompat.METADATA_KEY_TITLE, song.title)
            .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, artistText)
            .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, animeTitle)
            .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, durMs)
            .apply {
                cachedArtBitmap?.let { putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, it) }
            }
            .build()
        mediaSession.setMetadata(metadata)

        val pbState = when {
            AnimeThemePlaybackManager.isBuffering -> PlaybackStateCompat.STATE_BUFFERING
            AnimeThemePlaybackManager.isPlaying -> PlaybackStateCompat.STATE_PLAYING
            else -> PlaybackStateCompat.STATE_PAUSED
        }
        val actions = PlaybackStateCompat.ACTION_PLAY or
            PlaybackStateCompat.ACTION_PAUSE or
            PlaybackStateCompat.ACTION_PLAY_PAUSE or
            PlaybackStateCompat.ACTION_SEEK_TO or
            PlaybackStateCompat.ACTION_STOP or
            (if (AnimeThemePlaybackManager.hasPrevious) PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS else 0L) or
            (if (AnimeThemePlaybackManager.hasNext) PlaybackStateCompat.ACTION_SKIP_TO_NEXT else 0L)

        mediaSession.setPlaybackState(
            PlaybackStateCompat.Builder()
                .setActions(actions)
                .setState(
                    pbState,
                    (AnimeThemePlaybackManager.currentSec * 1000f).toLong(),
                    if (AnimeThemePlaybackManager.isPlaying) 1f else 0f,
                )
                .build(),
        )
    }

    private fun buildMediaNotification() = notificationBuilder(Notifications.CHANNEL_THEME_PLAYER) {
        val song = AnimeThemePlaybackManager.currentSong
        val title = song?.title ?: "Anime Music"
        val subtitle = listOfNotNull(
            song?.artist ?: song?.albumName,
            song?.label,
            AnimeThemePlaybackManager.animeTitle.takeIf { it.isNotBlank() },
        ).joinToString(" · ")

        setSmallIcon(MaterialSymbolsR.drawable.rounded_music_note)
        setContentTitle(title)
        setContentText(subtitle)
        cachedArtBitmap?.let { setLargeIcon(it) }
        setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        setOnlyAlertOnce(true)
        setOngoing(AnimeThemePlaybackManager.isPlaying)
        setShowWhen(false)

        val openPlayerIntent = Intent(this@AnimeThemePlaybackService, MainActivity::class.java).apply {
            action = MainActivity.INTENT_OPEN_THEME_PLAYER
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this@AnimeThemePlaybackService,
            1703,
            openPlayerIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        setContentIntent(contentPendingIntent)

        addAction(
            MaterialSymbolsR.drawable.rounded_filled_skip_previous,
            "Previous",
            servicePendingIntent(ACTION_PREV, 1),
        )
        addAction(
            if (AnimeThemePlaybackManager.isPlaying) {
                MaterialSymbolsR.drawable.rounded_filled_pause
            } else {
                MaterialSymbolsR.drawable.rounded_filled_play_arrow
            },
            if (AnimeThemePlaybackManager.isPlaying) "Pause" else "Play",
            servicePendingIntent(ACTION_TOGGLE_PLAY, 2),
        )
        addAction(
            MaterialSymbolsR.drawable.rounded_filled_skip_next,
            "Next",
            servicePendingIntent(ACTION_NEXT, 3),
        )
        addAction(
            MaterialSymbolsR.drawable.rounded_close,
            "Close",
            servicePendingIntent(ACTION_STOP, 4),
        )

        setStyle(
            MediaStyle()
                .setMediaSession(mediaSession.sessionToken)
                .setShowActionsInCompactView(0, 1, 2)
                .setShowCancelButton(true)
                .setCancelButtonIntent(servicePendingIntent(ACTION_STOP, 4)),
        )
    }.build()

    private fun servicePendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, AnimeThemePlaybackService::class.java).apply {
            this.action = action
        }
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    override fun onDestroy() {
        artLoadJob?.cancel()
        mediaSession.isActive = false
        mediaSession.release()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val ACTION_SYNC = "eu.kanade.tachiyomi.THEME_ACTION_SYNC"
        private const val ACTION_TOGGLE_PLAY = "eu.kanade.tachiyomi.THEME_ACTION_TOGGLE_PLAY"
        private const val ACTION_PREV = "eu.kanade.tachiyomi.THEME_ACTION_PREV"
        private const val ACTION_NEXT = "eu.kanade.tachiyomi.THEME_ACTION_NEXT"
        private const val ACTION_STOP = "eu.kanade.tachiyomi.THEME_ACTION_STOP"

        fun startOrUpdate(context: Context) {
            val intent = Intent(context, AnimeThemePlaybackService::class.java).apply {
                action = ACTION_SYNC
            }
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, AnimeThemePlaybackService::class.java))
            }
        }
    }
}

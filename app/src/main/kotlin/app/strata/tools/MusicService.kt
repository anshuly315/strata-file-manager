package app.strata.tools

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.core.content.ContextCompat
import app.strata.StrataActivity
import app.strata.R
import app.strata.vfs.Paths

/**
 * Keeps [Music] playing when Strata is not on the screen, and shows it with Android's own music controls:
 * in the notifications, on the lock screen and for headset buttons. While a song plays it is a foreground
 * service; paused, the controls stay and can be swiped away, which ends the music.
 */
class MusicService : Service() {
    private var session: MediaSession? = null
    private var listening = false
    // Headphones pulled out: the song must not carry on from the phone's speaker.
    private val unplugged = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = Music.pause()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Music", NotificationManager.IMPORTANCE_LOW).apply {
                description = "The song that is playing, with its controls"
                setShowBadge(false)
            },
        )
        session = MediaSession(this, "Strata music").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() = Music.resume()
                override fun onPause() = Music.pause()
                override fun onSkipToNext() = Music.next()
                override fun onSkipToPrevious() = Music.previous()
                override fun onSeekTo(pos: Long) = Music.seekTo(pos.toInt())
                override fun onStop() = Music.stop()
            })
            isActive = true
        }
        ContextCompat.registerReceiver(this, unplugged, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED)
        listening = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            TOGGLE -> Music.toggle()
            NEXT -> Music.next()
            PREVIOUS -> Music.previous()
            STOP -> Music.stop()
        }
        show()
        return START_NOT_STICKY
    }

    private fun show() {
        val manager = getSystemService(NotificationManager::class.java)
        val now = Music.now
        if (now.isEmpty()) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            manager.cancel(ID)
            stopSelf()
            return
        }
        val song = Music.song
        val title = song?.title ?: Paths.name(now).substringBeforeLast('.')
        val by = listOfNotNull(song?.artist, song?.album).joinToString(" · ")
        val art = song?.art?.asAndroidBitmap()
        session?.apply {
            setMetadata(
                MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, song?.artist)
                    .putString(MediaMetadata.METADATA_KEY_ALBUM, song?.album)
                    .putLong(MediaMetadata.METADATA_KEY_DURATION, Music.lengthMs.toLong())
                    .apply { if (art != null) putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art) }
                    .build(),
            )
            setPlaybackState(
                PlaybackState.Builder()
                    .setActions(
                        PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
                            PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                            PlaybackState.ACTION_SEEK_TO or PlaybackState.ACTION_STOP,
                    )
                    .setState(
                        if (Music.playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                        Music.positionMs.toLong(), if (Music.playing) 1f else 0f,
                    )
                    .build(),
            )
        }
        fun button(icon: Int, label: String, action: String, code: Int) = Notification.Action.Builder(
            Icon.createWithResource(this, icon), label,
            PendingIntent.getForegroundService(this, code, Intent(this, MusicService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE),
        ).build()
        // Opens the player on the song that plays, the way a tap on its file would.
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, StrataActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(app.strata.browser.EXTRA_FILE, if (Music.source.isNotEmpty() && Music.source != now && isPlaylist(Music.source)) Music.source else now)
                .putExtra(app.strata.browser.EXTRA_KEY, app.strata.widget.WidgetData.key(this)),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notice = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_strata)
            .setContentTitle(title)
            .setContentText(by.ifEmpty { null })
            .setLargeIcon(art)
            .setContentIntent(open)
            .setDeleteIntent(PendingIntent.getService(this, 9, Intent(this, MusicService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE))
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(Music.playing)
            .setShowWhen(false)
            .addAction(button(android.R.drawable.ic_media_previous, "Previous", PREVIOUS, 1))
            .addAction(
                if (Music.playing) button(android.R.drawable.ic_media_pause, "Pause", TOGGLE, 2)
                else button(android.R.drawable.ic_media_play, "Play", TOGGLE, 2),
            )
            .addAction(button(android.R.drawable.ic_media_next, "Next", NEXT, 3))
            .addAction(button(android.R.drawable.ic_menu_close_clear_cancel, "Stop", STOP, 4))
            .setStyle(Notification.MediaStyle().setMediaSession(session?.sessionToken).setShowActionsInCompactView(0, 1, 2))
            .build()
        if (Music.playing) {
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID, notice, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            else startForeground(ID, notice)
        } else {
            // Paused: no longer holding the phone awake, and the controls can be swiped away.
            stopForeground(STOP_FOREGROUND_DETACH)
            manager.notify(ID, notice)
        }
    }

    override fun onDestroy() {
        if (listening) runCatching { unregisterReceiver(unplugged) }
        session?.release()
        session = null
        running = false
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "music"
        private const val ID = 7301
        private const val TOGGLE = "app.strata.music.TOGGLE"
        private const val NEXT = "app.strata.music.NEXT"
        private const val PREVIOUS = "app.strata.music.PREVIOUS"
        private const val STOP = "app.strata.music.STOP"
        private var running = false

        private fun isPlaylist(path: String) = Paths.name(path).substringAfterLast('.').lowercase() in app.strata.vfs.Playlists.types

        /** Brings the controls in line with [Music]: starts the service when a song plays, ends it when none is left. */
        fun refresh(context: Context) {
            val intent = Intent(context, MusicService::class.java)
            when {
                Music.playing -> {
                    running = true
                    // Refused when Strata is not on the screen and nothing the person did led here.
                    runCatching { context.startForegroundService(intent) }
                }
                running -> runCatching { context.startService(intent) }
            }
        }
    }
}

package app.strata.net

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.strata.StrataActivity
import app.strata.R
import app.strata.ops.Operations
import app.strata.vfs.Paths
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** What plays on a television. The television fetches the file from this phone, so [CastService] keeps the phone awake for it. */
object Casting {
    /** True while the window for choosing a television and working it is open. */
    var open by mutableStateOf(false)
    var files by mutableStateOf(emptyList<String>())
        private set
    var at by mutableIntStateOf(0)
        private set
    var tv by mutableStateOf<Television?>(null)
        private set
    var status by mutableStateOf<CastStatus?>(null)
        private set
    /** 0 to 100, null for a set that keeps its volume to itself. */
    var volume by mutableStateOf<Int?>(null)
        private set
    var problem by mutableStateOf<String?>(null)
        private set

    val now: String? get() = files.getOrNull(at)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val line = Mutex()
    private var share: CastShare? = null
    private var watch: Job? = null
    private lateinit var app: Context

    fun canCast(path: String): Boolean = TvCast.canPlay(Paths.name(path)) && !Operations.fs.needsCopyToOpen(path)

    /** Offers [list] for a television, beginning at [first]. With one already playing it goes straight there. */
    fun offer(context: Context, list: List<String>, first: String = list.first()) {
        app = context.applicationContext
        files = list
        at = list.indexOf(first).coerceAtLeast(0)
        problem = null
        open = true
        if (tv != null) play()
    }

    fun start(chosen: Television) {
        tv = chosen
        volume = null
        share = share ?: CastShare()
        CastService.refresh(app)
        play()
    }

    /** Plays the file [by] places further on, if there is one. */
    fun step(by: Int) {
        if (at + by !in files.indices) return
        at += by
        play()
    }

    private fun play() {
        val set = tv ?: return
        val path = now ?: return
        val from = share ?: return
        status = null
        problem = null
        CastService.refresh(app)
        watch?.cancel()
        watch = scope.launch {
            try {
                tell { TvCast.play(set, from, File(path)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problem = "Couldn't play it there: ${e.message ?: "no answer"}"
            }
            if (volume == null) volume = tell { TvCast.volume(set) }
            follow(set, path)
        }
    }

    private suspend fun <T> tell(what: () -> T): T = line.withLock { withContext(Dispatchers.IO) { what() } }

    /** Asks the television once a second how far it is, and goes on to the next song or film when one has ended. */
    private suspend fun follow(set: Television, path: String) {
        var silent = 0
        var best = 0L
        var idle = 0
        val picture = TvCast.isPicture(path)
        while (scope.isActive) {
            delay(1000)
            val said = try {
                tell { TvCast.status(set) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (silent == 2) problem = "Waiting for ${set.name} to answer…"
                if (++silent >= 10) { end("${set.name} doesn't answer any more"); return }
                continue
            }
            if (silent > 2) problem = null
            silent = 0
            val was = status
            status = said
            if (was?.state != said.state) CastService.refresh(app)
            if (said.state == CastStatus.State.PLAYING) {
                // Remembered, because a set that has finished often says 0.
                best = maxOf(said.positionMs, best.takeIf { said.positionMs > it - 5000 } ?: 0)
                idle = 0
            } else if (++idle > 30 * 60) {
                end(null)
                return
            }
            val length = was?.durationMs ?: 0
            val finished = said.state == CastStatus.State.STOPPED && was?.state != CastStatus.State.STOPPED && length > 0 && best > length - 8000
            if (finished && !picture && at + 1 in files.indices) { scope.launch { step(1) }; return }
        }
    }

    private fun act(what: (Television) -> Unit) {
        val set = tv ?: return
        scope.launch {
            problem = try {
                tell { what(set) }
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.message ?: "The television doesn't answer"
            }
        }
    }

    fun toggle() = when (status?.state) {
        CastStatus.State.PLAYING -> act(TvCast::pause)
        CastStatus.State.PAUSED -> act(TvCast::resume)
        else -> play()
    }

    fun seek(ms: Long) = act { TvCast.seek(it, ms) }
    fun setVolume(level: Int) { volume = level; act { TvCast.setVolume(it, level) } }

    /** Stops the television and gives nothing out any more. */
    fun stop() {
        val set = tv
        end(null)
        if (set != null) scope.launch { runCatching { tell { TvCast.stop(set) } } }
    }

    private fun end(why: String?) {
        watch?.cancel()
        tv = null
        status = null
        volume = null
        problem = why
        val old = share
        share = null
        scope.launch(Dispatchers.IO) { runCatching { old?.close() } }
        CastService.refresh(app)
    }
}

/** Keeps the phone awake and its Wi-Fi on while a television fetches from it, with pause and stop in the notifications. */
class CastService : Service() {
    private var wake: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Shown before anything else: Android ends an app whose service is slow to say what it does.
        if (Build.VERSION.SDK_INT >= 29) startForeground(ID, notice(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK) else startForeground(ID, notice())
        when (intent?.action) {
            TOGGLE -> Casting.toggle()
            STOP -> Casting.stop()
        }
        if (Casting.tv == null) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        } else hold()
        return START_NOT_STICKY
    }

    private fun notice(): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Playing on a TV", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) },
        )
        fun button(icon: Int, label: String, action: String, code: Int) = Notification.Action.Builder(
            Icon.createWithResource(this, icon), label,
            PendingIntent.getForegroundService(this, code, Intent(this, CastService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE),
        ).build()
        val playing = Casting.status?.state == CastStatus.State.PLAYING
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_strata)
            .setContentTitle(Casting.now?.let(Paths::name) ?: "Playing on a TV")
            .setContentText(Casting.tv?.let { "On ${it.name}" })
            .setContentIntent(
                PendingIntent.getActivity(this, 0, Intent(this, StrataActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE),
            )
            .setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false)
            .addAction(if (playing) button(android.R.drawable.ic_media_pause, "Pause", TOGGLE, 1) else button(android.R.drawable.ic_media_play, "Play", TOGGLE, 1))
            .addAction(button(android.R.drawable.ic_menu_close_clear_cancel, "Stop", STOP, 2))
            .build()
    }

    @Suppress("DEPRECATION")
    private fun hold() {
        if (wake == null) wake = runCatching {
            getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "strata:cast").apply { setReferenceCounted(false); acquire(12 * 60 * 60 * 1000L) }
        }.getOrNull()
        if (wifi == null) wifi = runCatching {
            applicationContext.getSystemService(WifiManager::class.java).createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "strata:cast").apply { setReferenceCounted(false); acquire() }
        }.getOrNull()
    }

    override fun onDestroy() {
        runCatching { wake?.takeIf { it.isHeld }?.release() }
        runCatching { wifi?.takeIf { it.isHeld }?.release() }
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "cast"
        private const val ID = 7411
        private const val TOGGLE = "app.strata.cast.TOGGLE"
        private const val STOP = "app.strata.cast.STOP"

        fun refresh(context: Context) {
            val intent = Intent(context, CastService::class.java)
            if (Casting.tv != null) runCatching { context.startForegroundService(intent) }
            // Told, not stopped outright: Android ends an app whose service goes before it has shown its notice.
            else runCatching { context.startService(intent) }
        }
    }
}

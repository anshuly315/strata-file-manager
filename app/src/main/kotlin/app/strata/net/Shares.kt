package app.strata.net

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.strata.MainActivity
import app.strata.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.net.BindException

data class ShareState(
    val ftp: Boolean = false,
    val http: Boolean = false,
    /** True while a server is starting or stopping. */
    val busy: Boolean = false,
    val error: String? = null,
    /** This phone's addresses on the local network, when a server was last started. */
    val addresses: List<String> = emptyList(),
    val ftpPort: Int = 0,
    val httpPort: Int = 0,
) {
    val any: Boolean get() = ftp || http

    fun ftpAddress(): String? = if (ftp) addresses.firstOrNull()?.let { "ftp://$it:$ftpPort" } else null

    fun httpAddress(): String? = if (http) addresses.firstOrNull()?.let { "http://$it:$httpPort" } else null
}

/** The FTP server and the web share that let other devices reach this phone's files. */
object Shares {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private var ftp: FtpShare? = null
    private var http: HttpShare? = null

    private val _state = MutableStateFlow(ShareState())
    val state: StateFlow<ShareState> = _state.asStateFlow()

    /** Turns each server on or off. Settings come from [NetStore]; they are read when a server starts. */
    fun set(context: Context, wantFtp: Boolean, wantHttp: Boolean) {
        val app = context.applicationContext
        _state.value = _state.value.copy(busy = true, error = null)
        scope.launch {
            lock.withLock {
                Net.init(app)
                val setup = Net.store.data.value.share
                val root = File(setup.folder.ifBlank { Environment.getExternalStorageDirectory().absolutePath })
                var error: String? = setup.problem()
                if (error == null && (wantFtp || wantHttp) && !root.isDirectory) error = "${root.path} isn't a folder"

                if (!wantFtp || error != null) {
                    ftp?.stop()
                    ftp = null
                } else if (ftp == null) {
                    try {
                        ftp = FtpShare(ShareSettings(root, setup.ftpPort, setup.user, setup.password, setup.readOnly)).also { it.start() }
                    } catch (e: Exception) {
                        ftp = null
                        error = explain(e, "FTP", setup.ftpPort)
                    }
                }
                if (!wantHttp || error != null && http == null) {
                    http?.stop()
                    http = null
                } else if (http == null) {
                    try {
                        http = HttpShare(ShareSettings(root, setup.httpPort, setup.user, setup.password, setup.readOnly)).also { it.start() }
                    } catch (e: Exception) {
                        http = null
                        error = explain(e, "Web sharing", setup.httpPort)
                    }
                }
                val next = ShareState(
                    ftp = ftp != null,
                    http = http != null,
                    error = error,
                    addresses = LocalAddresses.find(),
                    ftpPort = setup.ftpPort,
                    httpPort = setup.httpPort,
                )
                _state.value = next
                if (next.any) {
                    try {
                        ContextCompat.startForegroundService(app, Intent(app, ShareService::class.java))
                    } catch (_: Exception) {
                        // Not allowed from the background; the servers run while the app is open.
                    }
                } else {
                    app.stopService(Intent(app, ShareService::class.java))
                }
            }
        }
    }

    fun stopAll(context: Context) = set(context, wantFtp = false, wantHttp = false)

    /** Looks up the phone's addresses again, for when Wi-Fi changed while a server runs. */
    fun refreshAddresses() {
        scope.launch { _state.value = _state.value.copy(addresses = LocalAddresses.find()) }
    }

    private fun explain(e: Exception, what: String, port: Int): String {
        var cause: Throwable? = e
        repeat(5) {
            if (cause is BindException) return "$what couldn't start: port $port is already in use. Pick another port."
            cause = cause?.cause
        }
        return "$what couldn't start: ${e.message ?: "unknown reason"}"
    }
}

/** Keeps the servers alive, and the phone reachable, while sharing is on. */
class ShareService : Service() {
    private var wake: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            Shares.stopAll(this)
            stopSelf()
            return START_NOT_STICKY
        }
        createChannel()
        val type = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            else -> 0
        }
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, build(Shares.state.value), type)
        } catch (_: Exception) {
            stopSelf()
            return START_NOT_STICKY
        }
        holdLocks()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        runCatching { wake?.takeIf { it.isHeld }?.release() }
        runCatching { wifi?.takeIf { it.isHeld }?.release() }
        // If Android ends the service, nothing should keep listening unseen.
        if (Shares.state.value.any) Shares.stopAll(this)
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    private fun holdLocks() {
        if (wake == null) {
            wake = runCatching {
                getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "strata:share").apply {
                    setReferenceCounted(false)
                    acquire(12 * 60 * 60 * 1000L)
                }
            }.getOrNull()
        }
        if (wifi == null) {
            wifi = runCatching {
                applicationContext.getSystemService(WifiManager::class.java)
                    .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "strata:share").apply {
                        setReferenceCounted(false)
                        acquire()
                    }
            }.getOrNull()
        }
    }

    private fun build(state: ShareState): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            this, 2, Intent(this, ShareService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val where = listOfNotNull(state.ftpAddress(), state.httpAddress()).joinToString("  ·  ")
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_strata)
            .setContentTitle("Sharing this phone's files")
            .setContentText(where.ifEmpty { "Connect to Wi-Fi to be reachable" })
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .addAction(0, "Stop sharing", stop)
            .build()
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "Sharing", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Shown while other devices can reach this phone's files"
                },
            )
        }
    }

    private companion object {
        const val CHANNEL = "sharing"
        const val NOTIFICATION_ID = 3
        const val ACTION_STOP = "app.strata.STOP_SHARING"
    }
}

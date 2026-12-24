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
import app.strata.StrataActivity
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
import app.strata.widget.ShareWidget
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import java.io.Closeable
import java.io.File
import java.net.BindException

/** The servers Strata can run on the phone. [key] is what settings and widgets store. */
enum class ShareKind(val key: String, val label: String, val scheme: String) {
    WEB("web", "Web sharing", "http"),
    FTP("ftp", "FTP server", "ftp"),
    SFTP("sftp", "SFTP server", "sftp"),
    SMB("smb", "Windows sharing", "smb"),
    FTPS("ftps", "Encrypted FTP", "ftps"),
    DLNA("dlna", "Play on a TV", "http"),
    ;

    fun port(setup: ShareSetup): Int = when (this) {
        WEB -> setup.httpPort
        FTP -> setup.ftpPort
        SFTP -> setup.sftpPort
        FTPS -> setup.ftpsPort
        SMB -> setup.smbPort
        DLNA -> setup.dlnaPort
    }

    companion object {
        fun of(keys: Collection<String>): Set<ShareKind> = entries.filter { it.key in keys }.toSet()
    }
}

data class ShareState(
    val on: Set<ShareKind> = emptySet(),
    /** True while a server is starting or stopping. */
    val busy: Boolean = false,
    val error: String? = null,
    /** This phone's addresses on the local network, when a server was last started. */
    val addresses: List<String> = emptyList(),
    val ports: Map<ShareKind, Int> = emptyMap(),
    /** What an SFTP program shows the first time it connects, to check it reached this phone. */
    val sshPrint: String? = null,
    /** The same for encrypted FTP's certificate. */
    val tlsPrint: String? = null,
    /** Devices waiting for a yes or no. */
    val waiting: List<String> = emptyList(),
    /** Whether web sharing was started encrypted. */
    val webSecure: Boolean = false,
    /** Windows sharing also answers on Windows' own port. */
    val smbUsual: Boolean = false,
) {
    val any: Boolean get() = on.isNotEmpty()
    val ftp: Boolean get() = ShareKind.FTP in on
    val http: Boolean get() = ShareKind.WEB in on

    /** What to type to reach [kind]; none for the media server, which televisions find by its name. */
    fun address(kind: ShareKind): String? =
        if (kind == ShareKind.SMB && kind in on) addresses.firstOrNull()?.let { "smb://$it${if (smbUsual) "" else ":${ports[kind]}"}/${SmbShare.SHARE}" }
        else if (kind in on && kind != ShareKind.DLNA) addresses.firstOrNull()?.let { "${if (kind == ShareKind.WEB && webSecure) "https" else kind.scheme}://$it:${ports[kind]}" } else null

    /** What to type on a Windows computer: the address itself, or a command when the port has to be named. */
    fun windows(user: String): String? = addresses.firstOrNull()?.takeIf { ShareKind.SMB in on }?.let {
        val place = "\\\\$it\\${SmbShare.SHARE}"
        if (smbUsual) place else "net use * $place /user:$user /tcpport:${ports[ShareKind.SMB]}"
    }

    fun ftpAddress(): String? = address(ShareKind.FTP)

    fun httpAddress(): String? = address(ShareKind.WEB)
}

/** The servers that let other devices reach this phone's files. */
object Shares {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private val servers = LinkedHashMap<ShareKind, Closeable>()
    private var gate: ShareGate? = null
    private var watching: Job? = null

    private val _state = MutableStateFlow(ShareState())
    val state: StateFlow<ShareState> = _state.asStateFlow()

    /** Turns one server on or off, leaving the others as they are. */
    fun set(context: Context, kind: ShareKind, on: Boolean) {
        val now = _state.value.on
        want(context, if (on) now + kind else now - kind)
    }

    /** Makes exactly [wanted] run. Settings come from [NetStore]; they are read when a server starts. */
    fun want(context: Context, wanted: Set<ShareKind>) {
        val app = context.applicationContext
        _state.value = _state.value.copy(busy = true, error = null)
        scope.launch {
            lock.withLock {
                Net.init(app)
                val setup = Net.store.data.value.share
                val storage = Environment.getExternalStorageDirectory()
                val picked = (listOf(setup.folder) + setup.more).filterIndexed { i, it -> i == 0 || it.isNotBlank() }
                    .map { File(it.ifBlank { storage.absolutePath }) }.distinct()
                val folders = if (picked.size < 2) emptyMap() else ShareTree.named(picked.map { (if (it == storage) "Internal storage" else it.name) to it })
                var error: String? = setup.problem()
                if (error == null && wanted.isNotEmpty()) error = picked.firstOrNull { !it.isDirectory }?.let { "${it.path} isn't a folder" }
                val root = if (folders.isEmpty()) picked.first() else ShareTree.stage(File(app.filesDir, "share/several"), folders)

                for (kind in ShareKind.entries) {
                    if (kind !in wanted) {
                        servers.remove(kind)?.let { runCatching { it.close() } }
                    } else if (kind !in servers && error == null) {
                        try {
                            servers[kind] = start(app, kind, setup, root, folders)
                        } catch (e: Exception) {
                            error = explain(e, kind.label, kind.port(setup))
                        }
                    }
                }
                if (servers.isEmpty()) {
                    watching?.cancel()
                    watching = null
                    gate = null
                }
                val dir = File(app.filesDir, "share")
                val next = ShareState(
                    on = servers.keys.toSet(),
                    error = error,
                    addresses = LocalAddresses.find(),
                    ports = ShareKind.entries.associateWith { it.port(setup) },
                    sshPrint = if (ShareKind.SFTP in servers) runCatching { ShareKeys.sshPrint(ShareKeys.sshKey(File(dir, SSH_KEY))) }.getOrNull() else null,
                    tlsPrint = if (ShareKind.FTPS in servers || ShareKind.FTP in servers || (setup.webSecure && ShareKind.WEB in servers)) ShareKeys.tlsPrint(File(dir, TLS_STORE)) else null,
                    waiting = gate?.waiting?.value.orEmpty(),
                    webSecure = setup.webSecure,
                    smbUsual = usual,
                )
                _state.value = next
                if (next.any) {
                    remember(app, next.on)
                    try {
                        ContextCompat.startForegroundService(app, Intent(app, ShareService::class.java))
                    } catch (_: Exception) {
                        // Not allowed from the background; the servers run while the app is open.
                    }
                } else {
                    ShareService.clearAsks(app, emptyList())
                    app.stopService(Intent(app, ShareService::class.java))
                }
                ShareWidget.refresh(app)
            }
        }
    }

    private fun start(app: Context, kind: ShareKind, setup: ShareSetup, root: File, folders: Map<String, File>): Closeable {
        val door = gate ?: ShareGate(setup.askFirst).also {
            gate = it
            watch(app, it, setup.autoOff)
        }
        val dir = File(app.filesDir, "share")
        val settings = ShareSettings(root, kind.port(setup), setup.user, setup.password, setup.readOnly, door, folders)
        return when (kind) {
            ShareKind.DLNA -> {
                val id = prefs(app).getString("dlna", null) ?: java.util.UUID.randomUUID().toString().also { prefs(app).edit().putString("dlna", it).apply() }
                // Phones throw away questions sent to everyone on the Wi-Fi unless an app asks to hear them.
                val ears = app.getSystemService(WifiManager::class.java).createMulticastLock("strata:dlna").apply { setReferenceCounted(false) }
                val server = DlnaShare(settings, mediaName(app), id)
                server.start()
                runCatching { ears.acquire() }
                Closeable { runCatching { ears.release() }; server.close() }
            }
            ShareKind.WEB -> HttpShare(settings, tls = if (setup.webSecure) ShareKeys.tlsStore(File(dir, TLS_STORE)) else null, onText = { words -> takeText(app, words) }).also { it.start() }
            // The ordinary FTP port also encrypts for programs that ask ("explicit" FTPS).
            ShareKind.FTP -> FtpShare(settings, tls = ShareKeys.tlsStore(File(dir, TLS_STORE))).also { it.start() }
            ShareKind.FTPS -> FtpShare(settings, tls = ShareKeys.tlsStore(File(dir, TLS_STORE)), secureOnly = true).also { it.start() }
            ShareKind.SMB -> {
                if (setup.user.isEmpty() || setup.password.isEmpty()) throw NeedsLogin()
                val server = SmbShare(settings).also { it.start() }
                usual = setup.smbUsual && usualPort(setup.smbPort, true)
                Closeable {
                    if (usual) usualPort(setup.smbPort, false)
                    usual = false
                    server.close()
                }
            }
            ShareKind.SFTP -> {
                if (setup.user.isEmpty() || setup.password.isEmpty()) throw NeedsLogin()
                SftpShare(settings, ShareKeys.sshKey(File(dir, SSH_KEY))).also { it.start() }
            }
        }
    }

    /** Whether Windows' own port leads to the server now. */
    @Volatile private var usual = false

    /** Leads port 445, which only root may open, to [port], or stops doing so. The rule is gone after a restart in any case. */
    private fun usualPort(port: Int, on: Boolean): Boolean = runCatching {
        if (!com.topjohnwu.superuser.Shell.getShell().isRoot) return false
        val rule = "PREROUTING -p tcp --dport 445 -j REDIRECT --to-ports $port"
        // First out, so it is never there twice.
        com.topjohnwu.superuser.Shell.cmd("iptables -t nat -D $rule 2>/dev/null").exec()
        !on || com.topjohnwu.superuser.Shell.cmd("iptables -t nat -A $rule").exec().isSuccess
    }.getOrDefault(false)

    /** What televisions show this phone as. */
    /** Text typed on the web page goes to the phone's clipboard, and says so. */
    private fun takeText(app: Context, words: String) {
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            runCatching {
                app.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("From the web page", words))
                android.widget.Toast.makeText(app, "Text from the web page copied", android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    fun mediaName(context: Context): String =
        "Strata on " + (runCatching { android.provider.Settings.Global.getString(context.contentResolver, "device_name") }.getOrNull()?.takeIf { it.isNotBlank() } ?: Build.MODEL)

    private class NeedsLogin : Exception()

    /** Follows the gate: shows who is waiting, and turns sharing off when it has sat unused. */
    private fun watch(app: Context, door: ShareGate, autoOff: Boolean) {
        watching?.cancel()
        watching = scope.launch {
            launch {
                door.waiting.collect { waiting ->
                    _state.value = _state.value.copy(waiting = waiting)
                    ShareService.showAsks(app, waiting)
                }
            }
            if (autoOff) {
                while (true) {
                    delay(60_000)
                    if (door.idleFor(IDLE_OFF_MS)) {
                        stopAll(app)
                        break
                    }
                }
            }
        }
    }

    /** The owner's answer about a waiting device. */
    fun answer(address: String, allow: Boolean) {
        gate?.answer(address, allow)
    }

    fun stopAll(context: Context) = want(context, emptySet())

    /** Starts what was running last time, for the widget's switch. */
    fun startLast(context: Context) = want(context, last(context).ifEmpty { setOf(ShareKind.WEB) })

    /** After the phone restarts: the servers ticked "Start when the phone starts". */
    fun startOnBoot(context: Context) {
        Net.init(context.applicationContext)
        val kinds = ShareKind.of(Net.store.data.value.share.onBoot)
        if (kinds.isNotEmpty()) want(context, kinds)
    }

    private fun prefs(context: Context) = context.getSharedPreferences("share", Context.MODE_PRIVATE)

    private fun remember(context: Context, on: Set<ShareKind>) {
        prefs(context).edit().putStringSet("last", on.map { it.key }.toSet()).apply()
    }

    fun last(context: Context): Set<ShareKind> = ShareKind.of(prefs(context).getStringSet("last", emptySet()).orEmpty())

    /** Looks up the phone's addresses again, for when Wi-Fi changed while a server runs. */
    fun refreshAddresses() {
        scope.launch { _state.value = _state.value.copy(addresses = LocalAddresses.find()) }
    }

    private fun explain(e: Exception, what: String, port: Int): String {
        if (e is NeedsLogin) return "$what needs a user name and password. Set them under Who may connect."
        var cause: Throwable? = e
        repeat(5) {
            if (cause is BindException) return "$what couldn't start: port $port is already in use. Pick another port."
            cause = cause?.cause
        }
        return "$what couldn't start: ${e.message ?: "unknown reason"}"
    }

    private const val SSH_KEY = "ssh_host_key"
    private const val TLS_STORE = "ftps.p12"
    private const val IDLE_OFF_MS = 30 * 60 * 1000L
}

/** Keeps the servers alive, and the phone reachable, while sharing is on. */
class ShareService : Service() {
    private var wake: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_ALLOW || intent?.action == ACTION_REFUSE) {
            intent.getStringExtra(EXTRA_ADDRESS)?.let { Shares.answer(it, allow = intent.action == ACTION_ALLOW) }
            // Nothing is being shared any more: this start was only the answer.
            if (!Shares.state.value.any) stopSelf()
            return START_NOT_STICKY
        }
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
            this, 0, Intent(this, StrataActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            this, 2, Intent(this, ShareService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val where = ShareKind.entries.mapNotNull { state.address(it) }.joinToString("  ·  ")
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_strata)
            .setContentTitle("Sharing this phone's files")
            .setContentText(where.ifEmpty { if (state.addresses.isEmpty()) "Connect to Wi-Fi to be reachable" else "TVs can find ${Shares.mediaName(this)}" })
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

    companion object {
        private const val CHANNEL = "sharing"
        private const val ASK_CHANNEL = "sharing_ask"
        private const val NOTIFICATION_ID = 3
        private const val ACTION_STOP = "app.strata.STOP_SHARING"
        private const val ACTION_ALLOW = "app.strata.SHARE_ALLOW"
        private const val ACTION_REFUSE = "app.strata.SHARE_REFUSE"
        private const val EXTRA_ADDRESS = "address"
        private const val ASK_TAG = "share-ask"
        private val asked = HashSet<String>()

        /** One notification per waiting device, with Allow and Refuse on it; gone once answered. */
        @Synchronized
        fun showAsks(context: Context, waiting: List<String>) {
            clearAsks(context, waiting)
            val manager = context.getSystemService(NotificationManager::class.java)
            if (manager.getNotificationChannel(ASK_CHANNEL) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(ASK_CHANNEL, "Devices asking to connect", NotificationManager.IMPORTANCE_HIGH).apply {
                        description = "Shown when a new device wants to reach this phone's files"
                    },
                )
            }
            for (address in waiting) {
                if (!asked.add(address)) continue
                fun action(what: String, code: Int) = PendingIntent.getService(
                    context, address.hashCode() * 2 + code,
                    Intent(context, ShareService::class.java).setAction(what).putExtra(EXTRA_ADDRESS, address),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                val open = PendingIntent.getActivity(
                    context, 0, Intent(context, StrataActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                val note = NotificationCompat.Builder(context, ASK_CHANNEL)
                    .setSmallIcon(R.drawable.ic_stat_strata)
                    .setContentTitle("Let $address reach this phone's files?")
                    .setContentText("A device on this Wi-Fi is trying to connect.")
                    .setContentIntent(open)
                    .setAutoCancel(false)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .addAction(0, "Allow", action(ACTION_ALLOW, 0))
                    .addAction(0, "Refuse", action(ACTION_REFUSE, 1))
                    .build()
                runCatching { manager.notify(ASK_TAG, address.hashCode(), note) }
            }
        }

        /** Takes down the questions for devices no longer in [stillWaiting]. */
        @Synchronized
        fun clearAsks(context: Context, stillWaiting: List<String>) {
            val manager = context.getSystemService(NotificationManager::class.java)
            val gone = asked.filter { it !in stillWaiting }
            for (address in gone) {
                manager.cancel(ASK_TAG, address.hashCode())
                asked -= address
            }
        }
    }
}

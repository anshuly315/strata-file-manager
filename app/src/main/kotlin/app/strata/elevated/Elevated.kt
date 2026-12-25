package app.strata.elevated

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Binder
import android.os.IBinder
import app.strata.adb.WirelessAdb
import com.topjohnwu.superuser.Shell
import com.topjohnwu.superuser.ipc.RootService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

enum class ElevatedMode { NONE, ROOT, SHIZUKU, ADB }

data class ElevatedState(
    /** The person's master switch. */
    val enabled: Boolean = false,
    /** How the helper is connected right now. */
    val mode: ElevatedMode = ElevatedMode.NONE,
    /** The uid the helper runs as: 0 root, 2000 shell, -1 unknown. */
    val helperUid: Int = -1,
    val connecting: Boolean = false,
    /** null until the first check. */
    val rootAvailable: Boolean? = null,
    val shizukuInstalled: Boolean = false,
    val shizukuRunning: Boolean = false,
    val shizukuGranted: Boolean = false,
    /** A short line about the last thing that went wrong, if any. */
    val note: String? = null,
) {
    val connected: Boolean get() = mode != ElevatedMode.NONE
}

/**
 * Starts and tracks the privileged helper. Root is tried first, then Shizuku, then the
 * helper Strata starts itself through the phone's own wireless debugging.
 * Everything else reaches the helper through [fileSystem].
 */
object Elevated {
    const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    private const val SHIZUKU_REQUEST = 4101
    private const val CONNECT_TIMEOUT_MS = 15_000L
    private const val ADB_TIMEOUT_MS = 30_000L
    /** How long a helper that is already running gets to announce itself after the app starts. */
    private const val ADB_GRACE_MS = 4_000L

    private lateinit var app: Context
    private var started = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var timeout: Job? = null

    private val _state = MutableStateFlow(ElevatedState())
    val state: StateFlow<ElevatedState> = _state.asStateFlow()

    /** The helper's file system while one is connected, else null. */
    @Volatile
    var fileSystem: ElevatedFileSystem? = null
        private set

    /** Proof to the helper that this app process is alive. */
    private val clientToken = Binder()

    /** The helper started through wireless debugging, once it has announced itself. */
    @Volatile
    private var adbHelper: IFileHelper? = null
    private var awaitingAdb = false

    /** The helper behind [fileSystem], to tell which one went away. */
    private var fileSystemHelper: IFileHelper? = null

    private var rootBound = false
    private var shizukuArgs: Shizuku.UserServiceArgs? = null

    private val rootConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) = attach(binder, ElevatedMode.ROOT)
        override fun onServiceDisconnected(name: ComponentName?) = dropped(ElevatedMode.ROOT)
    }

    private val shizukuConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) = attach(binder, ElevatedMode.SHIZUKU)
        override fun onServiceDisconnected(name: ComponentName?) = dropped(ElevatedMode.SHIZUKU)
    }

    /** Call early in the app's life. Later calls do nothing. */
    @Synchronized
    fun init(context: Context) {
        if (started) return
        started = true
        app = context.applicationContext
        WirelessAdb.init(app)
        // Root shells should see the same storage mounts as the rest of the system.
        runCatching { Shell.setDefaultBuilder(Shell.Builder.create().setFlags(Shell.FLAG_MOUNT_MASTER)) }
        _state.update { it.copy(enabled = prefs().getBoolean("enabled", false)) }

        Shizuku.addBinderReceivedListenerSticky {
            refreshShizuku()
            connect()
        }
        Shizuku.addBinderDeadListener {
            refreshShizuku()
            dropped(ElevatedMode.SHIZUKU)
        }
        Shizuku.addRequestPermissionResultListener { _, result ->
            refreshShizuku()
            if (result == PackageManager.PERMISSION_GRANTED) {
                connect()
            } else {
                _state.update { it.copy(note = "Shizuku didn't allow Strata. You can allow it inside the Shizuku app.") }
            }
        }
        refreshShizuku()
        connect()
    }

    fun setEnabled(value: Boolean) {
        prefs().edit().putBoolean("enabled", value).apply()
        _state.update { it.copy(enabled = value, note = null) }
        if (value) connect() else disconnect()
    }

    /** Looks again at what the phone offers, then connects if the switch is on. */
    fun recheck() {
        scope.launch {
            withContext(Dispatchers.IO) {
                // A shell opened before root was granted stays unprivileged, so drop it.
                runCatching { Shell.getCachedShell()?.takeIf { !it.isRoot }?.close() }
            }
            _state.update { it.copy(rootAvailable = null, note = null) }
            refreshShizuku()
            WirelessAdb.refresh()
            // While connected there is nothing to connect, but the page still wants to know about root.
            if (_state.value.enabled && !_state.value.connected) connect() else checkRoot()
        }
    }

    /**
     * For a Shizuku that was started while Strata was already on screen and so hasn't handed over
     * its connection: shows an invisible screen for an instant so Shizuku notices Strata again.
     * When the connection arrives, the listener set up in [init] connects by itself.
     */
    fun nudgeShizuku(context: Context) {
        if (!started) return
        refreshShizuku()
        val s = _state.value
        if (!s.shizukuInstalled || s.shizukuRunning) return
        runCatching {
            context.startActivity(
                Intent(context, ShizukuNudgeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION),
            )
        }
    }

    /** Asks Shizuku to show its "allow this app" prompt. */
    fun requestShizuku() {
        refreshShizuku()
        val s = _state.value
        when {
            !s.shizukuRunning -> _state.update { it.copy(note = "Shizuku isn't running. Start it in the Shizuku app first.") }
            s.shizukuGranted -> connect()
            else -> try {
                if (Shizuku.shouldShowRequestPermissionRationale()) {
                    _state.update { it.copy(note = "Strata was denied before. Allow it inside the Shizuku app.") }
                } else {
                    Shizuku.requestPermission(SHIZUKU_REQUEST)
                }
            } catch (e: Exception) {
                _state.update { it.copy(note = "Couldn't ask Shizuku: ${e.message}") }
            }
        }
    }

    /** Connects with the best method available. Does nothing if switched off or already connected. */
    fun connect() {
        val s = _state.value
        if (!started || !s.enabled || s.connected || s.connecting) return
        _state.update { it.copy(connecting = true, note = null) }
        scope.launch {
            val root = checkRoot()
            refreshShizuku()
            WirelessAdb.refresh()
            val shizukuReady = _state.value.let { it.shizukuRunning && it.shizukuGranted }
            if (!root && !shizukuReady && adbHelper == null && WirelessAdb.state.value.paired) {
                // A helper from before may still be running; it announces itself within a moment.
                delay(ADB_GRACE_MS)
            }
            val now = _state.value
            val running = adbHelper?.takeIf { it.asBinder().isBinderAlive }
            try {
                when {
                    !now.enabled || now.connected -> _state.update { it.copy(connecting = false) }
                    root -> {
                        rootBound = true
                        RootService.bind(Intent(app, RootHelperService::class.java), rootConnection)
                        armTimeout()
                    }
                    now.shizukuRunning && now.shizukuGranted -> {
                        val args = userServiceArgs()
                        shizukuArgs = args
                        Shizuku.bindUserService(args, shizukuConnection)
                        armTimeout()
                    }
                    running != null -> attach(running.asBinder(), ElevatedMode.ADB)
                    WirelessAdb.canStart() -> {
                        awaitingAdb = true
                        WirelessAdb.startHelper()
                        armTimeout(ADB_TIMEOUT_MS)
                    }
                    else -> _state.update { it.copy(connecting = false) }
                }
            } catch (e: Exception) {
                _state.update { it.copy(connecting = false, note = "Couldn't start the helper: ${e.message}") }
            }
        }
    }

    private suspend fun checkRoot(): Boolean {
        val root = withContext(Dispatchers.IO) { runCatching { Shell.getShell().isRoot }.getOrDefault(false) }
        _state.update { it.copy(rootAvailable = root) }
        return root
    }

    /** Called when the helper started through wireless debugging hands over its binder. Any thread. */
    fun attachFromAdb(binder: IBinder) {
        scope.launch {
            val helper = IFileHelper.Stub.asInterface(binder)
            adbHelper = helper
            runCatching {
                binder.linkToDeath({
                    scope.launch {
                        if (adbHelper === helper) adbHelper = null
                        if (fileSystemHelper === helper) dropped(ElevatedMode.ADB)
                    }
                }, 0)
            }
            // Tell the helper we have it even while switched off, so it stops announcing itself.
            withContext(Dispatchers.IO) { runCatching { helper.attachClient(clientToken) } }
            val s = _state.value
            if (s.enabled && !s.connected && (!s.connecting || awaitingAdb)) {
                awaitingAdb = false
                attach(binder, ElevatedMode.ADB)
            }
        }
    }

    /** True once a helper started through wireless debugging has handed over its binder. */
    fun hasAdbHelper(): Boolean = adbHelper != null

    /** Called when starting the helper through wireless debugging failed. Any thread. */
    fun adbStartFailed(message: String) {
        scope.launch {
            if (!awaitingAdb) return@launch
            awaitingAdb = false
            timeout?.cancel()
            _state.update { it.copy(connecting = false, note = message) }
        }
    }

    private fun armTimeout(millis: Long = CONNECT_TIMEOUT_MS) {
        timeout?.cancel()
        timeout = scope.launch {
            delay(millis)
            awaitingAdb = false
            if (_state.value.connecting) {
                _state.update { it.copy(connecting = false, note = "The helper didn't start. Try again.") }
            }
        }
    }

    private fun attach(binder: IBinder?, mode: ElevatedMode) {
        if (binder == null || !binder.pingBinder()) {
            _state.update { it.copy(connecting = false, note = "The helper didn't start. Try again.") }
            return
        }
        val helper = IFileHelper.Stub.asInterface(binder)
        scope.launch {
            val uid = withContext(Dispatchers.IO) {
                runCatching { helper.attachClient(clientToken) }
                runCatching { helper.uid() }.getOrDefault(-1)
            }
            timeout?.cancel()
            if (!_state.value.enabled) {
                disconnect()
                return@launch
            }
            fileSystemHelper = helper
            fileSystem = ElevatedFileSystem(helper)
            _state.update { it.copy(mode = mode, helperUid = uid, connecting = false, note = null) }
        }
    }

    private fun dropped(mode: ElevatedMode) {
        if (_state.value.mode != mode) return
        fileSystem = null
        fileSystemHelper = null
        _state.update {
            it.copy(
                mode = ElevatedMode.NONE,
                helperUid = -1,
                connecting = false,
                note = if (it.enabled) "Elevated access stopped." else null,
            )
        }
    }

    private fun disconnect() {
        timeout?.cancel()
        awaitingAdb = false
        fileSystem = null
        fileSystemHelper = null
        adbHelper?.let { helper ->
            // Off means off: the helper started through wireless debugging exits too.
            adbHelper = null
            scope.launch(Dispatchers.IO) { runCatching { helper.destroy() } }
        }
        if (rootBound) {
            rootBound = false
            runCatching { RootService.unbind(rootConnection) }
        }
        shizukuArgs?.let { args ->
            shizukuArgs = null
            runCatching { Shizuku.unbindUserService(args, shizukuConnection, true) }
        }
        _state.update { it.copy(mode = ElevatedMode.NONE, helperUid = -1, connecting = false) }
    }

    private fun refreshShizuku() {
        val running = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        val granted = running && runCatching {
            !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        val installed = running || runCatching { app.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0) }.isSuccess
        _state.update { it.copy(shizukuInstalled = installed, shizukuRunning = running, shizukuGranted = granted) }
    }

    private fun userServiceArgs(): Shizuku.UserServiceArgs {
        // A new number after every install, so an updated app never talks to an old helper.
        val version = runCatching {
            (app.packageManager.getPackageInfo(app.packageName, 0).lastUpdateTime / 1000).toInt()
        }.getOrDefault(1)
        return Shizuku.UserServiceArgs(ComponentName(app.packageName, FileHelperImpl::class.java.name))
            .daemon(false)
            .processNameSuffix("helper")
            .debuggable(false)
            .version(version)
    }

    private fun prefs() = app.getSharedPreferences("elevated", Context.MODE_PRIVATE)
}

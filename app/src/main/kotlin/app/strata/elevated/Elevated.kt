package app.strata.elevated

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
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

enum class ElevatedMode { NONE, ROOT, SHIZUKU }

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
 * Starts and tracks the privileged helper. Root is tried first, then Shizuku.
 * Everything else reaches the helper through [fileSystem].
 */
object Elevated {
    const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    private const val SHIZUKU_REQUEST = 4101
    private const val CONNECT_TIMEOUT_MS = 15_000L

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

    /** Call once from the main thread, early in the app's life. */
    fun init(context: Context) {
        if (started) return
        started = true
        app = context.applicationContext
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
            if (_state.value.enabled) connect() else checkRoot()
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
            val now = _state.value
            try {
                when {
                    !now.enabled -> _state.update { it.copy(connecting = false) }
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

    private fun armTimeout() {
        timeout?.cancel()
        timeout = scope.launch {
            delay(CONNECT_TIMEOUT_MS)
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
            val uid = withContext(Dispatchers.IO) { runCatching { helper.uid() }.getOrDefault(-1) }
            timeout?.cancel()
            if (!_state.value.enabled) {
                disconnect()
                return@launch
            }
            fileSystem = ElevatedFileSystem(helper)
            _state.update { it.copy(mode = mode, helperUid = uid, connecting = false, note = null) }
        }
    }

    private fun dropped(mode: ElevatedMode) {
        if (_state.value.mode != mode) return
        fileSystem = null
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
        fileSystem = null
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

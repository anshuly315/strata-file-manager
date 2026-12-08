package app.strata.adb

import android.content.Context
import android.os.Build
import android.os.Process
import android.provider.Settings
import app.strata.elevated.Elevated
import app.strata.elevated.HelperCommand
import io.github.muntashirakon.adb.AdbPairingRequiredException
import io.github.muntashirakon.adb.android.AdbMdns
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
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

enum class AdbStage {
    IDLE,
    /** Looking for the phone's "Pair device with pairing code" screen. */
    WAITING_FOR_CODE_SCREEN,
    /** The pairing screen is open; the six-digit code is needed. */
    CODE_NEEDED,
    PAIRING,
    /** Connecting to wireless debugging and starting the helper. */
    STARTING,
}

data class WirelessState(
    /** Wireless debugging exists from Android 11. */
    val supported: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R,
    /** True once this phone has accepted Strata's pairing. */
    val paired: Boolean = false,
    /** Whether Wireless debugging is switched on; null if that can't be read. */
    val debuggingOn: Boolean? = null,
    val stage: AdbStage = AdbStage.IDLE,
    val note: String? = null,
)

/**
 * Pairs Strata with this phone's own wireless debugging and uses it to start the helper,
 * so elevated access needs neither root, another app nor a computer.
 */
object WirelessAdb {
    private const val SEARCH_TIMEOUT_MS = 5 * 60_000L
    private const val DISCOVER_TIMEOUT_MS = 8_000L
    private const val HELPER_WAIT_MS = 12_000L

    private lateinit var app: Context
    private var started = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(WirelessState())
    val state: StateFlow<WirelessState> = _state.asStateFlow()

    private var pairingSearch: AdbMdns? = null
    private var searchTimeout: Job? = null

    @Volatile
    private var pairingTarget: Pair<String, Int>? = null

    @Synchronized
    fun init(context: Context) {
        if (started) return
        started = true
        app = context.applicationContext
        _state.update { it.copy(paired = prefs().getBoolean("paired", false), debuggingOn = readDebuggingOn()) }
    }

    fun refresh() {
        if (started) _state.update { it.copy(debuggingOn = readDebuggingOn()) }
    }

    /** True if the helper can be started now without asking the person for anything. */
    fun canStart(): Boolean {
        val s = _state.value
        return started && s.supported && s.paired && s.debuggingOn != false && s.stage == AdbStage.IDLE
    }

    /** Begins pairing: watches for the phone's pairing screen and asks for the code in a notification. */
    fun startPairing() {
        if (!started || !_state.value.supported) return
        stopSearch()
        _state.update { it.copy(stage = AdbStage.WAITING_FOR_CODE_SCREEN, note = null) }
        PairingNotifier.show(app, AdbStage.WAITING_FOR_CODE_SCREEN)
        val search = AdbMdns(app, AdbMdns.SERVICE_TYPE_TLS_PAIRING) { host, port ->
            scope.launch {
                val stage = _state.value.stage
                if (host != null && port > 0) {
                    pairingTarget = (host.hostAddress ?: "127.0.0.1") to port
                    if (stage == AdbStage.WAITING_FOR_CODE_SCREEN) {
                        _state.update { it.copy(stage = AdbStage.CODE_NEEDED) }
                        PairingNotifier.show(app, AdbStage.CODE_NEEDED)
                    }
                } else {
                    // The pairing screen was closed, so its code no longer works.
                    pairingTarget = null
                    if (stage == AdbStage.CODE_NEEDED) {
                        _state.update { it.copy(stage = AdbStage.WAITING_FOR_CODE_SCREEN) }
                        PairingNotifier.show(app, AdbStage.WAITING_FOR_CODE_SCREEN)
                    }
                }
            }
        }
        pairingSearch = search
        search.start()
        searchTimeout = scope.launch {
            delay(SEARCH_TIMEOUT_MS)
            if (_state.value.stage == AdbStage.WAITING_FOR_CODE_SCREEN || _state.value.stage == AdbStage.CODE_NEEDED) {
                cancelPairing("Pairing timed out. Start it again when you're ready.")
            }
        }
    }

    fun cancelPairing(note: String? = null) {
        if (!started) return
        stopSearch()
        _state.update { it.copy(stage = AdbStage.IDLE, note = note) }
        PairingNotifier.cancel(app)
    }

    /** Tries the six-digit code from the phone's pairing screen. */
    fun submitCode(code: String) {
        if (!started) return
        val target = pairingTarget
        val digits = code.filter { it.isDigit() }
        if (_state.value.stage == AdbStage.PAIRING) return
        if (target == null || _state.value.stage == AdbStage.IDLE) {
            _state.update { it.copy(note = "Open \"Pair device with pairing code\" in Wireless debugging first, then enter its code.") }
            if (_state.value.stage == AdbStage.IDLE) {
                PairingNotifier.finish(app, "Pairing was interrupted", "Open Strata and start pairing again.")
            }
            return
        }
        if (digits.length != 6) {
            _state.update { it.copy(note = "The pairing code has six digits.") }
            PairingNotifier.show(app, AdbStage.CODE_NEEDED, "The pairing code has six digits. Try again.")
            return
        }
        _state.update { it.copy(stage = AdbStage.PAIRING, note = null) }
        PairingNotifier.show(app, AdbStage.PAIRING)
        scope.launch {
            val error = withContext(Dispatchers.IO) {
                try {
                    AdbLink.get(app).pair(target.first, target.second, digits)
                    null
                } catch (e: Throwable) {
                    e.message ?: e.javaClass.simpleName
                }
            }
            if (error == null) {
                prefs().edit().putBoolean("paired", true).apply()
                stopSearch()
                _state.update { it.copy(paired = true, stage = AdbStage.IDLE, note = null, debuggingOn = readDebuggingOn()) }
                PairingNotifier.finish(app, "Paired", "Starting elevated access. You can go back to Strata.")
                // Pairing was asked for in order to use elevated access, so switch it on.
                Elevated.setEnabled(true)
            } else {
                val stillOpen = pairingTarget != null
                _state.update {
                    it.copy(
                        stage = if (stillOpen) AdbStage.CODE_NEEDED else AdbStage.WAITING_FOR_CODE_SCREEN,
                        note = "Pairing didn't work. Check the code on the pairing screen and try again.",
                    )
                }
                PairingNotifier.show(
                    app,
                    if (stillOpen) AdbStage.CODE_NEEDED else AdbStage.WAITING_FOR_CODE_SCREEN,
                    "That code didn't work. Try again.",
                )
            }
        }
    }

    /** Connects to wireless debugging and starts the helper. The helper then reports to [Elevated] by itself. */
    fun startHelper() {
        if (!started || _state.value.stage != AdbStage.IDLE) return
        _state.update { it.copy(stage = AdbStage.STARTING, note = null) }
        scope.launch {
            val error = withContext(Dispatchers.IO) {
                try {
                    startHelperBlocking()
                    null
                } catch (e: Throwable) {
                    e.message ?: e.javaClass.simpleName
                }
            }
            _state.update { it.copy(stage = AdbStage.IDLE, note = error, debuggingOn = readDebuggingOn()) }
            if (error != null) Elevated.adbStartFailed(error)
        }
    }

    private suspend fun startHelperBlocking() {
        val link = AdbLink.get(app)
        val target = discover(AdbMdns.SERVICE_TYPE_TLS_CONNECT, DISCOVER_TIMEOUT_MS)
            ?: throw IOException("Wireless debugging isn't reachable. Check that it is switched on and Wi-Fi is connected.")
        try {
            runCatching { link.disconnect() }
            val connected = try {
                link.connect(target.first, target.second)
            } catch (e: AdbPairingRequiredException) {
                prefs().edit().putBoolean("paired", false).apply()
                _state.update { it.copy(paired = false) }
                throw IOException("This phone no longer trusts Strata's pairing. Pair again.")
            }
            if (!connected) throw IOException("Wireless debugging refused the connection.")
            val command = HelperCommand.start(app.applicationInfo.sourceDir, app.packageName, Process.myUserHandle().hashCode())
            val stream = link.openStream("shell:$command")
            try {
                // The helper detaches from adb and announces itself to the app within a moment.
                val deadline = System.currentTimeMillis() + HELPER_WAIT_MS
                while (!Elevated.hasAdbHelper()) {
                    if (System.currentTimeMillis() > deadline) {
                        throw IOException("The helper didn't start. Its log is at ${HelperCommand.LOG_FILE}.")
                    }
                    delay(200)
                }
            } finally {
                runCatching { stream.close() }
            }
        } finally {
            runCatching { link.disconnect() }
        }
    }

    /** Finds this phone's own adb service of the given kind. Blocks for up to [timeoutMs]. */
    private fun discover(type: String, timeoutMs: Long): Pair<String, Int>? {
        val found = AtomicReference<Pair<String, Int>?>(null)
        val latch = CountDownLatch(1)
        val search = AdbMdns(app, type) { host, port ->
            if (host != null && port > 0) {
                found.set((host.hostAddress ?: "127.0.0.1") to port)
                latch.countDown()
            }
        }
        search.start()
        try {
            latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        } finally {
            runCatching { search.stop() }
        }
        return found.get()
    }

    private fun stopSearch() {
        searchTimeout?.cancel()
        searchTimeout = null
        pairingSearch?.let { search -> runCatching { search.stop() } }
        pairingSearch = null
        pairingTarget = null
    }

    private fun readDebuggingOn(): Boolean? = try {
        Settings.Global.getInt(app.contentResolver, "adb_wifi_enabled", 0) == 1
    } catch (_: Exception) {
        null
    }

    private fun prefs() = app.getSharedPreferences("wireless-adb", Context.MODE_PRIVATE)
}

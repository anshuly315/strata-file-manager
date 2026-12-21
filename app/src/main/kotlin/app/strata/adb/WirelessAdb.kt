package app.strata.adb

import android.content.Context
import android.os.Build
import android.util.Log
import android.os.Process
import android.provider.Settings
import app.strata.elevated.Elevated
import app.strata.elevated.HelperCommand
import io.github.muntashirakon.adb.AdbPairingRequiredException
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
import java.util.concurrent.atomic.AtomicInteger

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
    /** True after Strata couldn't find the Wireless debugging port by itself, so the person can type it. */
    val askPort: Boolean = false,
)

/**
 * Pairs Strata with this phone's own wireless debugging and uses it to start the helper,
 * so elevated access needs neither root, another app nor a computer.
 */
object WirelessAdb {
    private const val SEARCH_TIMEOUT_MS = 5 * 60_000L
    private const val DISCOVER_TIMEOUT_MS = 8_000L
    private const val HELPER_WAIT_MS = 12_000L
    private const val LOOPBACK = "127.0.0.1"
    private const val TAG = "StrataAdb"

    private lateinit var app: Context
    private var started = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(WirelessState())
    val state: StateFlow<WirelessState> = _state.asStateFlow()

    private var pairingSearch: AdbFinder? = null
    private var searchTimeout: Job? = null

    /** The port of the phone's open pairing screen, once Strata has spotted it. */
    @Volatile
    private var pairingPort: Int? = null

    /** A Wireless debugging port the person typed, tried first on the next start. */
    @Volatile
    private var typedPort: Int? = null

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
        // Stays awake while waiting, so a phone that freezes background apps still notices the pairing screen.
        PairingService.start(app)
        PairingNotifier.show(app, AdbStage.WAITING_FOR_CODE_SCREEN)
        val search = AdbFinder(app, AdbFinder.PAIRING) { port ->
            val stage = _state.value.stage
            Log.i(TAG, "pairing service port: $port")
            if (port > 0) {
                pairingPort = port
                if (stage == AdbStage.WAITING_FOR_CODE_SCREEN) {
                    _state.update { it.copy(stage = AdbStage.CODE_NEEDED) }
                    PairingNotifier.show(app, AdbStage.CODE_NEEDED)
                }
            } else {
                // The pairing screen was closed, so its code no longer works.
                pairingPort = null
                if (stage == AdbStage.CODE_NEEDED) {
                    _state.update { it.copy(stage = AdbStage.WAITING_FOR_CODE_SCREEN) }
                    PairingNotifier.show(app, AdbStage.WAITING_FOR_CODE_SCREEN)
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

    /** Shows the pairing notification again, for when it could not be posted the first time. */
    fun showNotification() {
        if (!started) return
        val stage = _state.value.stage
        if (stage == AdbStage.WAITING_FOR_CODE_SCREEN || stage == AdbStage.CODE_NEEDED) PairingNotifier.show(app, stage)
    }

    /**
     * Tries the six-digit code from the phone's pairing screen. [port] is the port that screen shows
     * next to the IP address, for when Strata hasn't spotted the screen by itself.
     */
    fun submitCode(code: String, port: Int? = null) {
        if (!started) return
        val stageNow = _state.value.stage
        if (stageNow == AdbStage.PAIRING) return
        if (stageNow != AdbStage.WAITING_FOR_CODE_SCREEN && stageNow != AdbStage.CODE_NEEDED) {
            _state.update { it.copy(note = "Start pairing first, then enter the code.") }
            PairingNotifier.finish(app, "Pairing was interrupted", "Open Strata and start pairing again.")
            return
        }
        val digits = code.filter { it.isDigit() }
        if (digits.length != 6) {
            _state.update { it.copy(note = "The pairing code has six digits.") }
            PairingNotifier.show(app, stageNow, "The pairing code has six digits. Try again.")
            return
        }
        val target = port?.takeIf { it in 1..65535 } ?: pairingPort
        if (target == null) {
            val text = "Strata hasn't spotted the pairing screen yet. Enter the port as well: " +
                "it is the number after the colon under \"IP address & Port\" on that screen."
            _state.update { it.copy(note = text) }
            PairingNotifier.show(app, stageNow, "Type the code, a space, then the port shown on the pairing screen.")
            return
        }
        _state.update { it.copy(stage = AdbStage.PAIRING, note = null) }
        PairingNotifier.show(app, AdbStage.PAIRING)
        scope.launch {
            val error = withContext(Dispatchers.IO) {
                try {
                    AdbLink.get(app).pair(LOOPBACK, target, digits)
                    null
                } catch (e: Throwable) {
                    Log.w(TAG, "pairing with $LOOPBACK:$target failed", e)
                    e.javaClass.simpleName + (e.message?.let { ": $it" } ?: "")
                }
            }
            Log.i(TAG, "pairing result: ${error ?: "paired"}")
            if (error == null) {
                prefs().edit().putBoolean("paired", true).apply()
                stopSearch()
                _state.update { it.copy(paired = true, stage = AdbStage.IDLE, note = null, debuggingOn = readDebuggingOn()) }
                PairingNotifier.finish(app, "Paired", "Starting elevated access. You can go back to Strata.")
                // Pairing was asked for in order to use elevated access, so switch it on.
                Elevated.setEnabled(true)
            } else {
                val stillOpen = pairingPort != null
                _state.update {
                    it.copy(
                        stage = if (stillOpen) AdbStage.CODE_NEEDED else AdbStage.WAITING_FOR_CODE_SCREEN,
                        note = "Pairing didn't work ($error). Check the code" + (if (port != null) " and the port" else "") +
                            " on the pairing screen and try again.",
                    )
                }
                PairingNotifier.show(
                    app,
                    if (stillOpen) AdbStage.CODE_NEEDED else AdbStage.WAITING_FOR_CODE_SCREEN,
                    "That didn't work ($error). Try again.",
                )
            }
        }
    }

    /** Keeps a Wireless debugging port the person typed, to be tried first on the next start. */
    fun rememberPort(port: Int) {
        typedPort = port.takeIf { it in 1..65535 }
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
        val target = connectPort()
        if (target == null) {
            _state.update { it.copy(askPort = true) }
            throw IOException(
                "Strata couldn't find Wireless debugging. Check that it is switched on and Wi-Fi is connected, " +
                    "or enter the port shown under \"IP address & Port\" on the Wireless debugging screen.",
            )
        }
        try {
            runCatching { link.disconnect() }
            val connected = try {
                link.connect(LOOPBACK, target)
            } catch (e: AdbPairingRequiredException) {
                prefs().edit().putBoolean("paired", false).apply()
                _state.update { it.copy(paired = false) }
                throw IOException("This phone no longer trusts Strata's pairing. Pair again.")
            }
            if (!connected) throw IOException("Wireless debugging refused the connection.")
            _state.update { it.copy(askPort = false) }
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

    /** The port Wireless debugging is listening on right now, or null. Blocks for a few seconds at most. */
    private fun connectPort(): Int? {
        typedPort?.let { typed ->
            if (AdbFinder.portBusy(typed)) return typed
            typedPort = null
        }
        systemPort()?.let { return it }
        return discover(AdbFinder.CONNECT, DISCOVER_TIMEOUT_MS)
    }

    /** The phone keeps the port in a system setting that some phones let apps read. */
    private fun systemPort(): Int? = runCatching {
        val value = Class.forName("android.os.SystemProperties")
            .getMethod("get", String::class.java)
            .invoke(null, "service.adb.tls.port") as? String
        value?.trim()?.toIntOrNull()?.takeIf { it in 1..65535 && AdbFinder.portBusy(it) }
    }.getOrNull()

    /** Finds this phone's own adb service of the given kind. Blocks for up to [timeoutMs]. */
    private fun discover(type: String, timeoutMs: Long): Int? {
        val found = AtomicInteger(-1)
        val latch = CountDownLatch(1)
        val search = AdbFinder(app, type) { port ->
            if (port > 0) {
                found.set(port)
                latch.countDown()
            }
        }
        search.start()
        try {
            latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        } finally {
            search.stop()
        }
        return found.get().takeIf { it > 0 }
    }

    private fun stopSearch() {
        PairingService.stop(app)
        searchTimeout?.cancel()
        searchTimeout = null
        pairingSearch?.stop()
        pairingSearch = null
        pairingPort = null
    }

    private fun readDebuggingOn(): Boolean? = try {
        Settings.Global.getInt(app.contentResolver, "adb_wifi_enabled", 0) == 1
    } catch (_: Exception) {
        null
    }

    private fun prefs() = app.getSharedPreferences("wireless-adb", Context.MODE_PRIVATE)
}

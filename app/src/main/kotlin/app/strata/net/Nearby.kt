package app.strata.net

import android.content.Context
import android.media.MediaScannerConnection
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Environment
import android.webkit.MimeTypeMap
import app.strata.ops.Operations
import app.strata.vfs.Paths
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/** Someone nearby wants to send files; the screen answers through [answer]. */
class NearbyAsk(val from: NearbyDevice, val files: List<LsFile>, internal val answer: CompletableDeferred<Set<String>?>) {
    val totalSize: Long get() = files.sumOf { it.size.coerceAtLeast(0) }
}

/** A transfer in either direction, as the screen shows it. */
data class NearbyTransfer(
    val sending: Boolean,
    val who: String,
    val files: Int,
    val total: Long,
    val done: Long = 0,
    val finished: Boolean = false,
    val problem: String? = null,
    /** Where received files went. */
    val folder: String? = null,
)

/**
 * Strata on the LocalSend network: visible to the LocalSend apps on nearby phones and computers while the
 * Nearby screen is open, sending them files and taking files from them after asking.
 */
object Nearby {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var node: LocalSendNode? = null
    private var lock: WifiManager.MulticastLock? = null
    private var users = 0
    private var sendJob: Job? = null
    @Volatile private var cancelSend = false

    private val _devices = MutableStateFlow<List<NearbyDevice>>(emptyList())
    val devices: StateFlow<List<NearbyDevice>> = _devices.asStateFlow()
    private val _ask = MutableStateFlow<NearbyAsk?>(null)
    val ask: StateFlow<NearbyAsk?> = _ask.asStateFlow()
    private val _transfer = MutableStateFlow<NearbyTransfer?>(null)
    val transfer: StateFlow<NearbyTransfer?> = _transfer.asStateFlow()
    private val _problem = MutableStateFlow<String?>(null)
    /** Why Strata can't be seen, e.g. another LocalSend app holds the port. */
    val problem: StateFlow<String?> = _problem.asStateFlow()

    /** The name others see. */
    val alias: String get() = "Strata · " + (Build.MODEL ?: "Android")

    /** Received files go to Download/Strata, like a browser's downloads. */
    val inboxFolder: File
        get() = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Strata")

    /** Called when the Nearby screen opens; the first caller brings Strata onto the network. */
    @Synchronized
    fun open(context: Context) {
        users++
        if (node != null) {
            refresh()
            return
        }
        val app = context.applicationContext
        scope.launch {
            try {
                val identity = LsIdentity.load(File(app.filesDir, "localsend.p12"))
                val wifi = app.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                lock = wifi?.createMulticastLock("strata-nearby")?.apply { setReferenceCounted(false); acquire() }
                val made = LocalSendNode(alias, Build.MODEL, identity, inbox(app), onDevices = { _devices.value = it })
                made.start()
                synchronized(this@Nearby) { node = made }
                _problem.value = null
                refresh()
            } catch (e: Exception) {
                _problem.value = if (e is java.net.BindException) {
                    "Another app (perhaps LocalSend itself) is using nearby sharing on this phone. Close it and come back here."
                } else {
                    "Nearby sharing couldn't start: ${e.message ?: e.javaClass.simpleName}"
                }
                lock?.release()
                lock = null
            }
        }
    }

    /** Called when the Nearby screen closes. Strata leaves the network once nothing is moving. */
    @Synchronized
    fun close() {
        users = (users - 1).coerceAtLeast(0)
        scope.launch {
            // A send keeps going after the screen closes; the network is left when it ends.
            sendJob?.join()
            delay(1500)
            synchronized(this@Nearby) {
                if (users > 0) return@launch
                node?.close()
                node = null
                runCatching { lock?.release() }
                lock = null
                _devices.value = emptyList()
            }
        }
    }

    /** Says hello again, and after a moment also knocks on each address for networks that block the shout. */
    fun refresh() {
        val n = node ?: return
        n.announce()
        scope.launch {
            delay(2500)
            if (_devices.value.isEmpty()) n.sweep(SmbFinder.neighbours(LocalAddresses.find()))
        }
    }

    fun answer(take: Boolean) {
        val pending = _ask.value ?: return
        _ask.value = null
        pending.answer.complete(if (take) pending.files.map { it.id }.toSet() else null)
    }

    fun dismissTransfer() {
        if (_transfer.value?.finished != false) _transfer.value = null
    }

    fun cancelSending() {
        cancelSend = true
    }

    /** Sends [paths] (files or whole folders, from anywhere Strata can read) to [to]. */
    fun send(to: NearbyDevice, paths: List<String>) {
        val me = node?.me ?: return
        if (sendJob?.isActive == true) return
        cancelSend = false
        sendJob = scope.launch {
            _transfer.value = NearbyTransfer(sending = true, who = to.name, files = 0, total = 0)
            try {
                val files = gather(paths)
                val total = files.sumOf { it.size }
                _transfer.value = NearbyTransfer(sending = true, who = to.name, files = files.size, total = total)
                val taken = LocalSend.send(me, to, files, cancelled = { cancelSend || !isActive }) { done ->
                    _transfer.update { it?.copy(done = done) }
                }
                _transfer.update {
                    it?.copy(done = total, finished = true, problem = if (taken < files.size) "${to.name} took $taken of ${files.size}" else null)
                }
            } catch (e: Exception) {
                _transfer.update { (it ?: NearbyTransfer(true, to.name, 0, 0)).copy(finished = true, problem = e.message ?: "The transfer broke off") }
            }
        }
    }

    /** Every file under [paths], named relative to the folder they were picked in, as LocalSend sends folders. */
    private suspend fun gather(paths: List<String>): List<Outgoing> {
        val out = mutableListOf<Outgoing>()
        suspend fun walk(path: String, name: String) {
            val entry = Operations.fs.stat(path) ?: return
            if (entry.isDirectory) {
                for (child in Operations.fs.list(path)) walk(child.path, "$name/${child.name}")
            } else {
                val ext = entry.name.substringAfterLast('.', "").lowercase()
                val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
                out += Outgoing(name, entry.size, type) { Operations.fs.openInput(entry.path) }
            }
        }
        for (p in paths) walk(p, Paths.name(p))
        return out
    }

    private fun inbox(context: Context) = object : LsInbox {
        private var saved = mutableListOf<String>()

        override fun decide(from: NearbyDevice, files: List<LsFile>): Set<String>? {
            val asking = NearbyAsk(from, files, CompletableDeferred())
            _ask.value = asking
            // Nobody answered in a minute: no.
            val chosen = runBlocking { withTimeoutOrNull(60_000) { asking.answer.await() } }
            if (_ask.value === asking) _ask.value = null
            if (chosen != null) {
                saved = mutableListOf()
                _transfer.value = NearbyTransfer(
                    sending = false, who = from.name, files = files.size, total = files.sumOf { it.size.coerceAtLeast(0) },
                    folder = inboxFolder.absolutePath,
                )
            }
            return chosen
        }

        override fun folder(): File = inboxFolder.apply { mkdirs() }

        private val doneBytes = HashMap<String, Long>()

        override fun progress(file: LsFile, bytes: Long) {
            synchronized(doneBytes) {
                doneBytes[file.id] = bytes
                val sum = doneBytes.values.sum()
                _transfer.update { it?.copy(done = sum) }
            }
        }

        override fun received(file: LsFile, saved: File) {
            this.saved += saved.absolutePath
            // So pictures and songs show up in other apps straight away.
            MediaScannerConnection.scanFile(context, arrayOf(saved.absolutePath), null, null)
        }

        override fun finished(ok: Boolean) {
            synchronized(doneBytes) { doneBytes.clear() }
            _transfer.update { it?.copy(finished = true, problem = if (ok) null else "The sender stopped the transfer") }
        }
    }
}

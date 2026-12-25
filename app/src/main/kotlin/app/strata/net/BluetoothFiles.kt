package app.strata.net

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import app.strata.vfs.FileEntry
import app.strata.vfs.FileSystemException
import app.strata.vfs.Paths
import java.io.File
import java.io.FileOutputStream
import java.io.FilterOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Devices paired with the phone, and whether Strata may talk to them. */
object BluetoothFiles {
    /** The file-transfer service a device must offer to be browsed. */
    val SERVICE: UUID = UUID.fromString("00001106-0000-1000-8000-00805F9B34FB")

    class Paired(val name: String, val address: String)

    /** The permission Android 12 and later ask for; none is needed before. */
    val permission: String? = if (Build.VERSION.SDK_INT >= 31) Manifest.permission.BLUETOOTH_CONNECT else null

    fun allowed(context: Context): Boolean =
        permission == null || ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private fun adapter(context: Context) = (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    fun isOn(context: Context): Boolean = runCatching { adapter(context)?.isEnabled == true }.getOrDefault(false)

    @SuppressLint("MissingPermission")
    fun paired(context: Context): List<Paired> {
        if (!allowed(context)) return emptyList()
        return runCatching { adapter(context)?.bondedDevices.orEmpty().map { Paired(it.name ?: it.address, it.address) } }.getOrDefault(emptyList()).sortedBy { it.name.lowercase() }
    }

    @SuppressLint("MissingPermission")
    internal fun connect(context: Context, config: NetConfig): BluetoothSocket {
        if (!allowed(context)) throw FileSystemException("Strata isn't allowed to use Bluetooth. Open Network, then Bluetooth, to allow it.")
        val adapter = adapter(context)?.takeIf { it.isEnabled } ?: throw FileSystemException("Bluetooth is off")
        val device = adapter.getRemoteDevice(config.host)
        runCatching { adapter.cancelDiscovery() }
        val socket = device.createRfcommSocketToServiceRecord(SERVICE)
        try {
            socket.connect()
        } catch (e: Exception) {
            runCatching { socket.close() }
            throw FileSystemException("${config.name} didn't answer. It must be near, switched on, and offer its files over Bluetooth, which few newer phones do.")
        }
        return socket
    }
}

/** A paired device's files over Bluetooth. Slow by nature; a file is fetched whole before it opens. Nothing can be renamed. */
class BluetoothFileSystem(private val context: Context, config: NetConfig) : RemoteFileSystem(config) {
    private val lock = Any()
    private var socket: BluetoothSocket? = null
    private var client: ObexClient? = null
    private val listed = ConcurrentHashMap<String, List<FileEntry>>()

    private fun <T> talk(block: (ObexClient) -> T): T = guarded {
        synchronized(lock) {
            fun open(): ObexClient {
                val s = BluetoothFiles.connect(context, config)
                socket = s
                return ObexClient(s.inputStream, s.outputStream).also { it.connect(); client = it }
            }
            try {
                block(client ?: open())
            } catch (e: FileSystemException) {
                throw e
            } catch (e: java.io.IOException) {
                // The link drops when the device sleeps: once more on a new one.
                drop()
                block(open())
            }
        }
    }

    private fun drop() { runCatching { socket?.close() }; socket = null; client = null }

    private fun load(c: ObexClient, path: String): List<FileEntry> {
        val p = Paths.normalize(path)
        return c.list(p).map { FileEntry(Paths.join(p, it.name), it.name, it.folder, if (it.folder) 0 else it.size, it.modified) }.also { listed[p] = it }
    }

    private fun shown(e: FileEntry): FileEntry = if (base == "/") e else e.copy(path = e.path.removePrefix(base).ifEmpty { "/" })

    override suspend fun list(path: String): List<FileEntry> = io { talk { c -> load(c, remote(path)).map(::shown) } }

    override suspend fun stat(path: String): FileEntry? = io {
        val p = remote(path)
        if (p == "/") return@io rootEntry()
        val parent = Paths.parent(p) ?: "/"
        (listed[parent] ?: runCatching { talk { c -> load(c, parent) } }.getOrNull())?.firstOrNull { it.path == p }?.let(::shown)
    }

    override fun openInput(path: String): InputStream {
        val p = remote(path)
        val temp = File.createTempFile("bt", null, context.cacheDir)
        try {
            FileOutputStream(temp).use { out -> talk { c -> c.get(Paths.parent(p) ?: "/", Paths.name(p), out) } }
        } catch (e: Exception) {
            temp.delete()
            throw e
        }
        return object : java.io.FileInputStream(temp) {
            override fun close() { super.close(); temp.delete() }
        }
    }

    /** What is written is gathered on the phone first, so the old file stays until the stream is closed. */
    override fun keepsOldUntilClosed(path: String): Boolean = true

    override fun openOutput(path: String): OutputStream {
        val p = remote(path)
        val temp = File.createTempFile("bt", null, context.cacheDir)
        return object : FilterOutputStream(FileOutputStream(temp)), app.strata.vfs.Abandonable {
            private var closed = false
            override fun abandon() {
                if (closed) return
                closed = true
                runCatching { out.close() }
                temp.delete()
            }
            override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)
            override fun close() {
                if (closed) return
                closed = true
                try {
                    out.close()
                    temp.inputStream().use { from -> talk { c -> c.put(Paths.parent(p) ?: "/", Paths.name(p), temp.length(), from) } }
                    listed.remove(Paths.parent(p) ?: "/")
                } finally {
                    temp.delete()
                }
            }
        }
    }

    override suspend fun createDirectory(parent: String, name: String): FileEntry = io {
        checkName(name)
        val p = remote(parent)
        talk { c -> c.makeFolder(p, name) }
        listed.remove(p)
        shown(FileEntry(Paths.join(p, name), name, true, 0, System.currentTimeMillis()))
    }

    override suspend fun createFile(parent: String, name: String): FileEntry = io {
        checkName(name)
        val p = remote(parent)
        talk { c -> c.put(p, name, 0, ByteArray(0).inputStream()) }
        listed.remove(p)
        shown(FileEntry(Paths.join(p, name), name, false, 0, System.currentTimeMillis()))
    }

    private fun remove(c: ObexClient, path: String, folder: Boolean) {
        // A folder is emptied first; devices refuse to delete one that still holds something.
        if (folder) for (child in load(c, path)) remove(c, child.path, child.isDirectory)
        c.delete(Paths.parent(path) ?: "/", Paths.name(path))
        listed.remove(Paths.parent(path) ?: "/")
    }

    override suspend fun delete(path: String) = io {
        val p = remote(path)
        if (p == "/") throw FileSystemException("The device itself can't be deleted")
        talk { c ->
            val folder = (listed[Paths.parent(p) ?: "/"] ?: load(c, Paths.parent(p) ?: "/")).firstOrNull { it.path == p }?.isDirectory == true
            remove(c, p, folder)
        }
    }

    override suspend fun rename(path: String, newName: String): FileEntry =
        throw FileSystemException("Files on ${config.name} can't be renamed over Bluetooth. Copy it under the new name, then delete the old one.")

    override suspend fun moveFast(source: String, targetPath: String): Boolean = false

    override fun close() { synchronized(lock) { runCatching { client?.disconnect() }; drop() } }
}

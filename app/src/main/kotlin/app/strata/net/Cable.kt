package app.strata.net

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.mtp.MtpConstants
import android.mtp.MtpDevice
import android.mtp.MtpObjectInfo
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.content.ContextCompat
import app.strata.vfs.FileEntry
import app.strata.vfs.FileSystemException
import app.strata.vfs.Paths
import app.strata.vfs.StorageSpace
import kotlinx.coroutines.suspendCancellableCoroutine
import me.jahnen.libaums.core.UsbMassStorageDevice
import me.jahnen.libaums.core.fs.UsbFile
import me.jahnen.libaums.core.fs.UsbFileInputStream
import me.jahnen.libaums.core.fs.UsbFileOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

/** Things plugged into the phone's USB socket that Strata talks to itself: cameras and phones (MTP), and drives. */
object Cable {
    private const val ASKED = "app.strata.USB_ALLOWED"

    class Plugged(val device: UsbDevice, val kind: NetKind) {
        val name: String get() = listOfNotNull(device.manufacturerName, device.productName).joinToString(" ").trim().ifEmpty { "USB device" }
        /** What a saved connection remembers the device by. */
        val key: String get() = "${device.vendorId}:${device.productId}"
    }

    private fun manager(context: Context) = context.getSystemService(Context.USB_SERVICE) as? UsbManager

    private fun kindOf(device: UsbDevice): NetKind? {
        for (i in 0 until device.interfaceCount) {
            val face = device.getInterface(i)
            // Cameras speak the picture protocol; phones the same thing under a maker's own class.
            if (face.interfaceClass == UsbConstants.USB_CLASS_STILL_IMAGE) return NetKind.MTP
            if (face.interfaceClass == UsbConstants.USB_CLASS_VENDOR_SPEC && face.interfaceSubclass == 0xFF && face.interfaceProtocol == 0 && face.endpointCount == 3) return NetKind.MTP
            if (face.interfaceClass == UsbConstants.USB_CLASS_MASS_STORAGE) return NetKind.USBDRIVE
        }
        return null
    }

    fun plugged(context: Context): List<Plugged> =
        manager(context)?.deviceList?.values.orEmpty().mapNotNull { d -> kindOf(d)?.let { Plugged(d, it) } }.sortedBy { it.name.lowercase() }

    fun find(context: Context, key: String): UsbDevice? =
        manager(context)?.deviceList?.values.orEmpty().firstOrNull { "${it.vendorId}:${it.productId}" == key }

    fun allowed(context: Context, device: UsbDevice): Boolean = manager(context)?.hasPermission(device) == true

    /** Shows Android's own question about letting Strata use [device] and waits for the answer. */
    suspend fun allow(context: Context, device: UsbDevice): Boolean {
        val usb = manager(context) ?: return false
        if (usb.hasPermission(device)) return true
        val app = context.applicationContext
        return suspendCancellableCoroutine { waiting ->
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(c: Context, intent: Intent) {
                    runCatching { app.unregisterReceiver(this) }
                    if (waiting.isActive) waiting.resume(usb.hasPermission(device))
                }
            }
            ContextCompat.registerReceiver(app, receiver, IntentFilter(ASKED), ContextCompat.RECEIVER_NOT_EXPORTED)
            waiting.invokeOnCancellation { runCatching { app.unregisterReceiver(receiver) } }
            val flags = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            usb.requestPermission(device, PendingIntent.getBroadcast(app, 0, Intent(ASKED).setPackage(app.packageName), flags))
        }
    }

    /** The plugged-in device a saved connection stands for, ready to use, or a plain reason why not. */
    internal fun ready(context: Context, config: NetConfig): UsbDevice {
        val device = find(context, config.host) ?: throw FileSystemException("${config.name} isn't plugged in")
        if (!allowed(context, device)) throw FileSystemException("Android hasn't let Strata use ${config.name} yet. Open Network, then \"On a cable\", and tap it.")
        return device
    }

    fun config(found: Plugged, taken: Set<String>): NetConfig {
        var name = found.name.replace('/', ' ')
        var n = 2
        while (name in taken) name = "${found.name.replace('/', ' ')} (${n++})"
        return NetConfig(
            id = java.util.UUID.randomUUID().toString(), name = name, kind = found.kind, host = found.key,
            label = if (found.kind == NetKind.MTP) "Camera or phone on a cable" else "USB drive, read by Strata",
        )
    }
}

/**
 * A camera's or another phone's storage over the cable (MTP). Each storage is a folder at the top.
 * Reading, copying to it, new folders and deleting work; MTP as Android offers it cannot rename.
 */
class MtpFileSystem(private val context: Context, config: NetConfig) : RemoteFileSystem(config) {
    private class Spot(val storage: Int, val handle: Int, val info: MtpObjectInfo? = null)

    private val lock = Any()
    private var device: MtpDevice? = null
    private val spots = ConcurrentHashMap<String, Spot>()

    private fun <T> onDevice(block: (MtpDevice) -> T): T = guarded {
        synchronized(lock) {
            val d = device ?: run {
                val usb = Cable.ready(context, config)
                val manager = context.getSystemService(Context.USB_SERVICE) as UsbManager
                val connection = manager.openDevice(usb) ?: throw FileSystemException("Android wouldn't open ${config.name}. Unplug it and plug it in again.")
                MtpDevice(usb).also {
                    if (!it.open(connection)) throw FileSystemException("${config.name} didn't answer. On a phone, choose \"File transfer\" in its USB notification; a camera may need its screen on.")
                    device = it
                    spots.clear()
                }
            }
            block(d)
        }
    }

    private fun gone(what: String): Nothing {
        synchronized(lock) { runCatching { device?.close() }; device = null }
        throw FileSystemException("${config.name} stopped answering while reading $what. Check the cable and that it is still unlocked.")
    }

    private fun entry(path: String, info: MtpObjectInfo) = FileEntry(
        path, Paths.name(path), isDirectory = info.format == MtpConstants.FORMAT_ASSOCIATION,
        size = if (info.format == MtpConstants.FORMAT_ASSOCIATION) 0 else info.compressedSizeLong, lastModified = info.dateModified,
    )

    private fun load(d: MtpDevice, path: String): List<FileEntry> {
        val p = Paths.normalize(path)
        if (p == "/") {
            val ids = d.storageIds ?: gone("its storage")
            val used = HashSet<String>()
            return ids.toList().mapNotNull { id ->
                val info = d.getStorageInfo(id) ?: return@mapNotNull null
                var name = (info.description ?: "").replace('/', ' ').trim().ifEmpty { "Storage" }
                var n = 2
                while (!used.add(name.lowercase())) name = "${name.substringBefore(" (")} (${n++})"
                spots["/$name"] = Spot(id, -1)
                FileEntry("/$name", name, isDirectory = true, size = 0, lastModified = 0)
            }
        }
        val spot = spot(d, p)
        val handles = d.getObjectHandles(spot.storage, 0, spot.handle) ?: gone(Paths.name(p))
        val used = HashSet<String>()
        val out = ArrayList<FileEntry>(handles.size)
        for (h in handles) {
            val info = d.getObjectInfo(h) ?: continue
            val name = info.name?.replace('/', ' ')?.takeIf { it.isNotBlank() } ?: continue
            if (!used.add(name)) continue
            val child = Paths.join(p, name)
            spots[child] = Spot(spot.storage, h, info)
            out += entry(child, info)
        }
        return out
    }

    /** Where a path is on the device; paths not seen yet are found by listing down from the top. */
    private fun spot(d: MtpDevice, path: String): Spot {
        val p = Paths.normalize(path)
        spots[p]?.let { return it }
        if (p == "/") throw FileSystemException("Pick one of ${config.name}'s storages first")
        load(d, Paths.parent(p) ?: "/")
        return spots[p] ?: throw FileSystemException("${Paths.name(p)} is no longer on ${config.name}")
    }

    override suspend fun list(path: String): List<FileEntry> = io { onDevice { d -> load(d, remote(path)) } }

    override suspend fun stat(path: String): FileEntry? = io {
        val p = remote(path)
        if (p == "/") return@io rootEntry()
        onDevice { d ->
            val s = runCatching { spot(d, p) }.getOrNull() ?: return@onDevice null
            if (s.handle == -1) FileEntry(p, Paths.name(p), true, 0, 0) else d.getObjectInfo(s.handle)?.let { entry(p, it) }
        }
    }

    override fun openInput(path: String): InputStream {
        val p = remote(path)
        val name = Paths.name(p)
        val (handle, size) = onDevice { d -> spot(d, p).let { it.handle to (d.getObjectInfo(it.handle)?.compressedSizeLong ?: 0L) } }
        if (handle == -1) throw FileSystemException("$name is a storage, not a file")
        return object : InputStream() {
            private var offset = 0L
            private val buffer = ByteArray(512 * 1024)
            private var have = 0
            private var at = 0
            // Cameras that can't hand over a part of a file give the whole of it to a temporary copy instead.
            private var whole: InputStream? = null
            private var copy: File? = null

            private fun fill(): Boolean {
                if (at < have) return true
                if (offset >= size) return false
                val want = minOf(buffer.size.toLong(), size - offset)
                val got = onDevice { d ->
                    runCatching { if (offset + want > 0xFFFFFFFFL) d.getPartialObject64(handle, offset, want, buffer) else d.getPartialObject(handle, offset, want, buffer) }.getOrDefault(-1L)
                }
                if (got <= 0) {
                    if (offset > 0) gone(name)
                    val file = File.createTempFile("mtp", null, context.cacheDir)
                    copy = file
                    if (!onDevice { d -> d.importFile(handle, file.path) }) { file.delete(); gone(name) }
                    whole = file.inputStream()
                    return false
                }
                have = got.toInt(); at = 0; offset += got
                return true
            }

            override fun read(): Int {
                whole?.let { return it.read() }
                if (fill()) return buffer[at++].toInt() and 255
                return whole?.read() ?: -1
            }

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                whole?.let { return it.read(b, off, len) }
                if (len == 0) return 0
                if (!fill()) return whole?.read(b, off, len) ?: -1
                val n = minOf(len, have - at)
                System.arraycopy(buffer, at, b, off, n)
                at += n
                return n
            }

            override fun close() { runCatching { whole?.close() }; copy?.delete() }
        }
    }

    private fun send(d: MtpDevice, parent: String, name: String, folder: Boolean, from: File?): FileEntry {
        val where = spot(d, parent)
        val size = from?.length() ?: 0L
        val wanted = MtpObjectInfo.Builder()
            .setStorageId(where.storage).setParent(where.handle).setName(name)
            .setFormat(if (folder) MtpConstants.FORMAT_ASSOCIATION else MtpConstants.FORMAT_UNDEFINED)
            .setAssociationType(if (folder) MtpConstants.ASSOCIATION_TYPE_GENERIC_FOLDER else 0)
            .setCompressedSize(size).setDateModified(System.currentTimeMillis()).build()
        val made = d.sendObjectInfo(wanted) ?: throw FileSystemException("${config.name} wouldn't take $name. It may be full, read only, or not allow this kind of file.")
        if (!folder) {
            val source = from ?: File.createTempFile("mtp", null, context.cacheDir)
            try {
                ParcelFileDescriptor.open(source, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    if (!d.sendObject(made.objectHandle, size, pfd)) throw FileSystemException("${config.name} stopped taking $name part-way")
                }
            } finally {
                if (from == null) source.delete()
            }
        }
        val child = Paths.join(Paths.normalize(parent), name)
        val info = d.getObjectInfo(made.objectHandle) ?: made
        spots[child] = Spot(where.storage, made.objectHandle, info)
        return FileEntry(child, name, folder, if (folder) 0 else size, System.currentTimeMillis())
    }

    private fun exists(d: MtpDevice, path: String): Boolean = runCatching { spot(d, path) }.isSuccess

    override suspend fun createDirectory(parent: String, name: String): FileEntry = io {
        checkName(name)
        onDevice { d ->
            if (exists(d, Paths.join(remote(parent), name))) throw FileSystemException("$name already exists")
            send(d, remote(parent), name, folder = true, from = null)
        }
    }

    override suspend fun createFile(parent: String, name: String): FileEntry = io {
        checkName(name)
        onDevice { d ->
            if (exists(d, Paths.join(remote(parent), name))) throw FileSystemException("$name already exists")
            send(d, remote(parent), name, folder = false, from = null)
        }
    }

    /** What is written is gathered on the phone first, so the old file stays until the stream is closed. */
    override fun keepsOldUntilClosed(path: String): Boolean = true

    override fun openOutput(path: String): OutputStream {
        // The device must be told the size first, so the file is gathered on the phone and sent when closed.
        val p = remote(path)
        val temp = File.createTempFile("mtp", null, context.cacheDir)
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
                    onDevice { d ->
                        val old = runCatching { spot(d, p) }.getOrNull()?.takeIf { it.handle != -1 }
                        // Two files can't share a name here and nothing can be renamed over a cable, so the old one goes first.
                        if (old != null) { d.deleteObject(old.handle); spots.remove(p) }
                        try {
                            send(d, Paths.parent(p) ?: "/", Paths.name(p), folder = false, from = temp)
                        } catch (e: Exception) {
                            if (old == null) throw e
                            throw FileSystemException("${e.message ?: "It could not be sent"}. The old ${Paths.name(p)} on ${config.name} had already been removed", e)
                        }
                    }
                } finally {
                    temp.delete()
                }
            }
        }
    }

    override suspend fun rename(path: String, newName: String): FileEntry =
        throw FileSystemException("Files on ${config.name} can't be renamed over the cable. Copy it under the new name, then delete the old one.")

    override suspend fun moveFast(source: String, targetPath: String): Boolean = false

    private fun remove(d: MtpDevice, path: String) {
        val s = spot(d, path)
        if (s.handle == -1) throw FileSystemException("A whole storage can't be deleted")
        if (d.getObjectInfo(s.handle)?.format == MtpConstants.FORMAT_ASSOCIATION) for (child in load(d, path)) remove(d, child.path)
        if (!d.deleteObject(s.handle)) throw FileSystemException("${config.name} wouldn't delete ${Paths.name(path)}. It may be protected or read only.")
        spots.remove(Paths.normalize(path))
    }

    override suspend fun delete(path: String) = io { onDevice { d -> remove(d, remote(path)) } }

    override suspend fun thumbnail(path: String, px: Int): ByteArray? = io {
        runCatching {
            onDevice { d ->
                val s = spots[remote(path)] ?: return@onDevice null
                if ((s.info?.thumbCompressedSize ?: 0) <= 0) null else d.getThumbnail(s.handle)
            }
        }.getOrNull()
    }

    override suspend fun space(path: String): StorageSpace? = io {
        runCatching {
            onDevice { d ->
                val p = remote(path)
                val id = if (p == "/") d.storageIds?.firstOrNull() else spot(d, "/" + p.trim('/').substringBefore('/')).storage
                d.getStorageInfo(id ?: return@onDevice null)?.let { StorageSpace(used = it.maxCapacity - it.freeSpace, total = it.maxCapacity) }
            }
        }.getOrNull()
    }

    override fun close() { synchronized(lock) { runCatching { device?.close() }; device = null } }
}

/**
 * A USB drive read by Strata's own driver (the libaums library) instead of Android's, for drives the phone
 * doesn't show. FAT32 only. Taking the drive over hides it from Android until it is plugged in again.
 */
class UsbDriveFileSystem(private val context: Context, config: NetConfig) : RemoteFileSystem(config) {
    private val lock = Any()
    private var drive: UsbMassStorageDevice? = null
    private var volume: me.jahnen.libaums.core.fs.FileSystem? = null

    private fun <T> use(block: (me.jahnen.libaums.core.fs.FileSystem) -> T): T = guarded {
        synchronized(lock) {
            val fs = volume ?: run {
                val usb = Cable.ready(context, config)
                val found = UsbMassStorageDevice.getMassStorageDevices(context).firstOrNull { it.usbDevice.deviceName == usb.deviceName }
                    ?: throw FileSystemException("${config.name} isn't a drive Strata can read")
                try {
                    found.init()
                } catch (e: Exception) {
                    throw FileSystemException("Strata couldn't start ${config.name}: ${e.message ?: "the drive didn't answer"}")
                }
                val opened = found.partitions.firstOrNull()?.fileSystem
                if (opened == null) {
                    runCatching { found.close() }
                    throw FileSystemException("${config.name} isn't formatted as FAT32, the only kind Strata's own driver reads. NTFS and exFAT drives need Android's support or a computer.")
                }
                drive = found
                opened.also { volume = it }
            }
            try {
                block(fs)
            } catch (e: IOException) {
                runCatching { drive?.close() }
                drive = null; volume = null
                throw FileSystemException("${config.name} stopped answering. Check that it is still plugged in.", e)
            }
        }
    }

    private fun file(fs: me.jahnen.libaums.core.fs.FileSystem, path: String): UsbFile {
        val p = remote(path)
        return if (p == "/") fs.rootDirectory else fs.rootDirectory.search(p.trimStart('/')) ?: throw FileSystemException("${Paths.name(p)} is no longer on ${config.name}")
    }

    private fun entry(shown: String, f: UsbFile) = FileEntry(shown, f.name, f.isDirectory, if (f.isDirectory) 0 else f.length, runCatching { f.lastModified() }.getOrDefault(0))

    override suspend fun list(path: String): List<FileEntry> = io {
        use { fs -> file(fs, path).listFiles().map { entry(Paths.join(Paths.normalize(path), it.name), it) } }
    }

    override suspend fun stat(path: String): FileEntry? = io {
        val p = Paths.normalize(path)
        if (p == "/") rootEntry() else use { fs -> runCatching { file(fs, p) }.getOrNull()?.let { entry(p, it) } }
    }

    override suspend fun createDirectory(parent: String, name: String): FileEntry = io {
        checkName(name)
        use { fs -> entry(Paths.join(Paths.normalize(parent), name), file(fs, parent).createDirectory(name)) }
    }

    override suspend fun createFile(parent: String, name: String): FileEntry = io {
        checkName(name)
        use { fs -> entry(Paths.join(Paths.normalize(parent), name), file(fs, parent).createFile(name).also { it.close() }) }
    }

    override suspend fun rename(path: String, newName: String): FileEntry = io {
        checkName(newName)
        use { fs ->
            val f = file(fs, path)
            f.name = newName
            entry(Paths.join(Paths.parent(Paths.normalize(path)) ?: "/", newName), f)
        }
    }

    override suspend fun moveFast(source: String, targetPath: String): Boolean = io {
        use { fs ->
            val f = file(fs, source)
            val target = Paths.normalize(targetPath)
            f.moveTo(file(fs, Paths.parent(target) ?: "/"))
            if (f.name != Paths.name(target)) f.name = Paths.name(target)
            true
        }
    }

    override suspend fun delete(path: String) = io {
        if (Paths.normalize(path) == "/") throw FileSystemException("The drive itself can't be deleted")
        use { fs -> file(fs, path).delete() }
    }

    /** The drive is used by one reader or writer at a time, so each stream's steps take the lock in turn. */
    override fun openInput(path: String): InputStream {
        val inner = use { fs -> UsbFileInputStream(file(fs, path)) }
        return object : InputStream() {
            override fun read(): Int = synchronized(lock) { inner.read() }
            override fun read(b: ByteArray, off: Int, len: Int): Int = synchronized(lock) { inner.read(b, off, len) }
            override fun skip(n: Long): Long = synchronized(lock) { inner.skip(n) }
            override fun close() = synchronized(lock) { inner.close() }
        }
    }

    override fun openOutput(path: String): OutputStream {
        val p = Paths.normalize(path)
        val inner = use { fs ->
            val existing = runCatching { file(fs, p) }.getOrNull()
            val target = existing?.also { it.length = 0 } ?: file(fs, Paths.parent(p) ?: "/").createFile(Paths.name(p))
            UsbFileOutputStream(target)
        }
        return object : OutputStream() {
            override fun write(b: Int) = synchronized(lock) { inner.write(b) }
            override fun write(b: ByteArray, off: Int, len: Int) = synchronized(lock) { inner.write(b, off, len) }
            override fun flush() = synchronized(lock) { inner.flush() }
            override fun close() = synchronized(lock) { inner.close() }
        }
    }

    override suspend fun space(path: String): StorageSpace? = io {
        runCatching { use { fs -> StorageSpace(used = fs.occupiedSpace, total = fs.capacity) } }.getOrNull()
    }

    override fun close() { synchronized(lock) { runCatching { drive?.close() }; drive = null; volume = null } }
}


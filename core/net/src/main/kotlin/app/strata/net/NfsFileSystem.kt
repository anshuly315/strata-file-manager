package app.strata.net

import app.strata.vfs.FileEntry
import app.strata.vfs.FileSystemException
import app.strata.vfs.Paths
import app.strata.vfs.StorageSpace
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap

/** Numbers and text packed the way NFS sends them: everything in 4-byte steps, big end first. */
internal class XdrOut {
    private val bytes = ByteArrayOutputStream()
    private val out = DataOutputStream(bytes)
    fun int(v: Int) = apply { out.writeInt(v) }
    fun long(v: Long) = apply { out.writeLong(v) }
    fun bool(v: Boolean) = int(if (v) 1 else 0)
    fun opaque(b: ByteArray, off: Int = 0, len: Int = b.size) = apply {
        out.writeInt(len)
        out.write(b, off, len)
        repeat((4 - len % 4) % 4) { out.write(0) }
    }
    fun string(s: String) = opaque(s.toByteArray(Charsets.UTF_8))
    fun toBytes(): ByteArray = bytes.toByteArray()
}

internal class XdrIn(private val data: ByteArray) {
    private var at = 0
    private fun need(n: Int) { if (n < 0 || at + n > data.size) throw IOException("The server's answer was cut short") }
    fun int(): Int { need(4); val v = ((data[at].toInt() and 255) shl 24) or ((data[at + 1].toInt() and 255) shl 16) or ((data[at + 2].toInt() and 255) shl 8) or (data[at + 3].toInt() and 255); at += 4; return v }
    fun long(): Long = (int().toLong() shl 32) or (int().toLong() and 0xFFFFFFFFL)
    fun bool(): Boolean = int() != 0
    fun opaque(): ByteArray { val n = int(); need(n); val b = data.copyOfRange(at, at + n); at += n + (4 - n % 4) % 4; return b }
    fun string(): String = String(opaque(), Charsets.UTF_8)
    fun skip(n: Int) { need(n); at += n }
}

/** One connection speaking Sun RPC over TCP to one program on a server. */
internal class RpcClient(host: String, port: Int, private val program: Int, private val version: Int, private val uid: Int, private val gid: Int, timeoutMs: Int) : AutoCloseable {
    private val socket: Socket
    private val input: DataInputStream
    private val output: OutputStream
    private var xid = (System.nanoTime() and 0x7FFFFFFF).toInt()

    init {
        // Servers set up the strict way only answer callers on a port below 1024; taken when the system allows it.
        var made: Socket? = null
        for (local in 1023 downTo 1016) {
            val s = Socket()
            try {
                s.reuseAddress = true
                s.bind(InetSocketAddress(local))
                s.connect(InetSocketAddress(host, port), timeoutMs)
                made = s
                break
            } catch (e: java.net.BindException) {
                // Not allowed (an ordinary app on Android) or taken: the next one, then any port.
                runCatching { s.close() }
            } catch (e: IOException) {
                runCatching { s.close() }
                if (e is java.net.SocketException && e.message.orEmpty().contains("ermission", ignoreCase = true)) break
                throw e
            }
        }
        socket = made ?: Socket().also { it.connect(InetSocketAddress(host, port), timeoutMs) }
        socket.soTimeout = timeoutMs
        socket.tcpNoDelay = true
        input = DataInputStream(socket.getInputStream().buffered(1 shl 16))
        output = socket.getOutputStream()
    }

    @Synchronized
    fun call(procedure: Int, args: XdrOut.() -> Unit = {}): XdrIn {
        val id = ++xid
        val body = XdrOut().apply {
            int(id); int(0); int(2); int(program); int(version); int(procedure)
            // Who is asking: a plain user and group number, as NFS has always done.
            val who = XdrOut().int(0).string("strata").int(uid).int(gid).int(0).toBytes()
            int(1); opaque(who)
            int(0); int(0)
            args()
        }.toBytes()
        val framed = ByteArray(body.size + 4)
        val mark = body.size or (1 shl 31)
        framed[0] = (mark ushr 24).toByte(); framed[1] = (mark ushr 16).toByte(); framed[2] = (mark ushr 8).toByte(); framed[3] = mark.toByte()
        System.arraycopy(body, 0, framed, 4, body.size)
        output.write(framed)
        output.flush()
        while (true) {
            // An answer may come in pieces; the top bit marks the last.
            val whole = ByteArrayOutputStream()
            while (true) {
                val head = input.readInt()
                val size = head and 0x7FFFFFFF
                if (size > 16 * 1024 * 1024) throw IOException("The server sent an answer too large to be real")
                val part = ByteArray(size)
                input.readFully(part)
                whole.write(part)
                if (head < 0) break
            }
            val x = XdrIn(whole.toByteArray())
            if (x.int() != id) continue // an answer to an earlier, given-up call
            if (x.int() != 1) throw IOException("The server answered with something that isn't a reply")
            if (x.int() != 0) throw FileSystemException("The server refused the sign-in. It may only allow certain addresses, or only callers on a low port (look for \"insecure\" or \"non-privileged ports\" in its NFS settings).")
            x.int(); x.opaque()
            when (val accepted = x.int()) {
                0 -> return x
                1, 2 -> throw FileSystemException("The server doesn't offer this kind of NFS (version 3 is needed)")
                else -> throw IOException("The server could not carry out the request (code $accepted)")
            }
        }
    }

    override fun close() { runCatching { socket.close() } }
}

/**
 * A folder shared over NFS version 3. [NetConfig.share] is the exported folder ("/volume1/files"), user an
 * optional "uid" or "uid:gid" to act as. There is no password: an NFS server decides by the caller's address.
 */
class NfsFileSystem(config: NetConfig) : RemoteFileSystem(config) {
    private val timeout = (config.timeoutSeconds.takeIf { it > 0 } ?: 15) * 1000
    private val uid: Int
    private val gid: Int
    private var nfs: RpcClient? = null
    private var rootHandle: ByteArray? = null
    private val handles = ConcurrentHashMap<String, ByteArray>()

    init {
        val parts = config.user.trim().split(':')
        uid = parts.getOrNull(0)?.toIntOrNull() ?: 1000
        gid = parts.getOrNull(1)?.toIntOrNull() ?: uid.let { if (parts.getOrNull(0)?.toIntOrNull() == null) 1000 else it }
    }

    private class Attr(val type: Int, val size: Long, val mtime: Long, val mode: Int)

    private fun attr(x: XdrIn): Attr {
        val type = x.int(); val mode = x.int()
        x.skip(12)
        val size = x.long()
        x.skip(8 + 8 + 8 + 8 + 8)
        val seconds = x.int().toLong() and 0xFFFFFFFFL
        x.skip(4 + 8)
        return Attr(type, size, seconds * 1000, mode)
    }

    private fun optAttr(x: XdrIn): Attr? = if (x.bool()) attr(x) else null
    private fun skipWcc(x: XdrIn) { if (x.bool()) x.skip(24); optAttr(x) }

    private fun say(status: Int, what: String): Nothing = throw FileSystemException(
        when (status) {
            1, 13 -> "The server doesn't allow that for $what. NFS decides by user number: try another one in the connection's settings."
            2 -> "$what is no longer there"
            17 -> "$what already exists"
            20 -> "$what isn't a folder"
            21 -> "$what is a folder"
            27 -> "$what is too large for the server"
            28 -> "The server is full"
            30 -> "The server shares this folder read only"
            63 -> "The name is too long for the server"
            66 -> "$what isn't empty"
            69 -> "The server's space allowance for this user is used up"
            70, 10001 -> "The server lost track of $what. Open the folder again."
            else -> "The server couldn't do that with $what (NFS error $status)"
        },
    )

    /** Asks the server where a program listens, then connects to it. */
    private fun connectTo(program: Int, version: Int, fixedPort: Int): RpcClient {
        val port = if (fixedPort > 0) fixedPort else RpcClient(config.host, 111, 100000, 2, uid, gid, timeout).use { map ->
            map.call(3) { int(program); int(version); int(6); int(0) }.int()
        }
        if (port == 0) throw FileSystemException("${config.host} doesn't offer NFS version 3")
        return RpcClient(config.host, port, program, version, uid, gid, timeout)
    }

    @Synchronized
    private fun client(): RpcClient {
        nfs?.let { return it }
        val export = "/" + config.share.trim().trim('/')
        // Ports typed after the address are for the file service; the mount service is asked for.
        val handle = connectTo(100005, 3, mountPort).use { mount ->
            val x = mount.call(1) { string(export) }
            when (val status = x.int()) {
                0 -> x.opaque()
                13 -> throw FileSystemException("${config.host} doesn't share $export with this phone. Add the phone's address to the folder's NFS permissions, and allow non-privileged (\"insecure\") ports there.")
                2 -> throw FileSystemException("${config.host} has no shared folder $export. Use the full path the server shows, such as /volume1/files.")
                else -> throw FileSystemException("${config.host} wouldn't open $export (mount error $status)")
            }
        }
        val c = connectTo(100003, 3, if (config.port > 0) config.port else if (mountPort > 0) 2049 else 0)
        rootHandle = handle
        handles.clear()
        askSizes(c, handle)
        nfs = c
        return c
    }

    override fun explain(e: Exception): String = explainNetwork(config.copy(port = if (config.port > 0) config.port else 111), e)

    /** Tests point this at a stand-in server; 0 asks the server's port mapper as usual. */
    internal var mountPort: Int = 0

    /** How much the server takes in one read and one write; sending more than it said can hang or crash it. */
    @Volatile private var readSize = SAFE_SIZE
    @Volatile private var writeSize = SAFE_SIZE

    private fun askSizes(c: RpcClient, root: ByteArray) {
        val x = c.call(19) { opaque(root) }
        val told = runCatching {
            if (x.int() != 0) return@runCatching null
            optAttr(x)
            val read = x.int(); x.skip(8)
            read to x.int()
        }.getOrNull()
        fun fit(n: Int?) = if (n == null || n <= 0) SAFE_SIZE else n.coerceIn(512, MAX_SIZE)
        readSize = fit(told?.first)
        writeSize = fit(told?.second)
    }

    /** Runs [block]; a dropped connection is opened again once. */
    private fun <T> run(block: (RpcClient) -> T): T = guarded {
        try {
            block(client())
        } catch (e: FileSystemException) {
            throw e
        } catch (e: IOException) {
            synchronized(this) { nfs?.close(); nfs = null }
            block(client())
        }
    }

    private fun handle(c: RpcClient, path: String): ByteArray = handleOnServer(c, remote(path))

    /** [p] is the path as the server knows it, counted from the shared folder, not from the start folder. */
    private fun handleOnServer(c: RpcClient, p: String): ByteArray {
        if (p == "/") return rootHandle!!
        handles[p]?.let { return it }
        val parent = handleOnServer(c, Paths.parent(p) ?: "/")
        val x = c.call(3) { opaque(parent); string(Paths.name(p)) }
        val status = x.int()
        if (status != 0) say(status, Paths.name(p))
        return x.opaque().also { handles[p] = it }
    }

    private fun entry(path: String, name: String, a: Attr) = FileEntry(
        path = path, name = name, isDirectory = a.type == 2, size = if (a.type == 2) 0 else a.size, lastModified = a.mtime,
        isSymlink = a.type == 5, permissions = permissions(a.mode),
    )

    private fun permissions(mode: Int): String = buildString {
        for (shift in intArrayOf(6, 3, 0)) {
            val bits = mode shr shift
            append(if (bits and 4 != 0) 'r' else '-'); append(if (bits and 2 != 0) 'w' else '-'); append(if (bits and 1 != 0) 'x' else '-')
        }
    }

    private fun getAttr(c: RpcClient, fh: ByteArray, what: String): Attr {
        val x = c.call(1) { opaque(fh) }
        val status = x.int()
        if (status != 0) say(status, what)
        return attr(x)
    }

    override suspend fun list(path: String): List<FileEntry> = io {
        run { c ->
            val dir = handle(c, path)
            val shown = Paths.normalize(path)
            val out = ArrayList<FileEntry>()
            var cookie = 0L
            var verifier = 0L
            while (true) {
                val x = c.call(17) { opaque(dir); long(cookie); long(verifier); int(8192); int(32768) }
                val status = x.int()
                optAttr(x)
                if (status != 0) say(status, Paths.name(shown).ifEmpty { config.name })
                verifier = x.long()
                var any = false
                while (x.bool()) {
                    any = true
                    x.long()
                    val name = x.string()
                    cookie = x.long()
                    var a = optAttr(x)
                    val fh = if (x.bool()) x.opaque() else null
                    if (name == "." || name == "..") continue
                    val child = Paths.join(shown, name)
                    if (fh != null) handles[remote(child)] = fh
                    // Some servers leave the details out of the list; they are asked for one by one then.
                    if (a == null) a = runCatching { getAttr(c, fh ?: handle(c, child), name) }.getOrNull() ?: continue
                    out += entry(child, name, a)
                }
                if (x.bool() || !any) break
            }
            out
        }
    }

    override suspend fun stat(path: String): FileEntry? = io {
        val p = Paths.normalize(path)
        if (p == "/") return@io run { rootEntry() }
        try {
            run { c -> entry(p, Paths.name(p), getAttr(c, handle(c, p), Paths.name(p))) }
        } catch (e: FileSystemException) {
            if (e.message.orEmpty().contains("no longer there") || e.message.orEmpty().contains("lost track")) null else throw e
        }
    }

    private fun make(procedure: Int, parent: String, name: String): FileEntry {
        checkName(name)
        return run { c ->
            val dir = handle(c, parent)
            val x = c.call(procedure) {
                opaque(dir); string(name)
                if (procedure == 8) int(1) // refuse to replace a file that is already there
                bool(true); int(if (procedure == 9) 0x1FD else 0x1B4) // rwxrwxr-x for folders, rw-rw-r-- for files
                bool(false); bool(false); bool(false); int(0); int(0)
            }
            val status = x.int()
            if (status != 0) say(status, name)
            val child = Paths.join(Paths.normalize(parent), name)
            if (x.bool()) handles[remote(child)] = x.opaque()
            val a = optAttr(x) ?: getAttr(c, handle(c, child), name)
            entry(child, name, a)
        }
    }

    override suspend fun createDirectory(parent: String, name: String): FileEntry = io { make(9, parent, name) }
    override suspend fun createFile(parent: String, name: String): FileEntry = io { make(8, parent, name) }

    private fun move(c: RpcClient, from: String, to: String) {
        val fromDir = handle(c, Paths.parent(from) ?: "/")
        val toDir = handle(c, Paths.parent(to) ?: "/")
        val x = c.call(14) { opaque(fromDir); string(Paths.name(from)); opaque(toDir); string(Paths.name(to)) }
        val status = x.int()
        if (status != 0) say(status, Paths.name(from))
        // Everything under the old name is found afresh, and so is a file that was replaced.
        val old = remote(from)
        val new = remote(to)
        handles.keys.removeAll { it == old || it == new || it.startsWith("$old/") || it.startsWith("$new/") }
    }

    override suspend fun rename(path: String, newName: String): FileEntry = io {
        checkName(newName)
        val p = Paths.normalize(path)
        val target = Paths.join(Paths.parent(p) ?: "/", newName)
        run { c ->
            if (runCatching { handle(c, target) }.isSuccess) say(17, newName)
            move(c, p, target)
            entry(target, newName, getAttr(c, handle(c, target), newName))
        }
    }

    override suspend fun moveFast(source: String, targetPath: String): Boolean = io {
        run { c -> move(c, Paths.normalize(source), Paths.normalize(targetPath)) }
        true
    }

    private fun remove(c: RpcClient, path: String) {
        val p = Paths.normalize(path)
        val fh = handle(c, p)
        val folder = getAttr(c, fh, Paths.name(p)).type == 2
        if (folder) {
            var cookie = 0L
            val names = ArrayList<String>()
            var verifier = 0L
            while (true) {
                val x = c.call(16) { opaque(fh); long(cookie); long(verifier); int(8192) }
                val status = x.int(); optAttr(x)
                if (status != 0) say(status, Paths.name(p))
                verifier = x.long()
                var any = false
                while (x.bool()) { any = true; x.long(); val n = x.string(); cookie = x.long(); if (n != "." && n != "..") names += n }
                if (x.bool() || !any) break
            }
            for (n in names) remove(c, Paths.join(p, n))
        }
        val dir = handle(c, Paths.parent(p) ?: "/")
        val x = c.call(if (folder) 13 else 12) { opaque(dir); string(Paths.name(p)) }
        val status = x.int()
        if (status != 0) say(status, Paths.name(p))
        val gone = remote(p)
        handles.keys.removeAll { it == gone || it.startsWith("$gone/") }
    }

    override suspend fun delete(path: String) = io {
        if (Paths.normalize(path) == "/") throw FileSystemException("The shared folder itself can't be deleted")
        run { c -> remove(c, path) }
    }

    override fun openInput(path: String): InputStream {
        val name = Paths.name(path)
        val fh = run { c -> handle(c, path) }
        return object : InputStream() {
            private var offset = 0L
            private var chunk = ByteArray(0)
            private var at = 0
            private var done = false

            private fun fill(): Boolean {
                if (at < chunk.size) return true
                if (done) return false
                run { c ->
                    val x = c.call(6) { opaque(fh); long(offset); int(readSize) }
                    val status = x.int(); optAttr(x)
                    if (status != 0) say(status, name)
                    val count = x.int()
                    done = x.bool()
                    // Some servers pad the last block to its full size; only the count says how much is the file's.
                    chunk = x.opaque().let { if (count in 0 until it.size) it.copyOf(count) else it }
                    at = 0
                    offset += chunk.size
                    if (chunk.isEmpty()) done = true
                }
                return at < chunk.size
            }

            override fun read(): Int = if (fill()) chunk[at++].toInt() and 255 else -1

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (len == 0) return 0
                if (!fill()) return -1
                val n = minOf(len, chunk.size - at)
                System.arraycopy(chunk, at, b, off, n)
                at += n
                return n
            }

            override fun skip(n: Long): Long {
                if (n <= 0) return 0
                val inChunk = minOf(n, (chunk.size - at).toLong())
                at += inChunk.toInt()
                offset += n - inChunk
                return n
            }
        }
    }

    private fun writer(path: String, append: Boolean): OutputStream {
        val p = Paths.normalize(path)
        val name = Paths.name(p)
        var offset = 0L
        val fh = run { c ->
            val existing = runCatching { handle(c, p) }.getOrNull()
            if (existing == null) {
                make(8, Paths.parent(p) ?: "/", name)
                handle(c, p)
            } else {
                if (append) {
                    offset = getAttr(c, existing, name).size
                } else {
                    // Cut the old contents off before writing the new.
                    val x = c.call(2) { opaque(existing); bool(false); bool(false); bool(false); bool(true); long(0); int(0); int(0); bool(false) }
                    val status = x.int()
                    if (status != 0) say(status, name)
                }
                existing
            }
        }
        return object : OutputStream() {
            private val buffer = ByteArray(writeSize)
            private var used = 0
            private var closed = false

            private fun send() {
                if (used == 0) return
                var sent = 0
                while (sent < used) {
                    val from = sent
                    sent += run { c ->
                        val x = c.call(7) { opaque(fh); long(offset + from); int(used - from); int(0); opaque(buffer, from, used - from) }
                        val status = x.int(); skipWcc(x)
                        if (status != 0) say(status, name)
                        x.int().also { if (it <= 0) throw IOException("The server took none of the data") }
                    }
                }
                offset += used
                used = 0
            }

            override fun write(b: Int) { if (used == buffer.size) send(); buffer[used++] = b.toByte() }

            override fun write(b: ByteArray, off: Int, len: Int) {
                var o = off; var left = len
                while (left > 0) {
                    if (used == buffer.size) send()
                    val n = minOf(left, buffer.size - used)
                    System.arraycopy(b, o, buffer, used, n)
                    used += n; o += n; left -= n
                }
            }

            override fun flush() = send()

            override fun close() {
                if (closed) return
                closed = true
                send()
                // Have the server put what it holds in memory onto its disk before calling the file written.
                run { c ->
                    val x = c.call(21) { opaque(fh); long(0); int(0) }
                    val status = x.int()
                    if (status != 0) say(status, name)
                }
            }
        }
    }

    override fun keepsPartFiles(path: String): Boolean = true
    override fun openOutput(path: String): OutputStream = writer(path, append = false)
    override fun openAppend(path: String): OutputStream? = writer(path, append = true)

    override suspend fun setLastModified(path: String, time: Long) = io {
        run { c ->
            val fh = handle(c, path)
            c.call(2) { opaque(fh); bool(false); bool(false); bool(false); bool(false); int(0); int(2); int((time / 1000).toInt()); int(0); bool(false) }
            Unit
        }
    }

    override suspend fun space(path: String): StorageSpace? = io {
        runCatching {
            run { c ->
                val x = c.call(18) { opaque(rootHandle ?: handle(c, "/")) }
                if (x.int() != 0) return@run null
                optAttr(x)
                val total = x.long(); x.long(); val free = x.long()
                StorageSpace(used = total - free, total = total)
            }
        }.getOrNull()
    }

    @Synchronized
    override fun close() { nfs?.close(); nfs = null }

    private companion object {
        const val SAFE_SIZE = 32 * 1024
        const val MAX_SIZE = 256 * 1024
    }
}

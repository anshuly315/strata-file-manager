package app.strata.net

import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * A Windows-style shared folder (SMB 2.1) over what the phone shares, so a computer can open the phone in its own
 * file manager. A user name and password are always needed, and every message after the sign-in carries a signature,
 * so nobody on the network can change what travels. It is not encrypted: others could read along.
 *
 * Kept simple on purpose: no caching promises (oplocks) are made, changes are not announced, and locks are always
 * granted.
 */
class SmbShare(private val settings: ShareSettings, private val computer: String = "STRATA") : Closeable {
    private val tree = settings.tree()
    private val id = ByteArray(16).also { SecureRandom().nextBytes(it) }
    private val started = System.currentTimeMillis()
    private val clients: MutableSet<Socket> = ConcurrentHashMap.newKeySet()
    private var socket: ServerSocket? = null

    /** Wrong passwords in a row from one address, to slow guessing down. */
    private val wrong = ConcurrentHashMap<String, AtomicInteger>()

    val isRunning: Boolean get() = socket?.isClosed == false

    @Synchronized
    fun start() {
        if (isRunning) return
        require(settings.user.isNotEmpty() && settings.password.isNotEmpty()) { "Windows sharing needs a user name and password" }
        val server = ServerSocket()
        server.reuseAddress = true
        server.bind(InetSocketAddress(settings.port))
        socket = server
        thread(name = "smb-share-accept", isDaemon = true) {
            while (!server.isClosed) {
                val client = try { server.accept() } catch (_: IOException) { break }
                if (clients.size >= MOST_CLIENTS) { runCatching { client.close() }; continue }
                clients += client
                thread(name = "smb-share", isDaemon = true) {
                    settings.gate?.entered()
                    try { Visit(client).run() } catch (_: Exception) {
                        // A broken connection or nonsense on the line ends this visit only.
                    } finally {
                        clients -= client
                        runCatching { client.close() }
                        settings.gate?.left()
                    }
                }
            }
        }
    }

    @Synchronized
    override fun close() {
        runCatching { socket?.close() }
        socket = null
        clients.forEach { runCatching { it.close() } }
    }

    // ---- One connected computer ----

    /** A file, folder or named pipe someone has open. */
    private inner class Handle(val file: File?, val access: Int) : Closeable {
        /** Set for the pipe on which computers ask what is shared. */
        val pipe: SmbShareList? = if (file == null) SmbShareList(SHARE) else null
        var deleteWhenClosed = false
        var listing: List<Pair<String, File>>? = null
        var at = 0
        private var channel: FileChannel? = null
        private var writing = false

        /** The file itself, opened when first read or written so that a rename in between isn't blocked. */
        fun data(write: Boolean): FileChannel {
            channel?.let { if (writing || !write) return it else it.close() }
            val options = if (write) setOf(StandardOpenOption.READ, StandardOpenOption.WRITE) else setOf(StandardOpenOption.READ)
            return FileChannel.open(file!!.toPath(), options).also { channel = it; writing = write }
        }

        fun letGo() { runCatching { channel?.close() }; channel = null }

        override fun close() = letGo()
    }

    private class Failed(val status: Int) : Exception()

    private fun fail(status: Int): Nothing = throw Failed(status)

    /** One question out of a message; positions count from the start of its body. */
    private class Ask(private val b: ByteBuffer) {
        val command = b.getShort(12).toInt() and 0xFFFF
        val credits = b.getShort(14).toInt() and 0xFFFF
        val flags = b.getInt(16)
        val next = b.getInt(20)
        val message = b.getLong(24)
        val treeId = b.getInt(36)
        val session = b.getLong(40)

        fun u8(at: Int) = b.get(64 + at).toInt() and 0xFF
        fun u16(at: Int) = b.getShort(64 + at).toInt() and 0xFFFF
        fun u32(at: Int) = b.getInt(64 + at)
        fun u64(at: Int) = b.getLong(64 + at)

        /** Bytes whose place is counted from the start of the header, as SMB does. */
        fun bytes(from: Int, size: Int): ByteArray {
            if (size == 0) return ByteArray(0)
            if (size < 0 || from < 64 || from.toLong() + size > b.limit()) throw IndexOutOfBoundsException()
            return ByteArray(size).also { b.position(from); b.get(it) }
        }

        fun text(from: Int, size: Int) = String(bytes(from, size), Charsets.UTF_16LE)
        val related get() = flags and 4 != 0
    }

    private class Answer(val status: Int, val body: ByteArray)

    private inner class Visit(private val client: Socket) {
        private val address = client.inetAddress?.hostAddress.orEmpty()
        private val out: OutputStream = BufferedOutputStream(client.getOutputStream(), 64 * 1024)
        private var signIn: SmbSignIn? = null
        private var session = 0L
        private var key: ByteArray? = null
        private var asking = false
        private var leaving = false
        private var dialect = 0
        private val shares = HashMap<Int, Boolean>()
        private var nextShare = 1
        private val open = HashMap<Long, Handle>()
        private var nextHandle = 1L
        private var last = 0L

        fun run() {
            client.tcpNoDelay = true
            // A computer that hasn't signed in gets little time and little room.
            client.soTimeout = 30_000
            if (settings.gate?.admit(address) == false) return
            val input = DataInputStream(client.getInputStream().buffered(64 * 1024))
            try {
                while (true) {
                    val size = try { input.readInt() } catch (_: java.io.EOFException) { return }
                    if (size ushr 24 != 0 || size !in 32..(if (key == null) 64 * 1024 else BIGGEST + 64 * 1024)) return
                    val message = ByteArray(size).also { input.readFully(it) }
                    if (message[0] == 0xFF.toByte()) {
                        if (dialect != 0) return
                        send(older(message) ?: return)
                    } else if (message[0] == 0xFE.toByte()) {
                        send(answer(message) ?: continue)
                    } else return
                }
            } finally {
                open.values.forEach { runCatching { it.close() } }
            }
        }

        private fun send(message: ByteArray) {
            out.write(byteArrayOf(0, (message.size shr 16).toByte(), (message.size shr 8).toByte(), message.size.toByte()))
            out.write(message)
            out.flush()
        }

        /** Older programs open with a question in the first SMB's words, asking whether version 2 is spoken. */
        private fun older(message: ByteArray): ByteArray? {
            val text = String(message, Charsets.ISO_8859_1)
            if (message[4].toInt() != 0x72) return null
            val said = if ("SMB 2.???" in text) 0x02FF else if ("SMB 2.002" in text) 0x0202 else return null
            if (said == 0x0202) dialect = said
            return head(0, 0, 1, 1, 0, 0, 0) + hello(said)
        }

        private fun head(status: Int, command: Int, credits: Int, flags: Int, message: Long, treeId: Int, session: Long): ByteArray = LittleOut(64).apply {
            bytes(byteArrayOf(0xFE.toByte(), 'S'.code.toByte(), 'M'.code.toByte(), 'B'.code.toByte()))
            u16(64); u16(1); u32(status); u16(command); u16(credits); u32(flags); u32(0); u64(message); u32(0xFEFF); u32(treeId); u64(session); zeros(16)
        }.done()

        /** Works through a message, which may hold several questions about the same file, and puts the answers together. */
        private fun answer(message: ByteArray): ByteArray? {
            val whole = LittleOut(1024)
            var at = 0
            var before = 0
            while (true) {
                val b = ByteBuffer.wrap(message, at, message.size - at).slice().order(ByteOrder.LITTLE_ENDIAN)
                if (b.limit() < 66 || b.getInt(0) != 0x424D53FE) return if (whole.size == 0) null else whole.done()
                val step = b.getInt(20)
                if (step != 0 && (step < 64 || step % 8 != 0 || step > b.limit())) throw IOException("Bad message")
                if (step != 0) b.limit(step)
                val ask = Ask(b)
                // Nothing waits here, so there is never anything left to cancel.
                if (ask.command != CANCEL) {
                    val wasIn = key != null
                    val reply = when {
                        wasIn && !ask.related && ask.session != session && ask.command !in setOf(NEGOTIATE, SESSION_SETUP, ECHO) -> Answer(NO_SESSION, ERROR)
                        wasIn && ask.command != NEGOTIATE && ask.command != ECHO && !signed(message, at, if (step == 0) message.size - at else step) -> Answer(DENIED, ERROR)
                        ask.related && before != 0 && before ushr 30 == 3 -> Answer(before, ERROR)
                        else -> try { handle(ask) } catch (f: Failed) { Answer(f.status, ERROR) } catch (_: IndexOutOfBoundsException) { Answer(BAD, ERROR) } catch (e: IOException) { Answer(whyNot(e), ERROR) }
                    }
                    before = reply.status
                    val from = whole.size
                    val treeId = if (ask.command == TREE_CONNECT && reply.status == 0) nextShare - 1 else ask.treeId
                    whole.bytes(head(reply.status, ask.command, ask.credits.coerceIn(1, 128), if (ask.related) 5 else 1, ask.message, treeId, session))
                    whole.bytes(reply.body)
                    if (step != 0) { whole.pad(8); whole.put32(from + 20, whole.size - from) }
                    key?.let { if (reply.status != MORE) seal(whole, from, it) }
                    // The goodbye itself is still signed; after it, someone else may sign in on the same line.
                    if (leaving) { leaving = false; key = null; signIn = null; session = 0; client.soTimeout = 30_000 }
                }
                if (step == 0) return if (whole.size == 0) null else whole.done()
                at += step
            }
        }

        /** Whether the part of [message] from [from] carries the right signature. */
        private fun signed(message: ByteArray, from: Int, size: Int): Boolean {
            val k = key ?: return true
            if (message[from + 16].toInt() and 8 == 0) return false
            val copy = message.copyOfRange(from, from + size)
            val theirs = copy.copyOfRange(48, 64)
            copy.fill(0, 48, 64)
            return MessageDigest.isEqual(theirs, SmbSignIn.hmac("HmacSHA256", k, copy).copyOf(16))
        }

        private fun seal(whole: LittleOut, from: Int, key: ByteArray) {
            val part = whole.done().copyOfRange(from, whole.size)
            part[16] = (part[16].toInt() or 8).toByte()
            whole.put32(from + 16, ByteBuffer.wrap(part).order(ByteOrder.LITTLE_ENDIAN).getInt(16))
            val sum = ByteBuffer.wrap(SmbSignIn.hmac("HmacSHA256", key, part)).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0..3) whole.put32(from + 48 + 4 * i, sum.getInt(4 * i))
        }

        private fun hello(said: Int) = LittleOut().apply {
            u16(65); u16(3); u16(said); u16(0); bytes(id)
            // Bigger pieces per message need the newer version of the language.
            val most = if (said == 0x0202) 65536 else BIGGEST
            u32(if (said == 0x0202) 0 else 4); u32(most); u32(most); u32(most)
            u64(fileTime(System.currentTimeMillis())); u64(fileTime(started))
            u16(128); u16(SmbSignIn.HINT.size); u32(0); bytes(SmbSignIn.HINT)
        }.done()

        private fun handle(ask: Ask): Answer {
            if (ask.command == NEGOTIATE) {
                if (key != null || dialect != 0) throw IOException("Asked twice")
                val offered = (0 until ask.u16(2).coerceAtMost(64)).map { ask.u16(36 + 2 * it) }
                dialect = listOf(0x0210, 0x0202).firstOrNull { it in offered } ?: fail(NOT_SUPPORTED)
                return Answer(0, hello(dialect))
            }
            if (dialect == 0) throw IOException("No greeting")
            if (ask.command == ECHO) return Answer(0, FOUR)
            if (ask.command == SESSION_SETUP) return enter(ask)
            if (key == null) fail(NO_SESSION)
            when (ask.command) {
                LOGOFF -> { open.values.forEach { it.close() }; open.clear(); shares.clear(); leaving = true; return Answer(0, FOUR) }
                TREE_CONNECT -> {
                    val name = ask.text(ask.u16(4), ask.u16(6)).trimEnd('\\').substringAfterLast('\\')
                    val list = name.equals("IPC$", ignoreCase = true)
                    if (!list && !name.equals(SHARE, ignoreCase = true)) fail(NO_SHARE)
                    if (shares.size >= 64) fail(TOO_MUCH)
                    shares[nextShare++] = list
                    return Answer(0, LittleOut().apply { u16(16); u8(if (list) 2 else 1); u8(0); u32(if (list) 0x30 else 0); u32(0); u32(if (settings.readOnly) 0x1200A9 else 0x1F01FF) }.done())
                }
            }
            val onList = shares[ask.treeId] ?: (if (ask.related) shares.values.firstOrNull() else null) ?: fail(NO_TREE)
            return when (ask.command) {
                TREE_DISCONNECT -> { shares -= ask.treeId; Answer(0, FOUR) }
                CREATE -> create(ask, onList)
                CLOSE -> shut(ask)
                FLUSH -> { val h = held(ask, 8); if (h.file?.isFile == true && h.access and WRITES != 0) h.data(true).force(false); Answer(0, FOUR) }
                READ -> read(ask)
                WRITE -> write(ask)
                LOCK -> { held(ask, 8); Answer(0, FOUR) }
                IOCTL -> control(ask)
                QUERY_DIRECTORY -> list(ask)
                QUERY_INFO -> look(ask)
                SET_INFO -> change(ask)
                else -> fail(NOT_SUPPORTED)
            }
        }

        private fun enter(ask: Ask): Answer {
            val blob = ask.bytes(ask.u16(12), ask.u16(14))
            // Signing in again on a connection that already is would only be needed for tickets that run out.
            if (key != null) fail(NOT_SUPPORTED)
            fun body(token: ByteArray) = LittleOut().apply { u16(9); u16(0); u16(72); u16(token.size); bytes(token) }.done()
            if (!asking) {
                val fresh = SmbSignIn(settings.user, settings.password, computer)
                val question = fresh.challenge(blob) ?: fail(BAD_LOGIN)
                signIn = fresh
                asking = true
                session = SecureRandom().nextLong() and Long.MAX_VALUE or 1
                return Answer(MORE, body(question))
            }
            asking = false
            val now = signIn ?: fail(BAD_LOGIN)
            val shared = try { now.check(blob) } catch (_: RuntimeException) { null }
            val misses = wrong.getOrPut(address) { AtomicInteger() }
            if (shared == null) {
                Thread.sleep(minOf(500L * misses.incrementAndGet(), 5_000L))
                fail(BAD_LOGIN)
            }
            misses.set(0)
            key = shared
            client.soTimeout = 15 * 60_000
            client.keepAlive = true
            return Answer(0, body(now.welcome(shared, blob)))
        }

        // ---- Files ----

        private fun held(ask: Ask, at: Int): Handle {
            val number = ask.u64(at)
            return open[if (number == -1L && ask.related) last else number] ?: fail(CLOSED)
        }

        private fun create(ask: Ask, onList: Boolean): Answer {
            if (open.size >= 2048) fail(TOO_MUCH)
            // "The same file" in what follows must never mean one opened earlier, should this fail.
            last = 0
            val access = ask.u32(24)
            val how = ask.u32(36)
            val options = ask.u32(40)
            val name = ask.text(ask.u16(44), ask.u16(46))
            if (onList) {
                if (!name.trimStart('\\').equals("srvsvc", ignoreCase = true)) fail(NOT_FOUND)
                return opened(Handle(null, access), 1)
            }
            if (name.any { it in ":*?\"<>|" || it < ' ' }) fail(BAD_NAME)
            val file = tree.find(name.replace('\\', '/')) ?: fail(NOT_FOUND)
            val there = file.exists()
            val folder = file.isDirectory
            val wantsFolder = options and 1 != 0
            val changes = access and (WRITES or DELETE) != 0 || options and DELETE_ON_CLOSE != 0
            if (there && how == 2) fail(EXISTS)
            if (!there && (how == 1 || how == 4)) fail(if (file.parentFile?.isDirectory == true) NOT_FOUND else NO_PATH)
            if (there && folder && options and 0x40 != 0) fail(IS_FOLDER)
            if (there && !folder && wantsFolder) fail(NOT_FOLDER)
            if (settings.readOnly && (changes || !there || how == 0 || how >= 4)) fail(DENIED)
            var done = 1
            if (!there) {
                if (tree.fixed(file)) fail(DENIED)
                if (file.parentFile?.isDirectory != true) fail(NO_PATH)
                if (!(if (wantsFolder) file.mkdir() else file.createNewFile())) fail(DENIED)
                done = 2
            } else if (!folder && (how == 0 || how >= 4)) {
                FileChannel.open(file.toPath(), StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING).close()
                done = if (how == 0) 0 else 3
            }
            if (options and DELETE_ON_CLOSE != 0 && tree.fixed(file)) fail(DENIED)
            return opened(Handle(file, access).apply { deleteWhenClosed = options and DELETE_ON_CLOSE != 0 }, done)
        }

        private fun opened(handle: Handle, done: Int): Answer {
            last = nextHandle++
            open[last] = handle
            return Answer(0, LittleOut().apply {
                u16(89); u8(0); u8(0); u32(done)
                facts(handle.file); u32(0); u64(last); u64(last); u32(0); u32(0)
            }.done())
        }

        /** Times, sizes and kind, in the order most answers want them. */
        private fun LittleOut.facts(file: File?) {
            val time = fileTime(file?.lastModified() ?: started)
            val size = if (file == null || file.isDirectory) 0 else file.length()
            repeat(4) { u64(time) }
            u64(blocks(size)); u64(size); u32(kindOf(file))
        }

        private fun kindOf(file: File?): Int = when {
            file == null -> 0x80
            file.isDirectory -> 0x10
            else -> 0x20
        } or (if (file != null && file != tree.top && file.name.startsWith(".")) 2 else 0)

        private fun shut(ask: Ask): Answer {
            val number = ask.u64(8).let { if (it == -1L && ask.related) last else it }
            val handle = open.remove(number) ?: fail(CLOSED)
            handle.close()
            val file = handle.file
            if (handle.deleteWhenClosed && file != null && !settings.readOnly && !tree.fixed(file)) file.delete()
            return Answer(0, LittleOut().apply {
                val tell = ask.u16(2) and 1 != 0 && file?.exists() == true
                u16(60); u16(if (tell) 1 else 0); u32(0)
                if (tell) facts(file) else zeros(52)
            }.done())
        }

        private fun read(ask: Ask): Answer {
            val handle = held(ask, 16)
            val size = ask.u32(4)
            if (size !in 0..BIGGEST) fail(BAD)
            val data = if (handle.pipe != null) handle.pipe.take(size) ?: fail(PIPE_EMPTY) else {
                if (handle.file!!.isDirectory) fail(IS_FOLDER)
                if (handle.access and READS == 0) fail(DENIED)
                val from = ask.u64(8)
                if (from < 0) fail(BAD)
                val channel = handle.data(false)
                val left = channel.size() - from
                if (left <= 0 && size > 0) fail(END)
                val buffer = ByteBuffer.allocate(minOf(size.toLong(), left.coerceAtLeast(0)).toInt())
                while (buffer.hasRemaining()) { if (channel.read(buffer, from + buffer.position()) < 0) break }
                if (buffer.position() == buffer.capacity()) buffer.array() else buffer.array().copyOf(buffer.position())
            }
            return Answer(0, LittleOut(data.size + 16).apply { u16(17); u8(80); u8(0); u32(data.size); u32(0); u32(0); bytes(data) }.done())
        }

        private fun write(ask: Ask): Answer {
            val handle = held(ask, 16)
            val data = ask.bytes(ask.u16(2), ask.u32(4))
            if (handle.pipe != null) handle.pipe.put(data) else {
                if (settings.readOnly || handle.access and WRITES == 0) fail(DENIED)
                if (handle.file!!.isDirectory) fail(IS_FOLDER)
                val channel = handle.data(true)
                val from = ask.u64(8).let { if (it == -1L) channel.size() else it }
                if (from < 0) fail(BAD)
                val buffer = ByteBuffer.wrap(data)
                while (buffer.hasRemaining()) channel.write(buffer, from + buffer.position())
            }
            return Answer(0, LittleOut().apply { u16(17); u16(0); u32(data.size); u32(0); u32(0) }.done())
        }

        private fun control(ask: Ask): Answer {
            val what = ask.u32(4)
            val input = ask.bytes(ask.u32(24), ask.u32(28))
            val output = when (what) {
                PIPE_TALK -> held(ask, 8).pipe?.let { it.put(input); it.take(ask.u32(44).coerceIn(0, 65536)) } ?: fail(BAD)
                // Lets the other side make sure nobody talked it into an older version on the way.
                SAME_GREETING -> LittleOut().apply { u32(if (dialect == 0x0202) 0 else 4); bytes(id); u16(3); u16(dialect) }.done()
                REFERRAL -> fail(NOT_FOUND)
                else -> fail(NOT_KNOWN)
            }
            return Answer(0, LittleOut().apply {
                u16(49); u16(0); u32(what); u64(ask.u64(8)); u64(ask.u64(16)); u32(112); u32(0); u32(112); u32(output.size); u32(0); u32(0); bytes(output)
            }.done())
        }

        private fun list(ask: Ask): Answer {
            val handle = held(ask, 8)
            val folder = handle.file?.takeIf { it.isDirectory } ?: fail(BAD)
            val form = ask.u8(2)
            val flags = ask.u8(3)
            val room = ask.u32(28).coerceIn(0, BIGGEST)
            var first = false
            if (handle.listing == null || flags and 0x11 != 0) {
                val pattern = ask.text(ask.u16(24), ask.u16(26)).ifEmpty { "*" }
                val all = listOf("." to folder, ".." to (if (folder == tree.top) folder else folder.parentFile ?: folder)) +
                    tree.children(folder).map { tree.nameOf(it) to it }.sortedBy { it.first.lowercase(Locale.ROOT) }
                handle.listing = if (pattern == "*") all else matcher(pattern).let { m -> all.filter { m.matches(it.first) } }
                handle.at = 0
                first = true
            }
            val items = handle.listing!!
            if (handle.at >= items.size) fail(if (first) NO_SUCH else NO_MORE)
            val out = LittleOut(minOf(room, 64 * 1024))
            var previous = -1
            while (handle.at < items.size) {
                val (name, file) = items[handle.at]
                val entry = entry(form, name, file)
                val from = (out.size + 7) / 8 * 8
                if (from + entry.size > room) break
                out.pad(8)
                if (previous >= 0) out.put32(previous, from - previous)
                previous = from
                out.bytes(entry)
                handle.at++
                if (flags and 2 != 0) break
            }
            if (previous < 0) fail(NO_ROOM)
            return data(out.done())
        }

        private fun entry(form: Int, name: String, file: File) = LittleOut(160).apply {
            val text = name.toByteArray(Charsets.UTF_16LE)
            u32(0); u32(0)
            if (form == 12) { u32(text.size); bytes(text); return@apply }
            val size = if (file.isDirectory) 0 else file.length()
            val time = fileTime(file.lastModified())
            repeat(4) { u64(time) }
            u64(size); u64(blocks(size)); u32(if (name == "." || name == "..") 0x10 else kindOf(file)); u32(text.size)
            when (form) {
                1 -> Unit
                2 -> u32(0)
                3 -> { u32(0); u16(0); zeros(24) }
                37 -> { u32(0); u16(0); zeros(24); u16(0); u64(numberOf(file)) }
                38 -> { u32(0); u32(0); u64(numberOf(file)) }
                else -> fail(BAD_KIND)
            }
            bytes(text)
        }.done()

        private fun look(ask: Ask): Answer {
            val handle = held(ask, 24)
            val room = ask.u32(4).coerceIn(0, 65536)
            val file = handle.file
            val out = LittleOut()
            val size = if (file == null || file.isDirectory) 0 else file.length()
            fun basic() = out.apply { val t = fileTime(file?.lastModified() ?: started); repeat(4) { u64(t) }; u32(kindOf(file)); u32(0) }
            fun standard() = out.apply { u64(blocks(size)); u64(size); u32(1); u8(if (handle.deleteWhenClosed) 1 else 0); u8(if (file?.isDirectory == true) 1 else 0); u16(0) }
            fun named(text: String) = out.apply { val t = text.toByteArray(Charsets.UTF_16LE); u32(t.size); bytes(t) }
            fun path() = if (file == null) "\\srvsvc" else tree.pathOf(file).replace('/', '\\')
            when (ask.u8(2)) {
                1 -> when (ask.u8(3)) {
                    4 -> basic()
                    5 -> standard()
                    6 -> out.u64(numberOf(file))
                    7 -> out.u32(0)
                    8 -> out.u32(handle.access)
                    14 -> out.u64(0)
                    16 -> out.u32(0)
                    17 -> out.u32(0)
                    18 -> { basic(); standard(); out.u64(numberOf(file)); out.u32(0); out.u32(handle.access); out.u64(0); out.u32(0); out.u32(0); named(path()) }
                    22 -> if (file?.isFile == true) { val t = "::\$DATA".toByteArray(Charsets.UTF_16LE); out.u32(0); out.u32(t.size); out.u64(size); out.u64(blocks(size)); out.bytes(t) }
                    28 -> { out.u64(size); out.zeros(8) }
                    34 -> { out.facts(file); out.u32(0) }
                    35 -> { out.u32(kindOf(file)); out.u32(0) }
                    48 -> named(path().trimStart('\\'))
                    21 -> fail(NOT_FOUND)
                    else -> fail(BAD_KIND)
                }
                2 -> {
                    val disk = if (tree.several) File(tree.children(tree.top).first().path) else tree.top
                    val total = disk.totalSpace / UNIT
                    val free = disk.usableSpace / UNIT
                    when (ask.u8(3)) {
                        1 -> { val t = SHARE.toByteArray(Charsets.UTF_16LE); out.u64(fileTime(started)); out.u32(0x53545241); out.u32(t.size); out.u16(0); out.bytes(t) }
                        3 -> { out.u64(total); out.u64(free); out.u32(8); out.u32(512) }
                        4 -> { out.u32(7); out.u32(0x10) }
                        // Called NTFS because Windows refuses to send files over 4 GB to anything it takes for a memory card.
                        5 -> { out.u32(6); out.u32(255); named("NTFS") }
                        7 -> { out.u64(total); out.u64(free); out.u64(free); out.u32(8); out.u32(512) }
                        else -> fail(BAD_KIND)
                    }
                }
                // No access lists on a phone's storage: one that says nothing.
                3 -> { out.u8(1); out.u8(0); out.u16(0x8000); out.zeros(16); if (room < out.size) fail(SMALL) }
                else -> fail(NOT_SUPPORTED)
            }
            val all = out.done()
            return if (all.size <= room) data(all) else if (room < 8) fail(WRONG_SIZE) else data(all.copyOf(room), CUT)
        }

        private fun data(bytes: ByteArray, status: Int = 0) = Answer(status, LittleOut(bytes.size + 8).apply { u16(9); u16(72); u32(bytes.size); bytes(bytes) }.done())

        private fun change(ask: Ask): Answer {
            val handle = held(ask, 16)
            val file = handle.file ?: fail(BAD)
            if (settings.readOnly) fail(DENIED)
            val b = ByteBuffer.wrap(ask.bytes(ask.u16(8), ask.u32(4))).order(ByteOrder.LITTLE_ENDIAN)
            if (ask.u8(2) != 1) fail(NOT_SUPPORTED)
            when (ask.u8(3)) {
                4 -> { val t = b.getLong(16); if (t > 0 && !tree.fixed(file)) { handle.letGo(); file.setLastModified(t / 10_000 - EPOCH) } }
                10, 65 -> {
                    val name = String(ByteArray(b.getInt(16)).also { b.position(20); b.get(it) }, Charsets.UTF_16LE).replace('\\', '/')
                    if (name.any { it in ":*?\"<>|" || it < ' ' }) fail(BAD_NAME)
                    rename(handle, file, tree.find(name) ?: fail(NO_PATH), b.get(0).toInt() and 1 != 0)
                }
                13, 64 -> {
                    val yes = b.get(0).toInt() and 1 != 0
                    if (yes && (tree.fixed(file) || handle.access and DELETE == 0)) fail(DENIED)
                    if (yes && file.isDirectory && file.list()?.isNotEmpty() == true) fail(NOT_EMPTY)
                    handle.deleteWhenClosed = yes
                }
                20 -> {
                    if (handle.access and WRITES == 0 || file.isDirectory) fail(DENIED)
                    val size = b.getLong(0)
                    if (size < 0) fail(BAD)
                    handle.data(true)
                    handle.letGo()
                    java.io.RandomAccessFile(file, "rw").use { it.setLength(size) }
                }
                // Room is taken as the file grows, and the place in the file is said with every read.
                19, 14 -> Unit
                else -> fail(NOT_SUPPORTED)
            }
            return Answer(0, LittleOut(2).u16(2).done())
        }

        private fun rename(handle: Handle, file: File, target: File, replace: Boolean) {
            if (tree.fixed(file) || tree.fixed(target) || handle.access and DELETE == 0) fail(DENIED)
            if (target.path == file.path) return
            // Only the letters' case may differ, which storage that ignores case takes for the same file.
            val same = target.exists() && target.canonicalFile == file.canonicalFile
            if (target.exists() && !same) {
                if (!replace || target.isDirectory) fail(EXISTS)
            }
            if (target.parentFile?.isDirectory != true) fail(NO_PATH)
            if (target.startsWith(file)) fail(DENIED)
            for (h in open.values) if (h.file == file) h.letGo()
            java.nio.file.Files.move(file.toPath(), target.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            for ((n, h) in open.entries.toList()) if (h.file == file) open[n] = Handle(target, h.access).apply { deleteWhenClosed = h.deleteWhenClosed }
        }
    }

    private fun numberOf(file: File?): Long = if (file == null) 1 else MessageDigest.getInstance("MD5").digest(file.path.toByteArray()).let { ByteBuffer.wrap(it).long } or 1

    companion object {
        /** What the shared folder is called: \\phone\Strata. */
        const val SHARE = "Strata"
        private const val BIGGEST = 1024 * 1024
        private const val UNIT = 4096L
        private const val MOST_CLIENTS = 24
        private const val EPOCH = 11_644_473_600_000L

        /** Windows counts tenths of microseconds since 1601. */
        internal fun fileTime(millis: Long): Long = (millis + EPOCH) * 10_000

        private fun blocks(size: Long) = (size + UNIT - 1) / UNIT * UNIT

        /** Windows' wildcards, with the three odd ones it uses for very old programs. */
        internal fun matcher(pattern: String): Regex = Regex(
            pattern.map { c -> when (c) { '*', '<' -> ".*"; '?', '>' -> "."; '"' -> "\\."; else -> Regex.escape(c.toString()) } }.joinToString("").replace(".*\\..*", ".*"),
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )

        private fun whyNot(e: IOException): Int = when (e) {
            is java.nio.file.NoSuchFileException, is java.io.FileNotFoundException -> NOT_FOUND
            is java.nio.file.AccessDeniedException -> DENIED
            is java.nio.file.FileAlreadyExistsException -> EXISTS
            is java.nio.file.DirectoryNotEmptyException -> NOT_EMPTY
            else -> if ("space" in e.message.orEmpty()) FULL else FAILED
        }

        private const val NEGOTIATE = 0; private const val SESSION_SETUP = 1; private const val LOGOFF = 2; private const val TREE_CONNECT = 3
        private const val TREE_DISCONNECT = 4; private const val CREATE = 5; private const val CLOSE = 6; private const val FLUSH = 7
        private const val READ = 8; private const val WRITE = 9; private const val LOCK = 10; private const val IOCTL = 11
        private const val CANCEL = 12; private const val ECHO = 13; private const val QUERY_DIRECTORY = 14
        private const val QUERY_INFO = 16; private const val SET_INFO = 17

        private const val PIPE_TALK = 0x0011C017; private const val SAME_GREETING = 0x00140204; private const val REFERRAL = 0x00060194

        /** Rights that mean reading, changing or deleting; the last two of each are "everything" and "as much as allowed". */
        private const val READS = 0x1 or 0x20 or (1 shl 31) or 0x10000000 or 0x02000000
        private const val WRITES = 0x2 or 0x4 or 0x40000000 or 0x10000000
        private const val DELETE = 0x10000 or 0x10000000
        private const val DELETE_ON_CLOSE = 0x1000

        private const val E = 0xC0000000.toInt()
        private const val MORE = E or 0x16; private const val BAD = E or 0x0D; private const val DENIED = E or 0x22; private const val FAILED = E or 0x01
        private const val NOT_FOUND = E or 0x34; private const val NO_PATH = E or 0x3A; private const val BAD_NAME = E or 0x33; private const val EXISTS = E or 0x35
        private const val BAD_LOGIN = E or 0x6D; private const val NOT_SUPPORTED = E or 0xBB; private const val NOT_KNOWN = E or 0x10; private const val BAD_KIND = E or 0x03
        private const val WRONG_SIZE = E or 0x04; private const val SMALL = E or 0x23; private const val CLOSED = E or 0x128; private const val END = E or 0x11
        private const val IS_FOLDER = E or 0xBA; private const val NOT_FOLDER = E or 0x103; private const val NOT_EMPTY = E or 0x101; private const val FULL = E or 0x7F
        private const val NO_SHARE = E or 0xCC; private const val NO_TREE = E or 0xC9; private const val NO_SESSION = E or 0x203; private const val TOO_MUCH = E or 0x9A
        private const val NO_SUCH = E or 0x0F; private const val PIPE_EMPTY = E or 0xD9
        private const val NO_ROOM = E or 0x04
        private const val NO_MORE = 0x80000006.toInt(); private const val CUT = 0x80000005.toInt()

        private val FOUR = byteArrayOf(4, 0, 0, 0)
        private val ERROR = byteArrayOf(9, 0, 0, 0, 0, 0, 0, 0, 0)
    }
}

/** The small side conversation in which a computer asks which folders are shared (DCE/RPC, NetrShareEnum). */
internal class SmbShareList(private val share: String) {
    private var ready = ByteArray(0)

    fun take(most: Int): ByteArray? {
        if (ready.isEmpty()) return null
        val part = ready.copyOf(minOf(most, ready.size))
        ready = ready.copyOfRange(part.size, ready.size)
        return part
    }

    fun put(message: ByteArray) {
        val b = ByteBuffer.wrap(message).order(ByteOrder.LITTLE_ENDIAN)
        val call = b.getInt(12)
        ready = when (b.get(2).toInt()) {
            11 -> wrap(12, call, agree(b))
            0 -> when (b.getShort(22).toInt()) {
                15 -> wrap(2, call, LittleOut().u32(0).u32(0).bytes(shares()).done().also { size(it) })
                else -> wrap(3, call, LittleOut().u32(0).u32(0).u32(0x1C010002).u32(0).done())
            }
            else -> ByteArray(0)
        }
    }

    private fun size(body: ByteArray) { val n = body.size - 8; for (i in 0..3) body[i] = (n shr (8 * i)).toByte() }

    private fun wrap(kind: Int, call: Int, body: ByteArray) =
        LittleOut().apply { u8(5); u8(0); u8(kind); u8(3); u32(0x10); u16(16 + body.size); u16(0); u32(call); bytes(body) }.done()

    /** Says yes to the plain way of writing data and no to every other one offered. */
    private fun agree(b: ByteBuffer): ByteArray = LittleOut().apply {
        u16(4280); u16(4280); u32(0x53)
        val name = "\\PIPE\\srvsvc\u0000".toByteArray(Charsets.US_ASCII)
        u16(name.size); bytes(name); pad(4)
        val count = b.get(24).toInt() and 0xFF
        u8(count); u8(0); u16(0)
        var at = 28
        repeat(count) {
            val ways = b.get(at + 2).toInt() and 0xFF
            val plain = (0 until ways).any { w -> PLAIN.indices.all { b.get(at + 24 + 20 * w + it) == PLAIN[it] } }
            if (plain) { u16(0); u16(0); bytes(PLAIN) } else { u16(2); u16(2); zeros(20) }
            at += 24 + 20 * ways
        }
    }.done()

    private fun shares(): ByteArray = LittleOut().apply {
        val all = listOf(Triple(share, 0, "This phone's files"), Triple("IPC$", 0x80000003.toInt(), ""))
        u32(1); u32(1); u32(0x20000); u32(all.size); u32(0x20004); u32(all.size)
        all.forEachIndexed { i, s -> u32(0x20008 + 8 * i); u32(s.second); u32(0x2000C + 8 * i) }
        for (s in all) for (t in listOf(s.first, s.third)) {
            val text = (t + "\u0000").toByteArray(Charsets.UTF_16LE)
            u32(text.size / 2); u32(0); u32(text.size / 2); bytes(text); pad(4)
        }
        u32(all.size); u32(0); u32(0)
    }.done()

    private companion object {
        val PLAIN = byteArrayOf(0x04, 0x5D, 0x88.toByte(), 0x8A.toByte(), 0xEB.toByte(), 0x1C, 0xC9.toByte(), 0x11, 0x9F.toByte(), 0xE8.toByte(), 8, 0, 0x2B, 0x10, 0x48, 0x60, 2, 0, 0, 0)
    }
}

package app.strata.net

import app.strata.vfs.FileSystemException
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** One thing in a Bluetooth device's folder listing. */
data class ObexItem(val name: String, val folder: Boolean, val size: Long, val modified: Long)

/**
 * The file-transfer conversation Bluetooth devices hold (OBEX with the folder-browsing service), over any
 * pair of streams. One request at a time; the device remembers a current folder, so every request first
 * walks there from the top.
 */
class ObexClient(input: InputStream, private val output: OutputStream) {
    private val input = DataInputStream(input)
    private var connection: ByteArray? = null
    private var maxPacket = 255

    private class Reply(val code: Int, val headers: List<Pair<Int, ByteArray>>) {
        fun body(): ByteArray = ByteArrayOutputStream().also { out -> headers.filter { it.first == BODY || it.first == END_BODY }.forEach { out.write(it.second) } }.toByteArray()
    }

    private fun text(id: Int, value: String): ByteArray {
        // Names travel as two bytes a letter with a closing zero; an empty name is the header alone.
        val bytes = if (value.isEmpty()) ByteArray(0) else (value + "\u0000").toByteArray(Charsets.UTF_16BE)
        return header(id, bytes)
    }

    private fun header(id: Int, bytes: ByteArray, off: Int = 0, len: Int = bytes.size): ByteArray {
        val out = ByteArray(len + 3)
        out[0] = id.toByte(); out[1] = ((len + 3) shr 8).toByte(); out[2] = (len + 3).toByte()
        System.arraycopy(bytes, off, out, 3, len)
        return out
    }

    private fun four(id: Int, value: Long) = byteArrayOf(id.toByte(), (value shr 24).toByte(), (value shr 16).toByte(), (value shr 8).toByte(), value.toByte())

    private fun who(): ByteArray = connection?.let { byteArrayOf(CONNECTION.toByte()) + it } ?: ByteArray(0)

    private fun send(opcode: Int, extra: ByteArray, vararg headers: ByteArray): Reply {
        val size = 3 + extra.size + headers.sumOf { it.size }
        val packet = ByteArrayOutputStream(size)
        packet.write(opcode); packet.write(size shr 8); packet.write(size)
        packet.write(extra)
        headers.forEach { packet.write(it) }
        output.write(packet.toByteArray())
        output.flush()
        val code = input.readUnsignedByte()
        val length = input.readUnsignedShort()
        val rest = ByteArray((length - 3).coerceAtLeast(0)).also { input.readFully(it) }
        // The answer to "connect" starts with four bytes of its own before the headers.
        var at = if (opcode == 0x80) 4 else 0
        if (opcode == 0x80 && rest.size >= 4) maxPacket = (((rest[2].toInt() and 255) shl 8) or (rest[3].toInt() and 255)).coerceIn(255, 32_000)
        val found = ArrayList<Pair<Int, ByteArray>>()
        while (at < rest.size) {
            val id = rest[at].toInt() and 255
            when (id shr 6) {
                0, 1 -> {
                    if (at + 3 > rest.size) break
                    val len = ((rest[at + 1].toInt() and 255) shl 8) or (rest[at + 2].toInt() and 255)
                    if (len < 3 || at + len > rest.size) break
                    found += id to rest.copyOfRange(at + 3, at + len); at += len
                }
                2 -> { found += id to rest.copyOfRange(at + 1, minOf(rest.size, at + 2)); at += 2 }
                else -> { found += id to rest.copyOfRange(at + 1, minOf(rest.size, at + 5)); at += 5 }
            }
        }
        return Reply(code, found)
    }

    private fun check(reply: Reply, what: String) {
        when (reply.code) {
            0xA0, 0x90 -> Unit
            0xC1, 0xC3 -> throw FileSystemException("The device doesn't allow that for $what. It may need to be unlocked, or to accept the connection on its screen.")
            0xC4 -> throw FileSystemException("$what isn't on the device any more")
            0xD1 -> throw FileSystemException("The device can't do that with $what")
            0xE0, 0xE1 -> throw FileSystemException("The device is full")
            else -> throw FileSystemException("The device refused $what (answer ${"%02X".format(reply.code)})")
        }
    }

    fun connect() {
        val reply = send(0x80, byteArrayOf(0x10, 0, (MAX shr 8).toByte(), MAX.toByte()), header(TARGET, BROWSING))
        if (reply.code != 0xA0) throw FileSystemException("The device doesn't offer its files over Bluetooth. Few phones do; older phones, some cameras and computers set up for it can.")
        connection = reply.headers.firstOrNull { it.first == CONNECTION }?.second
    }

    private fun goTo(folder: String, create: Boolean = false) {
        check(send(0x85, byteArrayOf(0x02, 0), who(), text(NAME, "")), "the top folder")
        val parts = folder.split('/').filter { it.isNotEmpty() }
        for ((i, part) in parts.withIndex()) {
            val making = create && i == parts.lastIndex
            check(send(0x85, byteArrayOf(if (making) 0 else 0x02, 0), who(), text(NAME, part)), part)
        }
    }

    /** Asks until the device says it has sent everything, handing each piece to [sink]. */
    private fun fetch(first: Reply, what: String, sink: (ByteArray) -> Unit) {
        var reply = first
        while (true) {
            check(reply, what)
            reply.headers.filter { it.first == BODY || it.first == END_BODY }.forEach { sink(it.second) }
            if (reply.code == 0xA0) return
            reply = send(0x83, ByteArray(0), who())
        }
    }

    fun list(folder: String): List<ObexItem> {
        goTo(folder)
        val xml = ByteArrayOutputStream()
        fetch(send(0x83, ByteArray(0), who(), header(TYPE, "x-obex/folder-listing\u0000".toByteArray(Charsets.US_ASCII))), "the folder") { xml.write(it) }
        return parseListing(xml.toString("UTF-8"))
    }

    fun get(folder: String, name: String, to: OutputStream) {
        goTo(folder)
        fetch(send(0x83, ByteArray(0), who(), text(NAME, name)), name) { to.write(it) }
    }

    fun put(folder: String, name: String, size: Long, from: InputStream) {
        goTo(folder)
        val room = (maxPacket - 3 - 5 - 3 - 16).coerceAtLeast(64)
        val buffer = ByteArray(room)
        var first = true
        while (true) {
            var n = 0
            while (n < room) { val r = from.read(buffer, n, room - n); if (r < 0) break; n += r }
            val last = n < room
            val body = header(if (last) END_BODY else BODY, buffer, 0, n)
            // The name and length go with the first piece only, and are counted against its room.
            val reply = if (first) {
                val intro = text(NAME, name)
                if (intro.size + 5 + body.size + 8 > maxPacket) {
                    check(send(0x02, ByteArray(0), who(), intro, four(LENGTH, size)), name)
                    send(if (last) 0x82 else 0x02, ByteArray(0), who(), body)
                } else {
                    send(if (last) 0x82 else 0x02, ByteArray(0), who(), intro, four(LENGTH, size), body)
                }
            } else {
                send(if (last) 0x82 else 0x02, ByteArray(0), who(), body)
            }
            first = false
            check(reply, name)
            if (last) return
        }
    }

    fun makeFolder(parent: String, name: String) = goTo("$parent/$name", create = true)

    /** A put with a name and nothing else is how a file or an empty folder is deleted. */
    fun delete(folder: String, name: String) {
        goTo(folder)
        check(send(0x82, ByteArray(0), who(), text(NAME, name)), name)
    }

    fun disconnect() { runCatching { send(0x81, ByteArray(0), who()) } }

    companion object {
        private const val NAME = 0x01
        private const val TYPE = 0x42
        private const val TARGET = 0x46
        private const val BODY = 0x48
        private const val END_BODY = 0x49
        private const val LENGTH = 0xC3
        private const val CONNECTION = 0xCB
        private const val MAX = 16_384

        /** The name of the folder-browsing service, F9EC7BC4-953C-11D2-984E-525400DC9E09. */
        private val BROWSING = byteArrayOf(
            0xF9.toByte(), 0xEC.toByte(), 0x7B, 0xC4.toByte(), 0x95.toByte(), 0x3C, 0x11, 0xD2.toByte(),
            0x98.toByte(), 0x4E, 0x52, 0x54, 0x00, 0xDC.toByte(), 0x9E.toByte(), 0x09,
        )

        internal fun parseListing(xml: String): List<ObexItem> {
            val out = ArrayList<ObexItem>()
            for (m in Regex("<(folder|file)\\s([^>]*?)/?>").findAll(xml)) {
                val attrs = Regex("([\\w-]+)\\s*=\\s*\"([^\"]*)\"").findAll(m.groupValues[2]).associate { it.groupValues[1] to unescape(it.groupValues[2]) }
                val name = attrs["name"]?.takeIf { it.isNotBlank() && it != "." && it != ".." } ?: continue
                out += ObexItem(name, m.groupValues[1] == "folder", attrs["size"]?.toLongOrNull() ?: 0, time(attrs["modified"] ?: attrs["created"]))
            }
            return out
        }

        private fun unescape(s: String) = s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")

        private fun time(text: String?): Long = runCatching {
            val t = text.orEmpty()
            if (t.length < 15) return 0
            java.text.SimpleDateFormat("yyyyMMdd'T'HHmmss", java.util.Locale.US).apply { if (t.endsWith("Z")) timeZone = java.util.TimeZone.getTimeZone("UTC") }.parse(t.take(15))?.time ?: 0
        }.getOrDefault(0)
    }
}

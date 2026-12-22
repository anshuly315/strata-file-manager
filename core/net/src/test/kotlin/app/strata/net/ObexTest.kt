package app.strata.net

import app.strata.vfs.FileSystemException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import kotlin.concurrent.thread

/** A stand-in Bluetooth device keeping folders in memory, written from the OBEX description; packets of 255 bytes. */
private class FakeObex(input: java.io.InputStream, private val out: java.io.OutputStream) {
    val files = HashMap<String, ByteArray>().apply { put("/Photos/a.jpg", ByteArray(1000) { it.toByte() }) }
    val folders = HashSet<String>().apply { add("/"); add("/Photos") }
    private val input = DataInputStream(input)
    private var cwd = "/"
    private var sending: ByteArray? = null
    private var sent = 0
    private var taking: ByteArrayOutputStream? = null
    private var takingName = ""

    private fun reply(code: Int, vararg parts: ByteArray) {
        val size = 3 + parts.sumOf { it.size }
        out.write(byteArrayOf(code.toByte(), (size shr 8).toByte(), size.toByte()) + parts.fold(ByteArray(0)) { a, b -> a + b }); out.flush()
    }
    private fun bytes(id: Int, b: ByteArray) = byteArrayOf(id.toByte(), ((b.size + 3) shr 8).toByte(), (b.size + 3).toByte()) + b
    private fun join(name: String) = if (cwd == "/") "/$name" else "$cwd/$name"

    fun serve() {
        while (true) {
            val op = input.readUnsignedByte(); val len = input.readUnsignedShort()
            val rest = ByteArray(len - 3).also { input.readFully(it) }
            var at = when (op) { 0x80 -> 4; 0x85 -> 2; else -> 0 }
            var name: String? = null; var type = ""; var body: ByteArray? = null; var end = false
            while (at < rest.size) {
                val id = rest[at].toInt() and 255
                if (id shr 6 >= 2) { at += if (id shr 6 == 2) 2 else 5; continue }
                val l = ((rest[at + 1].toInt() and 255) shl 8) or (rest[at + 2].toInt() and 255)
                val v = rest.copyOfRange(at + 3, at + l); at += l
                when (id) { 0x01 -> name = String(v, Charsets.UTF_16BE).trimEnd('\u0000'); 0x42 -> type = String(v).trimEnd('\u0000'); 0x48 -> body = v; 0x49 -> { body = v; end = true } }
            }
            when (op) {
                0x80 -> reply(0xA0, byteArrayOf(0x10, 0, 0, 0xFF.toByte()), byteArrayOf(0xCB.toByte(), 0, 0, 0, 7))
                0x81 -> { reply(0xA0); return }
                0x85 -> when {
                    name.isNullOrEmpty() -> { cwd = "/"; reply(0xA0) }
                    join(name) in folders -> { cwd = join(name); reply(0xA0) }
                    rest[0].toInt() and 2 == 0 -> { folders += join(name); cwd = join(name); reply(0xA0) }
                    else -> reply(0xC4)
                }
                0x83 -> {
                    if (sending == null) {
                        sending = if (type == "x-obex/folder-listing") {
                            val here = cwd.trimEnd('/')
                            ("<?xml version=\"1.0\"?><folder-listing version=\"1.0\"><parent-folder/>" +
                                folders.filter { it != "/" && it.substringBeforeLast('/') == here }.joinToString("") { "<folder name=\"${it.substringAfterLast('/')}\"/>" } +
                                files.filter { it.key.substringBeforeLast('/') == here }.entries.joinToString("") { "<file name=\"${it.key.substringAfterLast('/').replace("&", "&amp;")}\" size=\"${it.value.size}\" modified=\"20240305T100000Z\"/>" } +
                                "</folder-listing>").toByteArray()
                        } else files[join(name.orEmpty())]
                        sent = 0
                    }
                    val all = sending
                    if (all == null) { reply(0xC4) } else {
                        val n = minOf(200, all.size - sent)
                        val last = sent + n == all.size
                        reply(if (last) 0xA0 else 0x90, bytes(if (last) 0x49 else 0x48, all.copyOfRange(sent, sent + n)))
                        sent += n
                        if (last) sending = null
                    }
                }
                0x02, 0x82 -> {
                    if (name != null) takingName = name
                    if (body == null && op == 0x82 && taking == null) {
                        val path = join(takingName)
                        if (files.remove(path) != null || folders.remove(path)) reply(0xA0) else reply(0xC4)
                    } else {
                        val t = taking ?: ByteArrayOutputStream().also { taking = it }
                        body?.let { t.write(it) }
                        if (op == 0x82 && end) { files[join(takingName)] = t.toByteArray(); taking = null; reply(0xA0) } else reply(0x90)
                    }
                }
                else -> reply(0xD1)
            }
        }
    }
}

class ObexTest {
    private fun pair(): Pair<ObexClient, FakeObex> {
        val toDevice = PipedOutputStream(); val atDevice = PipedInputStream(toDevice, 65536)
        val toPhone = PipedOutputStream(); val atPhone = PipedInputStream(toPhone, 65536)
        val device = FakeObex(atDevice, toPhone)
        thread(isDaemon = true) { runCatching { device.serve() } }
        return ObexClient(atPhone, toDevice) to device
    }

    @Test
    fun browsesFetchesSendsAndDeletes() {
        val (client, device) = pair()
        client.connect()
        assertEquals(listOf("Photos"), client.list("/").map { it.name })
        val listed = client.list("/Photos").single()
        assertEquals(ObexItem("a.jpg", false, 1000, 1_709_632_800_000), listed)
        // A file longer than one packet, both ways.
        val got = ByteArrayOutputStream()
        client.get("/Photos", "a.jpg", got)
        assertArrayEquals(device.files["/Photos/a.jpg"], got.toByteArray())
        val data = ByteArray(5000) { (it * 7).toByte() }
        client.put("/Photos", "Ünï & co.bin", data.size.toLong(), data.inputStream())
        assertArrayEquals(data, device.files["/Photos/Ünï & co.bin"])
        assertTrue(client.list("/Photos").any { it.name == "Ünï & co.bin" && it.size == 5000L })
        client.put("/", "empty.txt", 0, ByteArray(0).inputStream())
        assertEquals(0, device.files["/empty.txt"]!!.size)
        client.makeFolder("/Photos", "Trip")
        assertTrue("/Photos/Trip" in device.folders)
        client.delete("/Photos", "a.jpg")
        assertTrue("/Photos/a.jpg" !in device.files)
        try { client.get("/Photos", "a.jpg", ByteArrayOutputStream()); fail("fetched a deleted file") } catch (e: FileSystemException) { assertTrue(e.message!!.contains("any more")) }
        try { client.list("/Nowhere"); fail("listed") } catch (_: FileSystemException) {}
        client.disconnect()
    }
}

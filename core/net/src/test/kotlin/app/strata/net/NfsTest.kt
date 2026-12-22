package app.strata.net

import app.strata.vfs.FileSystemException
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.DataInputStream
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

/**
 * A small NFS version 3 server kept in memory, written from the protocol's description (RFC 1813), answering
 * the mount and the file service on one port. It hands lists over two names at a time allows 65 536
 * bytes a write and takes only 50 000 of them, so the client's loops are used.
 */
private class FakeNfs : AutoCloseable {
    class Node(val id: Long, var name: String, var parent: Node?, val dir: Boolean) {
        var data = ByteArray(0)
        var mtime = 1_600_000_000
        val children = LinkedHashMap<String, Node>()
    }

    private val server = ServerSocket(0)
    val port: Int get() = server.localPort
    private var next = 1L
    private val nodes = HashMap<Long, Node>()
    val root = node("", null, true)
    @Volatile var dropNext = false

    private fun node(name: String, parent: Node?, dir: Boolean) = Node(next++, name, parent, dir).also { nodes[it.id] = it; parent?.children?.put(name, it) }

    init {
        thread(isDaemon = true) {
            runCatching { while (true) { val s = server.accept(); thread(isDaemon = true) { runCatching { serve(s) }; runCatching { s.close() } } } }
        }
    }

    private fun fh(n: Node) = XdrOut().long(n.id).toBytes()
    private fun XdrOut.attr(n: Node) = apply {
        int(if (n.dir) 2 else 1); int(if (n.dir) 0x1FD else 0x1A4); int(1); int(1000); int(1000)
        long(n.data.size.toLong()); long(n.data.size.toLong()); long(0); long(7); long(n.id)
        repeat(3) { int(n.mtime); int(0) }
    }
    private fun XdrOut.post(n: Node?) = apply { if (n == null) bool(false) else { bool(true); attr(n) } }
    private fun XdrOut.wcc(n: Node?) = apply { bool(false); post(n) }

    @Synchronized
    private fun answer(program: Int, procedure: Int, a: XdrIn): XdrOut {
        val out = XdrOut()
        fun find(): Node? = nodes[XdrIn(a.opaque()).long()]
        if (program == 100005) {
            val path = a.string()
            return if (path == "/share") out.int(0).opaque(fh(root)).int(1).int(1) else out.int(2)
        }
        when (procedure) {
            1 -> find()?.let { out.int(0).attr(it) } ?: out.int(70)
            2 -> {
                val n = find() ?: return out.int(70).wcc(null)
                if (a.bool()) a.int(); if (a.bool()) a.int(); if (a.bool()) a.int()
                if (a.bool()) n.data = n.data.copyOf(a.long().toInt())
                if (a.int() == 2) a.long()
                if (a.int() == 2) { n.mtime = a.int(); a.int() }
                out.int(0).wcc(n)
            }
            3 -> {
                val dir = find(); val child = dir?.children?.get(a.string())
                if (child == null) out.int(2).post(dir) else out.int(0).opaque(fh(child)).post(child).post(dir)
            }
            6 -> {
                val n = find() ?: return out.int(70).post(null)
                val from = a.long().toInt().coerceAtMost(n.data.size); val count = a.int().coerceAtMost(150_000)
                val to = minOf(n.data.size, from + count)
                out.int(0).post(n).int(to - from).bool(to == n.data.size).opaque(n.data.copyOfRange(from, to) + ByteArray(if (to == n.data.size) 1000 else 0))
            }
            7 -> {
                val n = find() ?: return out.int(70).wcc(null)
                val offset = a.long().toInt(); a.int(); a.int()
                val sentBytes = a.opaque()
                // More than it said it takes: a real server may hang or crash, so the client must never do it.
                if (sentBytes.size > 65_536) return out.int(22).wcc(n)
                val bytes = if (sentBytes.size > 50_000) sentBytes.copyOf(50_000) else sentBytes
                if (n.data.size < offset + bytes.size) n.data = n.data.copyOf(offset + bytes.size)
                System.arraycopy(bytes, 0, n.data, offset, bytes.size)
                out.int(0).wcc(n).int(bytes.size).int(0).long(1)
            }
            8, 9 -> {
                val dir = find() ?: return out.int(70).wcc(null)
                val name = a.string()
                if (dir.children.containsKey(name)) return out.int(17).wcc(dir)
                val made = node(name, dir, procedure == 9)
                out.int(0).bool(true).opaque(fh(made)).post(made).wcc(dir)
            }
            12, 13 -> {
                val dir = find() ?: return out.int(70).wcc(null)
                val child = dir.children[a.string()] ?: return out.int(2).wcc(dir)
                if (child.children.isNotEmpty()) return out.int(66).wcc(dir)
                dir.children.remove(child.name); nodes.remove(child.id)
                out.int(0).wcc(dir)
            }
            14 -> {
                val from = find(); val name = a.string(); val to = find(); val newName = a.string()
                val child = from?.children?.get(name)
                if (child == null || to == null) return out.int(2).wcc(from).wcc(to)
                from.children.remove(name); child.name = newName; child.parent = to; to.children[newName] = child
                out.int(0).wcc(from).wcc(to)
            }
            16, 17 -> {
                val dir = find() ?: return out.int(70).post(null)
                val cookie = a.long().toInt()
                val all = dir.children.values.toList()
                out.int(0).post(dir).long(5)
                for ((i, n) in all.withIndex().drop(cookie).take(2)) {
                    out.bool(true).long(n.id).string(n.name).long(i + 1L)
                    // Every other entry comes without its details, as some servers do.
                    if (procedure == 17) { if (i % 2 == 0) out.post(n).bool(true).opaque(fh(n)) else out.bool(false).bool(false) }
                }
                out.bool(false).bool(cookie + 2 >= all.size)
            }
            18 -> out.int(0).post(root).long(1000).long(400).long(400).long(9).long(9).long(9).int(0)
            19 -> out.int(0).post(root).int(65_536).int(65_536).int(4096).int(65_536).int(65_536).int(4096).int(8192).long(1L shl 40).int(1).int(0).int(27)
            21 -> out.int(0).wcc(find()).long(1)
            else -> out.int(10004)
        }
        return out
    }

    private fun serve(socket: Socket) {
        val input = DataInputStream(socket.getInputStream())
        while (true) {
            val head = input.readInt()
            val body = ByteArray(head and 0x7FFFFFFF).also { input.readFully(it) }
            if (dropNext) { dropNext = false; return }
            val x = XdrIn(body)
            val xid = x.int(); x.int(); x.int()
            val program = x.int(); x.int(); val procedure = x.int()
            x.int(); x.opaque(); x.int(); x.opaque()
            val reply = XdrOut().int(xid).int(1).int(0).int(0).int(0).int(0).toBytes() + answer(program, procedure, x).toBytes()
            // Sent in two pieces, to check the client puts them together.
            val cut = reply.size / 2
            val out = java.io.DataOutputStream(socket.getOutputStream())
            out.writeInt(cut); out.write(reply, 0, cut)
            out.writeInt((reply.size - cut) or (1 shl 31)); out.write(reply, cut, reply.size - cut)
            out.flush()
        }
    }

    override fun close() { server.close() }
}

class NfsTest {
    private val server = FakeNfs()
    @After fun close() = server.close()

    private fun open(share: String = "/share", path: String = "") =
        NfsFileSystem(NetConfig(id = "n", name = "Share", kind = NetKind.NFS, host = "127.0.0.1", port = server.port, share = share, path = path)).apply { mountPort = server.port }

    @Test
    fun everythingAFileManagerDoes() = runBlocking {
        val fs = open()
        assertEquals("docs", fs.createDirectory("/", "docs").name)
        val data = ByteArray(700_000) { (it * 31 % 251).toByte() }
        fs.openOutput("/docs/big.bin").use { it.write(data, 0, 300_000); it.write(data, 300_000, 400_000) }
        assertEquals(700_000L, fs.stat("/docs/big.bin")!!.size)
        assertTrue(data.contentEquals(fs.openInput("/docs/big.bin").use { it.readBytes() }))
        fs.openInput("/docs/big.bin").use { s -> s.skip(699_990); assertEquals(10, s.readBytes().size) }
        fs.openOutput("/docs/big.bin").use { it.write("abc".toByteArray()) }
        fs.openAppend("/docs/big.bin")!!.use { it.write("def".toByteArray()) }
        assertEquals("abcdef", fs.openInput("/docs/big.bin").use { it.readBytes().toString(Charsets.UTF_8) })
        for (n in listOf("a.txt", "b.txt", "c.txt", "d.txt")) fs.createFile("/docs", n)
        try { fs.createFile("/docs", "a.txt"); fail("made twice") } catch (e: FileSystemException) { assertTrue(e.message!!.contains("already")) }
        // Five names arrive two at a time, some without details.
        assertEquals(listOf("big.bin", "a.txt", "b.txt", "c.txt", "d.txt"), fs.list("/docs").map { it.name })
        assertEquals("Ünï code.txt", fs.rename("/docs/a.txt", "Ünï code.txt").name)
        try { fs.rename("/docs/b.txt", "c.txt"); fail("renamed over a file") } catch (_: FileSystemException) {}
        assertNull(fs.stat("/docs/a.txt"))
        fs.createDirectory("/docs", "sub")
        assertTrue(fs.moveFast("/docs/Ünï code.txt", "/docs/sub/moved.txt"))
        assertEquals(listOf("moved.txt"), fs.list("/docs/sub").map { it.name })
        fs.setLastModified("/docs/sub/moved.txt", 1_700_000_000_000)
        assertEquals(1_700_000_000_000, fs.stat("/docs/sub/moved.txt")!!.lastModified)
        assertEquals(600L, fs.space("/")!!.used)
        // A second connection starts inside a folder and finds paths it has never listed.
        val inside = open(path = "/docs")
        assertEquals(5, inside.list("/").size)
        assertNotNull(inside.stat("/sub/moved.txt"))
        inside.close()
        // Deleting a folder empties it first.
        fs.delete("/docs")
        assertNull(fs.stat("/docs"))
        assertTrue(fs.list("/").isEmpty())
        fs.close()
    }

    @Test
    fun aDroppedConnectionIsOpenedAgain() = runBlocking {
        val fs = open()
        fs.createFile("/", "kept.txt")
        server.dropNext = true
        assertEquals(listOf("kept.txt"), fs.list("/").map { it.name })
        fs.close()
    }

    @Test
    fun aFolderThatIsNotSharedIsNamed() = runBlocking {
        try {
            open(share = "/elsewhere").list("/")
            fail("opened")
        } catch (e: FileSystemException) {
            assertTrue(e.message, e.message!!.contains("/elsewhere"))
        }
    }
}

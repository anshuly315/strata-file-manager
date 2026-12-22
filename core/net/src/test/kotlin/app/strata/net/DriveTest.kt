package app.strata.net

import app.strata.vfs.FileSystemException
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetSocketAddress
import java.net.URLDecoder

/** A small Google Drive in memory: just the parts of the v3 API that Strata uses. */
private class FakeDrive {
    class Node(val id: String, var name: String, val mime: String, var parent: String, var bytes: ByteArray = ByteArray(0), var trashed: Boolean = false)

    val nodes = linkedMapOf("root" to Node("root", "My Drive", DriveFileSystem.FOLDER, ""))
    private var next = 1
    var validToken = "good"
    val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)

    init {
        server.createContext("/") { ex -> try { handle(ex) } catch (e: Exception) { reply(ex, 500, e.toString()) } }
        server.start()
    }

    val url get() = "http://127.0.0.1:${server.address.port}"

    private fun json(n: Node) = buildJsonObject {
        put("id", n.id)
        put("name", n.name)
        put("mimeType", n.mime)
        if (n.mime != DriveFileSystem.FOLDER) put("size", n.bytes.size.toString())
        put("modifiedTime", "2026-12-10T08:00:00Z")
        put("trashed", n.trashed)
    }

    private fun reply(ex: HttpExchange, code: Int, body: String) {
        val bytes = body.toByteArray()
        ex.sendResponseHeaders(code, if (bytes.isEmpty()) -1 else bytes.size.toLong())
        if (bytes.isNotEmpty()) ex.responseBody.use { it.write(bytes) }
        ex.close()
    }

    private fun handle(ex: HttpExchange) {
        if (ex.requestHeaders.getFirst("Authorization") != "Bearer $validToken") return reply(ex, 401, "{}")
        val query = ex.requestURI.rawQuery.orEmpty().split('&').filter { it.isNotEmpty() }
            .associate { URLDecoder.decode(it.substringBefore('='), "UTF-8") to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
        val path = ex.requestURI.path
        val body = ex.requestBody.readBytes()
        when {
            path == "/drive/v3/about" -> reply(ex, 200, """{"user":{"emailAddress":"me@example.com"}}""")
            path == "/drive/v3/drives" -> reply(ex, 200, """{"drives":[{"id":"team","name":"Clinic"}]}""")
            path == "/drive/v3/files" && ex.requestMethod == "GET" -> {
                val q = query["q"].orEmpty()
                val parent = if (q.startsWith("sharedWithMe = true")) "others" else Regex("^'(.*?)' in parents").find(q)!!.groupValues[1]
                // As Drive does: what is in a shared drive stays unseen unless it is asked for.
                if (parent.startsWith("team") && (query["includeItemsFromAllDrives"] != "true" || query["supportsAllDrives"] != "true" || query["driveId"] != "team")) {
                    return reply(ex, 200, """{"files":[]}""")
                }
                val name = Regex("name = '((?:[^'\\\\]|\\\\.)*)'").find(q)?.groupValues?.get(1)?.replace("\\'", "'")?.replace("\\\\", "\\")
                val found = nodes.values.filter { it.parent == parent && !it.trashed && (name == null || it.name == name) }
                reply(ex, 200, buildJsonObject { put("files", JsonArray(found.map { json(it) })) }.toString())
            }
            path == "/drive/v3/files" && ex.requestMethod == "POST" -> {
                val o = Json.parseToJsonElement(body.decodeToString()).jsonObject
                val n = Node("f${next++}", o["name"]!!.jsonPrimitive.content, o["mimeType"]?.jsonPrimitive?.content ?: "application/octet-stream",
                    o["parents"]!!.jsonArray[0].jsonPrimitive.content)
                nodes[n.id] = n
                reply(ex, 200, json(n).toString())
            }
            path.startsWith("/upload/drive/v3/files/") -> {
                val n = nodes[path.substringAfterLast('/')] ?: return reply(ex, 404, "{}")
                n.bytes = body
                reply(ex, 200, json(n).toString())
            }
            path.startsWith("/drive/v3/files/") -> {
                val n = nodes[path.removePrefix("/drive/v3/files/")] ?: return reply(ex, 404, "{}")
                when (ex.requestMethod) {
                    "GET" -> if (query["alt"] == "media") {
                        ex.sendResponseHeaders(200, n.bytes.size.toLong())
                        ex.responseBody.use { it.write(n.bytes) }
                        ex.close()
                    } else {
                        reply(ex, 200, json(n).toString())
                    }
                    "PATCH" -> {
                        val o = Json.parseToJsonElement(body.decodeToString()).jsonObject
                        o["name"]?.let { n.name = it.jsonPrimitive.content }
                        o["trashed"]?.let { n.trashed = it.jsonPrimitive.content == "true" }
                        query["addParents"]?.let { n.parent = it }
                        reply(ex, 200, json(n).toString())
                    }
                    else -> reply(ex, 405, "{}")
                }
            }
            else -> reply(ex, 404, "{}")
        }
    }
}

class DriveTest {
    private lateinit var drive: FakeDrive
    private var token = "stale"
    private var rejected = 0

    private fun fs(share: String = "") = DriveFileSystem(
        NetConfig(id = "d", name = "Drive", kind = NetKind.GDRIVE, host = "", user = "me@example.com", share = share),
        token = { token },
        onRejected = { rejected++; token = "good" },
        api = drive.url,
    )

    @Before fun start() { drive = FakeDrive() }

    @After fun stop() { drive.server.stop(0) }

    @Test
    fun browseWriteReadRenameMoveDelete() = runTest {
        val fs = fs()
        // The first token is turned down; a fresh one is fetched and the call tried again.
        assertEquals("me@example.com", fs.account())
        assertEquals(1, rejected)

        fs.createDirectory("/", "Photos")
        fs.createDirectory("/Photos", "It's 2026")
        fs.openOutput("/Photos/It's 2026/note.txt").use { it.write("hello drive".toByteArray()) }
        assertEquals(listOf("Photos"), fs.list("/").map { it.name })
        val inside = fs.list("/Photos/It's 2026")
        assertEquals(listOf("note.txt"), inside.map { it.name })
        assertEquals(11L, inside[0].size)
        assertEquals("hello drive", fs.openInput("/Photos/It's 2026/note.txt").use { it.readBytes().decodeToString() })

        // Writing again replaces the contents.
        fs.openOutput("/Photos/It's 2026/note.txt").use { it.write("v2".toByteArray()) }
        assertEquals("v2", fs.openInput("/Photos/It's 2026/note.txt").use { it.readBytes().decodeToString() })

        fs.rename("/Photos/It's 2026/note.txt", "renamed.txt")
        assertNull(fs.stat("/Photos/It's 2026/note.txt"))
        assertEquals(2L, fs.stat("/Photos/It's 2026/renamed.txt")!!.size)

        assertTrue(fs.moveFast("/Photos/It's 2026/renamed.txt", "/Photos/moved.txt"))
        assertEquals(setOf("It's 2026", "moved.txt"), fs.list("/Photos").map { it.name }.toSet())

        fs.delete("/Photos/moved.txt")
        assertNull(fs.stat("/Photos/moved.txt"))
        // Deleting puts it in Drive's bin rather than erasing it.
        assertTrue(drive.nodes.values.single { it.name == "moved.txt" }.trashed)

        try {
            fs.createDirectory("/Photos", "It's 2026")
            throw AssertionError("a second folder of the same name was made")
        } catch (e: FileSystemException) {
            assertTrue(e.message!!.contains("already exists"))
        }
        assertFalse(fs.moveFast("/Photos", "/Photos/It's 2026/Photos"))
    }

    @Test
    fun sharedDrivesAndWhatOthersShared() = runTest {
        assertEquals(listOf("team" to "Clinic"), fs().sharedDrives())
        val team = fs("team")
        team.createDirectory("/", "Rota")
        assertEquals("team", drive.nodes.values.single { it.name == "Rota" }.parent)
        assertEquals(listOf("Rota"), team.list("/").map { it.name })
        assertTrue(fs().list("/").isEmpty())

        drive.nodes["o1"] = FakeDrive.Node("o1", "From Asha.txt", "text/plain", "others", "hi".toByteArray())
        val others = fs(DriveFileSystem.WITH_ME)
        assertEquals(listOf("From Asha.txt"), others.list("/").map { it.name })
        assertEquals("hi", others.openInput("/From Asha.txt").use { it.readBytes().decodeToString() })
        assertFalse(others.moveFast("/From Asha.txt", "/x.txt"))
        assertTrue(runCatching { others.createFile("/", "new.txt") }.exceptionOrNull() is FileSystemException)
    }

    @Test
    fun quotesNames() {
        assertEquals("it\\'s a \\\\ test", DriveFileSystem.quote("it's a \\ test"))
    }
}

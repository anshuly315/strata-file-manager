package app.strata.net

import app.strata.vfs.FileSystemException
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.net.URLDecoder
import kotlin.random.Random

/** Files by lower-cased path, as both services treat names without regard to case. */
private class Store {
    class Node(var path: String, val folder: Boolean, var bytes: ByteArray = ByteArray(0), var time: String = "2026-01-02T03:04:05Z")

    val nodes = linkedMapOf("" to Node("", true))

    fun get(path: String) = nodes[path.lowercase()]
    fun parent(path: String) = path.substringBeforeLast('/', "")
    fun name(path: String) = path.substringAfterLast('/')
    fun children(path: String) = nodes.values.filter { it.path.isNotEmpty() && parent(it.path).equals(path, ignoreCase = true) }
    fun add(node: Node) {
        nodes[node.path.lowercase()] = node
    }

    fun move(from: String, to: String) {
        val moving = nodes.values.filter { it.path.equals(from, true) || it.path.lowercase().startsWith(from.lowercase() + "/") }
        moving.forEach { nodes.remove(it.path.lowercase()) }
        moving.forEach { it.path = to + it.path.substring(from.length); add(it) }
    }

    fun remove(path: String) {
        nodes.keys.removeAll { it == path.lowercase() || it.startsWith(path.lowercase() + "/") }
    }
}

private abstract class Fake {
    val store = Store()
    var validToken = "good"
    val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    val url get() = "http://127.0.0.1:${server.address.port}"

    init {
        server.createContext("/") { ex ->
            try {
                if (ex.requestHeaders.getFirst("Authorization") != "Bearer $validToken" && needsToken(ex)) reply(ex, 401, "{}") else handle(ex)
            } catch (e: Exception) {
                reply(ex, 500, e.toString())
            }
        }
        server.start()
    }

    open fun needsToken(ex: HttpExchange) = true
    abstract fun handle(ex: HttpExchange)

    fun reply(ex: HttpExchange, code: Int, body: String, type: String = "application/json") = reply(ex, code, body.toByteArray(), type)

    fun reply(ex: HttpExchange, code: Int, body: ByteArray, type: String) {
        ex.responseHeaders.add("Content-Type", type)
        if (code == 204) {
            ex.sendResponseHeaders(204, -1)
        } else {
            ex.sendResponseHeaders(code, body.size.toLong())
            ex.responseBody.write(body)
        }
        ex.close()
    }

    fun body(ex: HttpExchange) = ex.requestBody.readBytes()
}

/** Just the parts of Dropbox's API that Strata uses. */
private class FakeDropbox : Fake() {
    val sessions = HashMap<String, ByteArray>()

    fun meta(n: Store.Node) = buildJsonObject {
        put(".tag", if (n.folder) "folder" else "file")
        put("name", store.name(n.path))
        put("path_display", n.path)
        if (!n.folder) {
            put("size", n.bytes.size)
            put("client_modified", n.time)
        }
    }

    fun err(ex: HttpExchange, summary: String) = reply(ex, 409, buildJsonObject { put("error_summary", summary) }.toString())

    override fun handle(ex: HttpExchange) {
        val path = ex.requestURI.path.removePrefix("/2/")
        val arg = ex.requestHeaders.getFirst("Dropbox-API-Arg")?.let { Json.parseToJsonElement(it).jsonObject }
        val raw = body(ex)
        val o = if (arg == null && raw.isNotEmpty() && String(raw) != "null") Json.parseToJsonElement(String(raw)).jsonObject else JsonObject(emptyMap())
        fun s(obj: JsonObject, k: String) = obj[k]!!.jsonPrimitive.content
        when (path) {
            "files/list_folder" -> {
                val p = s(o, "path")
                val n = store.get(p) ?: return err(ex, "path/not_found/")
                if (!n.folder) return err(ex, "path/not_folder/")
                val all = store.children(p)
                // Two pages, to exercise "continue".
                val first = all.take(1)
                reply(ex, 200, buildJsonObject {
                    put("entries", buildJsonArray { first.forEach { add(meta(it)) } })
                    put("has_more", all.size > 1)
                    put("cursor", p)
                }.toString())
            }
            "files/list_folder/continue" -> {
                val p = s(o, "cursor")
                reply(ex, 200, buildJsonObject {
                    put("entries", buildJsonArray { store.children(p).drop(1).forEach { add(meta(it)) } })
                    put("has_more", false)
                    put("cursor", p)
                }.toString())
            }
            "files/get_metadata" -> {
                val n = store.get(s(o, "path")) ?: return err(ex, "path/not_found/..")
                reply(ex, 200, meta(n).toString())
            }
            "files/create_folder_v2" -> {
                val p = s(o, "path")
                if (store.get(p) != null) return err(ex, "path/conflict/folder/")
                if (store.get(store.parent(p))?.folder != true) return err(ex, "path/not_found/")
                val n = Store.Node(p, true).also { store.add(it) }
                reply(ex, 200, buildJsonObject { put("metadata", meta(n)) }.toString())
            }
            "files/move_v2" -> {
                val from = s(o, "from_path")
                val to = s(o, "to_path")
                store.get(from) ?: return err(ex, "from_lookup/not_found/")
                if (store.get(to) != null && !from.equals(to, true)) return err(ex, "to/conflict/file/")
                store.move(from, to)
                reply(ex, 200, buildJsonObject { put("metadata", meta(store.get(to)!!)) }.toString())
            }
            "files/delete_v2" -> {
                val p = s(o, "path")
                val n = store.get(p) ?: return err(ex, "path_lookup/not_found/")
                store.remove(p)
                reply(ex, 200, buildJsonObject { put("metadata", meta(n)) }.toString())
            }
            "files/download" -> {
                val n = store.get(s(arg!!, "path")) ?: return err(ex, "path/not_found/")
                reply(ex, 200, n.bytes, "application/octet-stream")
            }
            "files/upload" -> {
                val p = s(arg!!, "path")
                if (s(arg, "mode") == "add" && store.get(p) != null) return err(ex, "path/conflict/file/")
                val n = Store.Node(p, false, raw).also { store.add(it) }
                reply(ex, 200, meta(n).toString())
            }
            "files/upload_session/start" -> {
                val id = "s${sessions.size}"
                sessions[id] = raw
                reply(ex, 200, buildJsonObject { put("session_id", id) }.toString())
            }
            "files/upload_session/append_v2", "files/upload_session/finish" -> {
                val cursor = arg!!["cursor"]!!.jsonObject
                val id = s(cursor, "session_id")
                val offset = cursor["offset"]!!.jsonPrimitive.longOrNull!!
                val have = sessions[id]!!
                if (offset != have.size.toLong()) return err(ex, "lookup_failed/incorrect_offset/")
                sessions[id] = have + raw
                if (path.endsWith("finish")) {
                    val commit = arg["commit"]!!.jsonObject
                    val n = Store.Node(s(commit, "path"), false, sessions.remove(id)!!).also { store.add(it) }
                    reply(ex, 200, meta(n).toString())
                } else {
                    reply(ex, 200, "null")
                }
            }
            "users/get_current_account" -> reply(ex, 200, buildJsonObject { put("email", "me@example.com") }.toString())
            else -> reply(ex, 404, "no $path")
        }
    }
}

/** Just the parts of Microsoft Graph's drive API that Strata uses. */
private class FakeGraph : Fake() {
    val ids = HashMap<String, String>() // id -> path
    val uploads = HashMap<String, Pair<String, ByteArray>>()

    fun idOf(path: String): String = ids.entries.firstOrNull { it.value.equals(path, true) }?.key ?: "id${ids.size}".also { ids[it] = path }

    fun meta(n: Store.Node) = buildJsonObject {
        put("id", idOf(n.path))
        put("name", if (n.path.isEmpty()) "root" else store.name(n.path))
        if (n.folder) putJsonObject("folder") { put("childCount", store.children(n.path).size) } else {
            put("size", n.bytes.size)
            putJsonObject("file") {}
        }
        putJsonObject("fileSystemInfo") { put("lastModifiedDateTime", n.time) }
    }

    override fun needsToken(ex: HttpExchange) = !ex.requestURI.path.startsWith("/upload/")

    override fun handle(ex: HttpExchange) {
        val raw = body(ex)
        val full = ex.requestURI.rawPath.removePrefix("/v1.0")
        if (full == "/me") return reply(ex, 200, buildJsonObject { put("userPrincipalName", "me@example.com") }.toString())
        if (full.startsWith("/upload/")) {
            val id = full.removePrefix("/upload/")
            val (target, have) = uploads[id]!!
            val range = ex.requestHeaders.getFirst("Content-Range")!!.removePrefix("bytes ")
            val start = range.substringBefore('-').toLong()
            val total = range.substringAfter('/').toLong()
            if (start != have.size.toLong()) return reply(ex, 416, "{}")
            val now = have + raw
            if (now.size.toLong() == total) {
                uploads.remove(id)
                val n = Store.Node(target, false, now).also { store.add(it) }
                return reply(ex, 201, meta(n).toString())
            }
            uploads[id] = target to now
            return reply(ex, 202, "{}")
        }
        // /me/drive/root[:/a/b:][/what]
        val rest = full.removePrefix("/me/drive/root")
        val path: String
        val what: String
        if (rest.startsWith(":")) {
            val inner = rest.substring(1)
            val end = inner.indexOf(':')
            path = URLDecoder.decode(inner.substring(0, end), "UTF-8")
            what = inner.substring(end + 1).removePrefix("/")
        } else {
            path = ""
            what = rest.removePrefix("/")
        }
        val query = ex.requestURI.rawQuery.orEmpty().split('&').filter { it.isNotEmpty() }
            .associate { URLDecoder.decode(it.substringBefore('='), "UTF-8") to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
        val notFound = """{"error":{"code":"itemNotFound","message":"Item not found"}}"""
        when {
            what == "" && ex.requestMethod == "GET" -> {
                val n = store.get(path) ?: return reply(ex, 404, notFound)
                reply(ex, 200, meta(n).toString())
            }
            what == "" && ex.requestMethod == "DELETE" -> {
                store.get(path) ?: return reply(ex, 404, notFound)
                store.remove(path)
                reply(ex, 204, "")
            }
            what == "" && ex.requestMethod == "PATCH" -> {
                val n = store.get(path) ?: return reply(ex, 404, notFound)
                val o = Json.parseToJsonElement(String(raw)).jsonObject
                val parent = o["parentReference"]?.jsonObject?.get("id")?.jsonPrimitive?.content?.let { ids[it]!! } ?: store.parent(n.path)
                val name = o["name"]?.jsonPrimitive?.content ?: store.name(n.path)
                o["fileSystemInfo"]?.jsonObject?.get("lastModifiedDateTime")?.jsonPrimitive?.content?.let { n.time = it }
                val to = "$parent/$name"
                if (!to.equals(n.path, true)) {
                    if (store.get(to) != null) return reply(ex, 409, """{"error":{"code":"nameAlreadyExists"}}""")
                    store.move(n.path, to)
                }
                reply(ex, 200, meta(store.get(to)!!).toString())
            }
            what == "children" && ex.requestMethod == "GET" -> {
                val kids = store.children(path)
                val skip = query["skip"]?.toInt() ?: 0
                val page = kids.drop(skip).take(1)
                reply(ex, 200, buildJsonObject {
                    put("value", buildJsonArray { page.forEach { add(meta(it)) } })
                    if (skip + 1 < kids.size) put("@odata.nextLink", "$url${ex.requestURI.path}?skip=${skip + 1}")
                }.toString())
            }
            what == "children" && ex.requestMethod == "POST" -> {
                val o = Json.parseToJsonElement(String(raw)).jsonObject
                val p = path + "/" + o["name"]!!.jsonPrimitive.content
                if (store.get(p) != null) return reply(ex, 409, """{"error":{"code":"nameAlreadyExists"}}""")
                val n = Store.Node(p, true).also { store.add(it) }
                reply(ex, 201, meta(n).toString())
            }
            what == "content" && ex.requestMethod == "GET" -> {
                val n = store.get(path) ?: return reply(ex, 404, notFound)
                // Like Graph: a redirect to a download address that needs no token.
                ex.responseHeaders.add("Location", "$url/download/${idOf(n.path)}")
                ex.sendResponseHeaders(302, -1)
                ex.close()
            }
            what == "content" && ex.requestMethod == "PUT" -> {
                if (query["@microsoft.graph.conflictBehavior"] == "fail" && store.get(path) != null) {
                    return reply(ex, 409, """{"error":{"code":"nameAlreadyExists"}}""")
                }
                val n = Store.Node(path, false, raw).also { store.add(it) }
                reply(ex, 201, meta(n).toString())
            }
            what == "createUploadSession" -> {
                val id = "u${uploads.size}"
                uploads[id] = path to ByteArray(0)
                reply(ex, 200, buildJsonObject { put("uploadUrl", "$url/upload/$id") }.toString())
            }
            else -> reply(ex, 404, notFound)
        }
    }

    init {
        server.createContext("/download/") { ex ->
            val id = ex.requestURI.path.removePrefix("/download/")
            if (ex.requestHeaders.getFirst("Authorization") != null) return@createContext reply(ex, 400, "token sent to download host")
            reply(ex, 200, store.get(ids[id]!!)!!.bytes, "application/octet-stream")
        }
    }
}

class CloudTest {
    private val fakes = ArrayList<Fake>()

    @After
    fun stop() = fakes.forEach { it.server.stop(0) }

    private val config = NetConfig(id = "c", name = "Cloud", kind = NetKind.DROPBOX, host = "")

    private suspend fun exercise(fs: RemoteFileSystem, partSize: Int) {
        fs.createDirectory("/", "Photos")
        fs.createDirectory("/Photos", "Trip")
        fs.createFile("/Photos", "note.txt")
        try {
            fs.createFile("/Photos", "note.txt")
            error("made the same file twice")
        } catch (_: FileSystemException) {
        }
        assertEquals(listOf("Trip", "note.txt"), fs.list("/Photos").map { it.name }.sorted())
        assertTrue(fs.stat("/Photos/Trip")!!.isDirectory)
        assertNull(fs.stat("/Photos/missing"))

        fs.openOutput("/Photos/note.txt").use { it.write("hello".toByteArray()) }
        assertEquals("hello", fs.openInput("/Photos/note.txt").use { String(it.readBytes()) })
        assertEquals(5, fs.stat("/Photos/note.txt")!!.size)

        val big = Random(1).nextBytes(partSize * 2 + 17)
        fs.openOutput("/Photos/Trip/big.bin").use { out -> big.toList().chunked(5000).forEach { out.write(it.toByteArray()) } }
        assertArrayEquals(big, fs.openInput("/Photos/Trip/big.bin").use { it.readBytes() })

        val renamed = fs.rename("/Photos/note.txt", "notes.txt")
        assertEquals("/Photos/notes.txt", renamed.path)
        assertTrue(fs.moveFast("/Photos/notes.txt", "/Photos/Trip/notes.txt"))
        assertFalse(fs.moveFast("/Photos/Trip", "/Photos/Trip/inside"))
        assertEquals(listOf("big.bin", "notes.txt"), fs.list("/Photos/Trip").map { it.name }.sorted())

        fs.delete("/Photos/Trip/big.bin")
        assertNull(fs.stat("/Photos/Trip/big.bin"))
    }

    @Test
    fun dropbox() = runTest {
        val fake = FakeDropbox().also { fakes += it }
        DropboxFileSystem.CHUNK = 64 * 1024
        var token = "stale"
        val rejected = ArrayList<String>()
        val fs = DropboxFileSystem(config, token = { token }, onRejected = { rejected += it; token = "good" }, api = fake.url, content = fake.url)
        assertEquals("me@example.com", fs.account())
        assertEquals(listOf("stale"), rejected)
        exercise(fs, 64 * 1024)
        // Names past ASCII travel escaped in the header.
        fs.openOutput("/Café ☕.txt").use { it.write(1) }
        assertEquals(1, fs.stat("/Café ☕.txt")!!.size)
        fs.close()
    }

    @Test
    fun oneDrive() = runTest {
        val fake = FakeGraph().also { fakes += it }
        OneDriveFileSystem.SIMPLE_LIMIT = 1000
        OneDriveFileSystem.CHUNK = 320 * 1024
        val fs = OneDriveFileSystem(config.copy(kind = NetKind.ONEDRIVE), token = { "good" }, api = "${fake.url}/v1.0")
        assertEquals("me@example.com", fs.account())
        exercise(fs, 320 * 1024)
        fs.createDirectory("/", "With space & more")
        assertTrue(fs.list("/").any { it.name == "With space & more" })
        fs.setLastModified("/Photos/Trip/notes.txt", 1_700_000_000_000)
        assertEquals(1_700_000_000_000, fs.stat("/Photos/Trip/notes.txt")!!.lastModified)
        fs.close()
    }

    @Test
    fun signInThroughLoopback() {
        val tokens = object : Fake() {
            override fun needsToken(ex: HttpExchange) = false
            var form = ""
            override fun handle(ex: HttpExchange) {
                form = String(body(ex))
                val f = LoopbackReceiver.parseQuery(form)
                if (f["grant_type"] == "refresh_token") {
                    if (f["refresh_token"] != "r1") return reply(ex, 400, """{"error":"invalid_grant"}""")
                    return reply(ex, 200, """{"access_token":"a2","refresh_token":"r2","expires_in":3600}""")
                }
                val ok = f["code"] == "the-code" && OAuthApp.challenge(f["code_verifier"]!!) == expectChallenge
                reply(ex, if (ok) 200 else 400, if (ok) """{"access_token":"a1","refresh_token":"r1","expires_in":3600}""" else """{"error":"invalid_request"}""")
            }
            var expectChallenge = ""
        }.also { fakes += it }
        val app = OAuthApp("Test", "https://example.com/authorize", "${tokens.url}/token", "client", "files", mapOf("token_access_type" to "offline"))
        LoopbackReceiver(port = 0).use { receiver ->
            val attempt = app.begin(receiver.redirect)
            val sent = LoopbackReceiver.parseQuery(attempt.url.substringAfter('?'))
            assertEquals(receiver.redirect, sent["redirect_uri"])
            assertEquals("offline", sent["token_access_type"])
            tokens.expectChallenge = sent["code_challenge"]!!
            // The browser comes back: first a stray request, then the real one.
            val http = OkHttpClient()
            val port = receiver.redirect.substringAfterLast(':').trimEnd('/')
            http.newCall(Request.Builder().url("http://127.0.0.1:$port/favicon.ico").build()).execute().close()
            val page = http.newCall(Request.Builder().url("http://127.0.0.1:$port/?code=the-code&state=${attempt.state}").build()).execute().use { it.body!!.string() }
            assertTrue(page.contains("Signed in"))
            val code = receiver.await(attempt, "Test", timeoutMillis = 5000)
            val got = app.exchange(http, attempt, code)
            assertEquals("a1", got.access)

            var now = 0L
            val saved = ArrayList<String>()
            val keeper = TokenKeeper(app, got.refresh!!, onNewRefresh = { saved += it }, http = http, clock = { now })
            keeper.seed(got.access, got.expiresInSeconds)
            assertEquals("a1", keeper.get())
            now = 3_600_000
            assertEquals("a2", keeper.get())
            assertEquals(listOf("r2"), saved)
            // r2 isn't known to the fake, so the next refresh says the sign-in is gone.
            keeper.rejected("a2")
            try {
                keeper.get()
                error("refreshed with an unknown token")
            } catch (e: FileSystemException) {
                assertTrue(e.message!!.contains("sign in again"))
            }
        }
    }
}

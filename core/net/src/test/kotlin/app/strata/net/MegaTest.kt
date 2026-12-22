package app.strata.net

import app.strata.vfs.FileSystemException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.security.MessageDigest

private const val PASSWORD = "correct horse Bätt"
private const val EMAIL = "someone@example.com"
private const val PRIVK = "nmVQ7B7hN5VKyacL1JdmdGo7NT2lPs8w3p9Mh-a_bYMeH9W0vQyUDXrexOGgqLeMfl-y_1S8L222rAHjWbSEbSrsY_5WsWfayb2EnHALRZJVXOUEmxPzWu_8dUyofviBbQ8dzn1Uq__6S_-pnS5NClUl6SKJvGaIRQYlpzIHEaqdV0j5Anh3PMngUUVu1bRFNqGTneshXYBoNsV1n5Fy5Y8SJGUFhQWQ3XwMmSHUZuAkWxgRFemiC4KnHzOxHso9tQTUcNjJiwOi6ryVXwasF5pGqj90hYgYCEaT4l5aBRANI-PBovN9i4S30KT3EjhJIMn5oDmEoQW6jUdHUGrtdA-WX-g7vWLB3esCzRi2UJF9IYyN6zKB4PHYJf-JC6Dc-93NfYjrsUUzmEJz2_MtFYGFMSqb5TPu1TsbK445JCWl6vIol5_WeE-VeawnDl7cXY_I6f4cYdpN2qmSWAjFb6tX574SaELpxybjGly9aEyhbsJkhSyWJjIZOSsxKxNpPGiYFmQ6r8db_9tOqWkM3TCtFDLTURVA9fWhEEXddQe2q0vYoEK9_UfmHHfTnHMFRYsSxhT1trfYtkEYAP4irFfxWadbdeS5yeJxe1xqXbfIXgAy1dOQxRPgJnlK-0GBkbZdYWV-GZ6icq3qlvSp9t6y4X_RJqZ8JMYfJoErsvGa7vNmEkMgFA6GGcaByKNYf5etpRdUYAwhT83e1Eg3RQTa6FevLOKYJRpDqcYMwScZ43Wmyz9TzfCzvlotXA_FwOD8XCVUuOvkT2y_Bt5jlr1tMXo7qZpZpv9DMQWgA84dFVV3nvSxhBFiAIUX73fwGdlkWp0gOWvhoS9keqtRi6xzSCtTfv36K5hsWQ8ML3o"
private const val CSID = "B_9lzgbojwOr-xrCEh2UZ2Qz_rNdvdigmNkKsu2tGcoMfyiKuLfHlwDujZh_NYv2xQ3NqQcSw6D2jzlHm80X3kUcrxAMiFvTfD9Nttzk_iHDel5H6VH5T7QgFkPVgWlyIqCRvVnx3f1vTwzlrFlrHroA-1K0070UGNbHMaGA1GDwhKQNKzCPY64aY3U_DL9OVCkyslaJ3jkJj9Ky916y9oGsjAAbXVd1TgNMwrQddPK6cuKKoodqYuf1QbvGEoY5rW2hWGlA0fgw6eaKHIbCNXR37wmtnGnhcK00erXqTwFIGzZGG38GAWUlbFMDDHnHNxAV51YWFLPwCvsZfe3tb91M"
private const val SID = "AQIDBAUGBwgJCgsMDQ4PEBESExQVFhcYGRobHB0eHyAhIiMkJSYnKCkqKw"
private val MASTER = ByteArray(16) { (50 + it).toByte() }

private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

/** A stand-in MEGA account held in memory. It asks for the puzzle once, and hands contents out only in locked form. */
private class FakeMega : Dispatcher() {
    val server = MockWebServer().also { it.dispatcher = this; it.start() }
    val address get() = server.url("/").toString().trimEnd('/')
    val nodes = LinkedHashMap<String, JsonObject>()
    val contents = HashMap<String, ByteArray>()
    val events = ArrayList<JsonObject>()
    val asked = ArrayList<String>()
    var puzzle = true
    var wantsCode = false
    var damage = false
    private var pending = Buffer()
    private var next = 0

    init {
        node("ROOTROOT", "", 2); node("INBOXBOX", "", 3); node("TRASHBIN", "", 4)
    }

    private fun node(h: String, p: String, t: Int) { nodes[h] = buildJsonObject { put("h", h); put("p", p); put("t", t); put("u", "me"); put("a", ""); put("k", ""); put("ts", 1_700_000_000) } }

    fun folder(h: String, p: String, details: String): JsonObject {
        val key = ByteArray(16) { (h.hashCode() + it).toByte() }
        return buildJsonObject {
            put("h", h); put("p", p); put("t", 1); put("u", "me"); put("a", MegaCrypto.sealDetails(key, details)); put("ts", 1_700_000_000)
            // Shared out as well: the owner's key is not the first one listed.
            put("k", "SOMEONE:AAAA/me:" + MegaCrypto.b64(MegaCrypto.ecb(MASTER, true).doFinal(key)))
        }
    }

    private fun json(e: JsonElement) = MockResponse().setBody(e.toString())

    @Synchronized
    override fun dispatch(request: RecordedRequest): MockResponse {
        val url = request.requestUrl!!
        val path = url.encodedPath
        if (path.startsWith("/dl/")) {
            val (from, to) = path.substringAfterLast('/').split('-').map { it.toInt() }
            val bytes = contents[path.split('/')[2]]!!.copyOfRange(from, to + 1)
            if (damage) bytes[0] = (bytes[0] + 1).toByte()
            return MockResponse().setBody(Buffer().write(bytes))
        }
        if (path.startsWith("/ul/")) {
            val (_, _, size, at) = path.split('/')
            assertEquals(at.toLong(), pending.size)
            pending.writeAll(request.body)
            if (pending.size < size.toLong()) return MockResponse()
            val handle = "done${next++}"
            contents[handle] = pending.readByteArray()
            return MockResponse().setBody(handle)
        }
        if (puzzle) {
            val given = request.getHeader("X-Hashcash")
            val token = MegaCrypto.b64(ByteArray(48) { it.toByte() })
            if (given == null) return MockResponse().setResponseCode(402).setHeader("X-Hashcash", "1:255:1700000000:$token")
            val (_, back, prefix) = given.split(':')
            assertEquals(token, back)
            val all = MegaCrypto.unb64(prefix) + ByteArray(262144 * 48) { (it % 48).toByte() }
            assertTrue((MessageDigest.getInstance("SHA-256").digest(all)[0].toInt() and 255) < 0x7F)
            puzzle = false
        }
        if (path == "/sc") {
            assertEquals(SID, url.queryParameter("sid"))
            val since = url.queryParameter("sn")!!.toInt()
            return json(buildJsonObject {
                if (since < events.size) { put("a", JsonArray(events.drop(since))); put("sn", "${events.size}") } else put("w", "http://wait")
            })
        }
        val c = Json.parseToJsonElement(request.body.readUtf8()).jsonArray.single().jsonObject
        fun s(k: String) = c[k]!!.jsonPrimitive.content
        asked += s("a")
        if (s("a") !in setOf("us0", "us")) assertEquals(SID, url.queryParameter("sid"))
        val answer: JsonElement = when (s("a")) {
            "us0" -> buildJsonObject { put("v", 2); put("s", MegaCrypto.b64(ByteArray(32) { it.toByte() })) }
            "us" -> {
                val key = "ba4d8cc6da7c92c58f73cb2a888317c03da3ea16041983d5468e8b3e0503f200"
                val opener = ByteArray(16) { key.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
                val proof = ByteArray(16) { key.substring(32 + it * 2, 34 + it * 2).toInt(16).toByte() }
                when {
                    s("user") != EMAIL || s("uh") != MegaCrypto.b64(proof) -> JsonPrimitive(-9)
                    wantsCode && c["mfa"]?.jsonPrimitive?.content != "123456" -> JsonPrimitive(if (c["mfa"] == null) -26 else -5)
                    else -> buildJsonObject { put("k", MegaCrypto.b64(MegaCrypto.ecb(opener, true).doFinal(MASTER))); put("privk", PRIVK); put("csid", CSID) }
                }
            }
            "f" -> buildJsonObject { put("f", JsonArray(nodes.values.toList())); put("sn", "${events.size}") }
            "g" -> buildJsonObject { put("g", "$address/dl/${s("n").let { nodes[it]!!["x"]!!.jsonPrimitive.content }}"); put("s", 1) }
            "u" -> { pending = Buffer(); buildJsonObject { put("p", "$address/ul/${s("s")}") } }
            "p" -> {
                val n = c["n"]!!.jsonArray.single().jsonObject
                val h = "NODE%04d".format(next++)
                val made = buildJsonObject {
                    put("h", h); put("p", s("t")); put("t", n["t"]!!); put("u", "me"); put("a", n["a"]!!); put("k", "me:" + n["k"]!!.jsonPrimitive.content); put("ts", 1_700_000_000 + next)
                    if (n["t"]!!.jsonPrimitive.long == 0L) { put("s", contents[n["h"]!!.jsonPrimitive.content]!!.size); put("x", n["h"]!!) }
                }
                nodes[h] = made
                buildJsonObject { put("f", buildJsonArray { add(made) }) }
            }
            "m" -> { nodes[s("n")] = JsonObject(nodes[s("n")]!! + ("p" to c["t"]!!)); JsonPrimitive(0) }
            "a" -> { nodes[s("n")] = JsonObject(nodes[s("n")]!! + ("a" to c["attr"]!!) + ("k" to JsonPrimitive("me:" + s("key")))); JsonPrimitive(0) }
            "l" -> JsonPrimitive("LINK1234")
            "uq" -> buildJsonObject { put("mstrg", 21474836480); put("cstrg", 1024) }
            else -> JsonPrimitive(-2)
        }
        return json(buildJsonArray { add(answer) })
    }
}

class MegaTest {
    private val mega = FakeMega()
    @After fun close() = mega.server.shutdown()

    private fun open(path: String = "") = MegaFileSystem(NetConfig(id = "m", name = "MEGA", kind = NetKind.MEGA, host = "", user = EMAIL, password = MegaSession(SID, MASTER).secret, path = path), mega.address)

    /** Values worked out separately in Python, following the reference client. */
    @Test
    fun theSumsMatchTheReference() {
        val old = MegaCrypto.oldPasswordKey(PASSWORD)
        assertEquals("a36f6d43a40e6000fc2967dcf011975f", hex(old))
        assertEquals("OsuVxTRk33g", MegaCrypto.oldUserHash(EMAIL, old))
        assertEquals("ba4d8cc6da7c92c58f73cb2a888317c03da3ea16041983d5468e8b3e0503f200", hex(MegaCrypto.newPasswordKey(PASSWORD, ByteArray(32) { it.toByte() })))
        assertEquals(SID, MegaCrypto.session(PRIVK, CSID, MASTER))
        val key = ByteArray(16) { it.toByte() }
        val nonce = ByteArray(8) { (100 + it).toByte() }
        for ((size, want) in mapOf(0 to "412e60b5ce87591b", 5 to "30b838357a5051d0", 16 to "3490e2defcb9c686", 131072 to "0e4073dc614298f1", 700_001 to "0ea5b5a4d2e0716a")) {
            val data = ByteArray(size) { (it * 31 % 251).toByte() }
            assertEquals("whole, $size", want, hex(MegaCrypto.Check(key, nonce).apply { add(data, 0, size) }.finish()))
            // The same in uneven steps.
            val check = MegaCrypto.Check(key, nonce)
            var at = 0
            while (at < size) { val n = minOf(777, size - at); check.add(data, at, n); at += n }
            assertEquals("steps, $size", want, hex(check.finish()))
        }
        val data = ByteArray(16) { ((32 + it) * 31 % 251).toByte() }
        assertEquals("68df2e2d4781d1ba951d3ee15401cc44", hex(MegaCrypto.stream(key, nonce, 32).doFinal(data)))
    }

    @Test
    fun signsInAndNeverKeepsThePassword() {
        val session = Mega.signIn(" Someone@Example.com ", PASSWORD, address = mega.address)
        assertEquals(SID, session.sid)
        assertArrayEquals(MASTER, session.masterKey)
        assertTrue(PASSWORD !in session.secret)
        assertArrayEquals(MASTER, MegaSession.of(session.secret)!!.masterKey)
        try { Mega.signIn(EMAIL, "wrong", address = mega.address); fail() } catch (e: MegaRefusal) { assertEquals(-9, e.code) }
        mega.wantsCode = true
        try { Mega.signIn(EMAIL, PASSWORD, address = mega.address); fail() } catch (e: MegaRefusal) { assertEquals(-26, e.code) }
        try { Mega.signIn(EMAIL, PASSWORD, "000000", mega.address); fail() } catch (e: MegaRefusal) { assertTrue(e.message!!.contains("two-step")) }
        assertEquals(SID, Mega.signIn(EMAIL, PASSWORD, "123456", mega.address).sid)
    }

    @Test
    fun everythingAFileManagerDoes() = runBlocking {
        val fs = open()
        assertTrue(fs.list("/").isEmpty())
        fs.createDirectory("/", "Docs")
        val data = ByteArray(1_500_000) { (it * 31 % 251).toByte() }
        fs.openOutput("/Docs/big.bin").use { it.write(data) }
        // What the service holds is locked.
        assertTrue(mega.contents.values.single().let { it.size == data.size && !it.contentEquals(data) })
        assertEquals(data.size.toLong(), fs.stat("/Docs/big.bin")!!.size)
        assertArrayEquals(data, fs.openInput("/Docs/big.bin").use { it.readBytes() })
        for (jump in listOf(5L, 16L, 70_001L, 1_400_003L)) {
            fs.openInput("/Docs/big.bin").use { s ->
                assertEquals(data[0], s.read().toByte())
                var left = jump - 1
                while (left > 0) left -= s.skip(left).also { assertTrue(it > 0) }
                assertArrayEquals("after $jump", data.copyOfRange(jump.toInt(), data.size), s.readBytes())
            }
            fs.openInput("/Docs/big.bin").use { s -> assertEquals(jump, s.skip(jump)); assertArrayEquals(data.copyOfRange(jump.toInt(), data.size), s.readBytes()) }
        }
        // Replacing leaves one file here and the old one in the Rubbish Bin.
        fs.openOutput("/Docs/big.bin").use { it.write("new".toByteArray()) }
        assertEquals("new", fs.openInput("/Docs/big.bin").use { it.readBytes().toString(Charsets.UTF_8) })
        assertEquals(1, fs.list("/Docs").size)
        assertEquals(1, mega.nodes.values.count { it["p"]!!.jsonPrimitive.content == "TRASHBIN" })
        fs.createFile("/Docs", "empty.txt")
        assertEquals(0, fs.openInput("/Docs/empty.txt").use { it.readBytes().size })
        try { fs.createFile("/Docs", "empty.txt"); fail("made twice") } catch (_: FileSystemException) {}
        assertEquals("Ünï.txt", fs.rename("/Docs/empty.txt", "Ünï.txt").name)
        assertNull(fs.stat("/Docs/empty.txt"))
        assertTrue(fs.moveFast("/Docs/Ünï.txt", "/moved.txt"))
        assertEquals(setOf("Docs", "moved.txt"), fs.list("/").map { it.name }.toSet())
        assertTrue(fs.shareLink("/Docs/big.bin")!!.url.startsWith("https://mega.nz/file/LINK1234#"))
        assertEquals(1024L, fs.space("/")!!.used)
        // A second sign-in reads it all afresh, from inside a folder.
        assertEquals("new", open("/Docs").openInput("/big.bin").use { it.readBytes().toString(Charsets.UTF_8) })
        fs.delete("/Docs")
        assertNull(fs.stat("/Docs"))
        assertNull(fs.stat("/Docs/big.bin"))
    }

    @Test
    fun damagedContentsAreNoticed() = runBlocking {
        val fs = open()
        fs.openOutput("/a.txt").use { it.write(ByteArray(200_000)) }
        mega.damage = true
        try { fs.openInput("/a.txt").use { it.readBytes() }; fail("not noticed") } catch (e: FileSystemException) { assertTrue(e.message!!.contains("damaged")) }
    }

    @Test
    fun changesMadeElsewhereShowAndDetailsSurvive() = runBlocking {
        val fs = open()
        // A fingerprint holding the date 1 700 000 123, and a label of MEGA's own.
        val print = MegaCrypto.b64(ByteArray(16) + byteArrayOf(4, 0x7B, 0xF1.toByte(), 0x53, 0x65))
        assertTrue(fs.list("/").isEmpty())
        val made = mega.folder("ELSEWHER", "ROOTROOT", """{"n":"From the web","c":"$print","lbl":3}""")
        mega.nodes["ELSEWHER"] = made
        mega.nodes["TWINTWIN"] = mega.folder("TWINTWIN", "ROOTROOT", """{"n":"From the web"}""")
        mega.events += buildJsonObject { put("a", "t"); put("t", buildJsonObject { put("f", buildJsonArray { add(made); add(mega.nodes["TWINTWIN"]!!) }) }) }
        Thread.sleep(3100)
        assertEquals(setOf("From the web", "From the web (2)"), fs.list("/").map { it.name }.toSet())
        assertEquals(1, mega.asked.count { it == "f" })
        val dated = fs.list("/").single { it.lastModified == 1_700_000_123_000 }
        fs.rename(dated.path, "Renamed")
        val after = mega.nodes["ELSEWHER"]!!["a"]!!.jsonPrimitive.content
        val details = MegaCrypto.openDetails(ByteArray(16) { ("ELSEWHER".hashCode() + it).toByte() }, after)!!
        assertTrue(details, "\"lbl\":3" in details && "Renamed" in details && print in details)
        mega.events += buildJsonObject { put("a", "d"); put("n", "TWINTWIN") }
        Thread.sleep(3100)
        assertEquals(listOf("Renamed"), fs.list("/").map { it.name })
        assertNotNull(fs.stat("/Renamed"))
    }
}

package app.strata.net

import app.strata.vfs.FileEntry
import app.strata.vfs.FileSystemException
import app.strata.vfs.Paths
import app.strata.vfs.ShareLink
import app.strata.vfs.StorageSpace
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

/** A numbered refusal from MEGA. */
class MegaRefusal(val code: Int, message: String) : FileSystemException(message)

/** What a MEGA sign-in leaves behind; [secret] is stored in place of the password, which is never kept. */
class MegaSession(val sid: String, val masterKey: ByteArray) {
    val secret: String get() = "$sid ${MegaCrypto.b64(masterKey)}"

    companion object {
        fun of(secret: String): MegaSession? {
            val parts = secret.split(' ')
            val key = parts.getOrNull(1)?.let { runCatching { MegaCrypto.unb64(it) }.getOrNull() }
            return if (parts.size == 2 && parts[0].isNotEmpty() && key?.size == 16) MegaSession(parts[0], key) else null
        }
    }
}

/** One conversation with MEGA's command address: commands go out as JSON, one at a time. */
internal class MegaApi(private val base: String, private val sid: String? = null) {
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS).readTimeout(120, TimeUnit.SECONDS).writeTimeout(120, TimeUnit.SECONDS).build()
    private var count = SecureRandom().nextInt(1_000_000)

    /** Sends one command and returns MEGA's answer to it. */
    fun ask(command: JsonObject): JsonElement = unwrap(post("cs", mapOf("id" to "${count++}"), JsonArray(listOf(command)).toString()))

    /** What changed in the account since [since]. */
    fun news(since: String): JsonObject = unwrap(post("sc", mapOf("sn" to since), "")) as? JsonObject ?: JsonObject(emptyMap())

    @Synchronized
    private fun post(page: String, query: Map<String, String>, body: String): JsonElement {
        val url = "$base/$page".toHttpUrl().newBuilder().apply {
            query.forEach { (k, v) -> addQueryParameter(k, v) }
            sid?.let { addQueryParameter("sid", it) }
        }.build()
        var answer: String? = null
        var wait = 300L
        repeat(8) { attempt ->
            if (attempt > 0) { Thread.sleep(wait); wait = minOf(wait * 2, 8000) }
            val request = Request.Builder().url(url).post(body.toRequestBody(JSON))
            answer?.let { request.header("X-Hashcash", it) }
            http.newCall(request.build()).execute().use { r ->
                if (r.code == 402) {
                    answer = r.header("X-Hashcash")?.let { MegaCrypto.solve(it) } ?: throw FileSystemException("MEGA asked for a check Strata couldn't pass. Try again in a few minutes.")
                    wait = 1
                    return@use
                }
                if (r.code == 500 || r.code == 503) return@use
                if (!r.isSuccessful) throw FileSystemException("MEGA answered ${r.code}")
                val said = Json.parseToJsonElement(r.body?.string().orEmpty().ifBlank { "{}" })
                // -3: busy, ask the same again.
                if (number(said) != -3L) return said
            }
        }
        throw FileSystemException("MEGA is busy; try again in a few minutes")
    }

    private fun number(e: JsonElement): Long? = when (e) {
        is JsonPrimitive -> if (e.isString) null else e.longOrNull
        is JsonArray -> if (e.size == 1) number(e[0]) else null
        else -> null
    }

    private fun unwrap(e: JsonElement): JsonElement {
        val said = if (e is JsonArray) e.firstOrNull() ?: JsonNull else e
        val code = number(said) ?: (said as? JsonObject)?.let { it.num("e") ?: it.num("err") }
        if (code != null && code < 0) throw refusal(code.toInt())
        return said
    }

    fun close() {
        runCatching { http.dispatcher.executorService.shutdown() }
        runCatching { http.connectionPool.evictAll() }
    }

    companion object {
        const val ADDRESS = "https://g.api.mega.co.nz"
        private val JSON = "application/json".toMediaType()

        fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
        fun JsonObject.num(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull

        fun refusal(code: Int): MegaRefusal = MegaRefusal(
            code,
            when (code) {
                -4, -6 -> "MEGA says there were too many tries. Wait a few minutes, then try again."
                -9 -> "It isn't on MEGA any more"
                -11 -> "MEGA doesn't allow that there"
                -12 -> "Something with that name is already there"
                -14, -15 -> "MEGA ended this sign-in. Remove MEGA on the Network screen and add it again."
                -16 -> "MEGA has blocked this account. Sign in on mega.nz to see why."
                -17, -24 -> "Your MEGA's space or transfer allowance is used up"
                -18, -19 -> "MEGA can't do that right now; try again in a few minutes"
                -26 -> "This account needs its two-step code as well"
                else -> "MEGA refused that (error $code)"
            },
        )
    }
}

/** Signing in to MEGA with an e-mail address and password. No app registration is involved. */
object Mega {
    /** Null [code] unless the account uses two-step sign-in; a [MegaRefusal] with code -26 asks for it. */
    fun signIn(email: String, password: String, code: String? = null, address: String = MegaApi.ADDRESS): MegaSession {
        val user = email.trim().lowercase()
        val api = MegaApi(address)
        try {
            val first = with(MegaApi) { (api.ask(buildJsonObject { put("a", "us0"); put("user", user) }) as? JsonObject)?.let { (it.num("v") ?: 0) to it.text("s") } }
            val (opener, proof) = when (first?.first) {
                1L -> MegaCrypto.oldPasswordKey(password).let { it to MegaCrypto.oldUserHash(user, it) }
                2L -> MegaCrypto.newPasswordKey(password, MegaCrypto.unb64(first.second.orEmpty())).let { it.copyOf(16) to MegaCrypto.b64(it.copyOfRange(16, 32)) }
                else -> throw FileSystemException("This MEGA account is of a kind Strata doesn't know")
            }
            val said = api.ask(buildJsonObject {
                put("a", "us"); put("user", user); put("uh", proof)
                if (first.first == 2L) put("sek", MegaCrypto.b64(ByteArray(16).also { SecureRandom().nextBytes(it) }))
                if (!code.isNullOrBlank()) put("mfa", code.trim())
            }) as? JsonObject ?: throw FileSystemException("MEGA's answer made no sense")
            return with(MegaApi) {
                val master = MegaCrypto.ecb(opener, false).doFinal(MegaCrypto.unb64(said.text("k").orEmpty()))
                val locked = said.text("csid") ?: throw FileSystemException("This MEGA account isn't fully set up. Confirm its e-mail on mega.nz first.")
                MegaSession(MegaCrypto.session(said.text("privk").orEmpty(), locked, master), master)
            }
        } catch (e: MegaRefusal) {
            throw when {
                e.code == -9 -> MegaRefusal(-9, "MEGA doesn't know this e-mail address with this password")
                e.code == -5 && code != null -> MegaRefusal(-5, "MEGA didn't accept the two-step code. Type the newest one.")
                else -> e
            }
        } catch (e: IOException) {
            throw FileSystemException(RemoteFileSystem.explainNetwork(NetConfig("", "", NetKind.MEGA, "mega.nz", port = 443), e), e)
        } finally {
            api.close()
        }
    }

    /** Ends the session on MEGA's side, so it no longer shows among the account's sessions. Best effort. */
    fun signOut(secret: String, address: String = MegaApi.ADDRESS) {
        val session = MegaSession.of(secret) ?: return
        val api = MegaApi(address, session.sid)
        runCatching { api.ask(buildJsonObject { put("a", "sml") }) }
        api.close()
    }
}

/**
 * A MEGA account's Cloud Drive. The whole tree of names is fetched once, as MEGA offers no other way, and kept
 * up to date with its news afterwards. Deleted and replaced things go to MEGA's Rubbish Bin. Folders others
 * share with the account are not shown. [NetConfig.password] holds a [MegaSession.secret], never the password.
 */
class MegaFileSystem(config: NetConfig, address: String = MegaApi.ADDRESS) : RemoteFileSystem(config) {
    private val session = MegaSession.of(config.password)
    private val api = MegaApi(address.trimEnd('/'), session?.sid)

    private class Node(val id: String, val parent: String, val type: Int, val size: Long, val added: Long, val fullKey: ByteArray, val details: JsonObject) {
        /** What the contents and details are locked with: a folder's key, or a file's two halves combined. */
        val key: ByteArray get() = if (type == FILE) MegaCrypto.xor(fullKey.copyOf(16), fullKey.copyOfRange(16, 32)) else fullKey
        val nonce: ByteArray get() = fullKey.copyOfRange(16, 24)
        val check: ByteArray get() = fullKey.copyOfRange(24, 32)
        val name: String get() = with(MegaApi) { details.text("n") }.orEmpty()

        /** The file's own date, which MEGA's apps keep at the end of its fingerprint; else when it was added. */
        val time: Long get() {
            val print = with(MegaApi) { details.text("c") }?.let { runCatching { MegaCrypto.unb64(it) }.getOrNull() }
            if (print != null && print.size > 17 && print[16] in 1..8 && print.size >= 17 + print[16]) {
                var t = 0L
                for (i in print[16] - 1 downTo 0) t = (t shl 8) or (print[17 + i].toLong() and 255)
                if (t in 1..99_999_999_999) return t * 1000
            }
            return added * 1000
        }
    }

    private val lock = Any()
    private val nodes = HashMap<String, Node>()
    private val inside = HashMap<String, LinkedHashSet<String>>()
    private var top: String? = null
    private var bin: String? = null
    private var since = ""
    private var checkedAt = 0L

    private val master: ByteArray get() = session?.masterKey ?: throw MegaApi.refusal(-15)

    private fun put(node: Node) {
        nodes[node.id]?.let { inside[it.parent]?.remove(it.id) }
        nodes[node.id] = node
        inside.getOrPut(node.parent) { LinkedHashSet() } += node.id
    }

    private fun drop(id: String) { nodes.remove(id)?.let { inside[it.parent]?.remove(id) } }

    private fun read(o: JsonObject): Node? = with(MegaApi) {
        val id = o.text("h") ?: return null
        val type = o.num("t")?.toInt() ?: return null
        if (type == ROOT) top = id
        if (type == BIN) bin = id
        if (type != FILE && type != FOLDER) return null
        // "owner:key", and more of them for things shared out; only the owner's opens with the master key.
        val owner = o.text("u")
        val locked = o.text("k").orEmpty().split('/').firstOrNull { it.substringBefore(':') == owner }?.substringAfter(':') ?: return null
        val full = runCatching { MegaCrypto.ecb(master, false).doFinal(MegaCrypto.unb64(locked)) }.getOrNull() ?: return null
        if (full.size != (if (type == FILE) 32 else 16)) return null
        val bare = Node(id, o.text("p").orEmpty(), type, o.num("s") ?: 0, o.num("ts") ?: 0, full, JsonObject(emptyMap()))
        val details = o.text("a")?.let { MegaCrypto.openDetails(bare.key, it) }?.let { runCatching { Json.parseToJsonElement(it).jsonObject }.getOrNull() } ?: return null
        Node(id, bare.parent, type, bare.size, bare.added, full, details)
    }

    private fun JsonObject.items(key: String): List<JsonObject> = (this[key] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()

    private fun loadAll() = with(MegaApi) {
        val all = api.ask(buildJsonObject { put("a", "f"); put("c", 1); put("r", 1) }) as? JsonObject ?: throw FileSystemException("MEGA's answer made no sense")
        nodes.clear(); inside.clear()
        for (o in all.items("f")) read(o)?.let(::put)
        since = all.text("sn").orEmpty()
        checkedAt = System.currentTimeMillis()
        if (top == null) throw FileSystemException("MEGA sent no Cloud Drive for this account")
    }

    /** Has the tree ready, fetched the first time and brought up to date when it was last looked at a while ago. */
    private fun ready(fresh: Boolean = false) = with(MegaApi) {
        if (top == null || since.isEmpty()) return@with loadAll()
        if (System.currentTimeMillis() - checkedAt < (if (fresh) FRESH_MS else STALE_MS)) return@with
        var more = true
        while (more) {
            val news = api.news(since)
            val changes = news.items("a")
            for (c in changes) when (c.text("a")) {
                "t" -> (c["t"] as? JsonObject)?.items("f")?.forEach { o -> read(o)?.let(::put) }
                "d" -> c.text("n")?.let(::drop)
                "u" -> nodes[c.text("n").orEmpty()]?.let { n ->
                    val details = c.text("at")?.let { MegaCrypto.openDetails(n.key, it) }?.let { runCatching { Json.parseToJsonElement(it).jsonObject }.getOrNull() }
                    if (details != null) put(Node(n.id, n.parent, n.type, n.size, n.added, n.fullKey, details))
                }
            }
            val next = news.text("sn")
            more = changes.isNotEmpty() && next != null && next != since
            if (next != null) since = next
        }
        checkedAt = System.currentTimeMillis()
    }

    private fun <T> tree(fresh: Boolean = false, block: () -> T): T = guarded { synchronized(lock) { ready(fresh); block() } }

    /** What a folder holds, by the names shown: MEGA allows two things with one name, a file list doesn't. */
    private fun named(folder: String): Map<String, Node> {
        val out = LinkedHashMap<String, Node>()
        for (n in inside[folder].orEmpty().mapNotNull { nodes[it] }.sortedByDescending { it.added }) {
            val name = n.name.replace('/', '∕').ifBlank { "Untitled" }
            var shown = name
            var i = 2
            while (shown in out) {
                val dot = if (n.type == FILE) name.lastIndexOf('.').takeIf { it > 0 } ?: name.length else name.length
                shown = "${name.substring(0, dot)} (${i++})${name.substring(dot)}"
            }
            out[shown] = n
        }
        return out
    }

    /** The id at a path as MEGA has it, or null. */
    private fun idAt(serverPath: String): String? {
        var id = top ?: return null
        for (part in serverPath.split('/').filter { it.isNotEmpty() }) id = named(id)[part]?.id ?: return null
        return id
    }

    private fun need(path: String): Node = nodes[idAt(remote(path)).orEmpty()] ?: throw FileSystemException("${Paths.name(path)} isn't on MEGA any more")

    private fun folder(path: String): String {
        val id = idAt(remote(path)) ?: throw FileSystemException("${Paths.name(path).ifEmpty { "The start folder" }} isn't on MEGA any more")
        if (nodes[id]?.type == FILE) throw FileSystemException("${Paths.name(path)} isn't a folder")
        return id
    }

    private fun entry(path: String, n: Node) = FileEntry(path, Paths.name(path), n.type == FOLDER, if (n.type == FOLDER) 0 else n.size, n.time)

    override suspend fun list(path: String): List<FileEntry> = io {
        val p = Paths.normalize(path)
        tree(fresh = true) { named(folder(p)).map { (name, n) -> entry(Paths.join(p, name), n) } }
    }

    override suspend fun stat(path: String): FileEntry? = io {
        val p = Paths.normalize(path)
        tree { if (p == "/") rootEntry() else nodes[idAt(remote(p)).orEmpty()]?.let { entry(p, it) } }
    }

    private fun lockedKey(full: ByteArray) = MegaCrypto.b64(MegaCrypto.ecb(master, true).doFinal(full))
    private fun mark() = MegaCrypto.b64(ByteArray(8).also { SecureRandom().nextBytes(it) }).take(10).replace('-', 'A').replace('_', 'B')

    /** Has MEGA add one file or folder, and puts it in the tree. */
    private fun add(parent: String, handle: String, type: Int, key: ByteArray, full: ByteArray, details: JsonObject): Node = with(MegaApi) {
        val said = api.ask(buildJsonObject {
            put("a", "p"); put("t", parent)
            put("n", buildJsonArray {
                add(buildJsonObject { put("h", handle); put("t", type); put("a", MegaCrypto.sealDetails(key, details.toString())); put("k", lockedKey(full)) })
            })
            put("i", mark())
        }) as? JsonObject
        val made = said?.items("f")?.firstOrNull()?.let(::read) ?: throw FileSystemException("MEGA didn't confirm ${details.text("n")}")
        put(made)
        made
    }

    override suspend fun createDirectory(parent: String, name: String): FileEntry = io {
        checkName(name)
        val p = Paths.join(Paths.normalize(parent), name)
        tree {
            val into = folder(parent)
            if (name in named(into)) throw FileSystemException("$name already exists")
            val key = ByteArray(16).also { SecureRandom().nextBytes(it) }
            entry(p, add(into, "xxxxxxxx", FOLDER, key, key, buildJsonObject { put("n", name) }))
        }
    }

    override suspend fun createFile(parent: String, name: String): FileEntry = io {
        checkName(name)
        val p = Paths.join(Paths.normalize(parent), name)
        tree { if (name in named(folder(parent))) throw FileSystemException("$name already exists") }
        val empty = File.createTempFile("strata-up", ".part")
        try { entry(p, upload(p, empty)) } finally { empty.delete() }
    }

    private fun moveTo(n: Node, parent: String) {
        api.ask(buildJsonObject { put("a", "m"); put("n", n.id); put("t", parent); put("i", mark()) })
        put(Node(n.id, parent, n.type, n.size, n.added, n.fullKey, n.details))
    }

    private fun nameIt(n: Node, name: String): Node {
        // Everything else kept with the item (its date, labels) stays.
        val details = JsonObject(n.details + ("n" to JsonPrimitive(name)))
        api.ask(buildJsonObject {
            put("a", "a"); put("attr", MegaCrypto.sealDetails(n.key, details.toString())); put("key", lockedKey(n.fullKey)); put("n", n.id); put("i", mark())
        })
        return Node(n.id, nodes[n.id]?.parent ?: n.parent, n.type, n.size, n.added, n.fullKey, details).also(::put)
    }

    override suspend fun rename(path: String, newName: String): FileEntry = io {
        checkName(newName)
        val p = Paths.normalize(path)
        if (p == "/") throw FileSystemException("Rename it on the Network screen")
        tree {
            val n = need(p)
            if (newName in named(n.parent)) throw FileSystemException("$newName already exists")
            entry(Paths.join(Paths.parent(p) ?: "/", newName), nameIt(n, newName))
        }
    }

    override suspend fun moveFast(source: String, targetPath: String): Boolean = io {
        val from = Paths.normalize(source)
        val to = Paths.normalize(targetPath)
        if (from == "/" || to == "/" || Paths.isInside(to, from)) return@io false
        tree {
            val n = need(from)
            val into = folder(Paths.parent(to) ?: "/")
            val name = Paths.name(to)
            if (name in named(into)) return@tree false
            if (into != n.parent) moveTo(n, into)
            if (n.name != name) nameIt(n, name)
            true
        }
    }

    override suspend fun delete(path: String): Unit = io {
        val p = Paths.normalize(path)
        if (p == "/") throw FileSystemException("Remove MEGA on the Network screen")
        tree { moveTo(need(p), bin ?: throw FileSystemException("MEGA sent no Rubbish Bin for this account")) }
    }

    override suspend fun space(path: String): StorageSpace? = io {
        with(MegaApi) {
            val said = api.ask(buildJsonObject { put("a", "uq"); put("xfer", 1); put("strg", 1) }) as? JsonObject
            said?.num("cstrg")?.let { StorageSpace(it, said.num("mstrg")) }
        }
    }

    /** Links are for files; a folder's would need its own key made and handed out. */
    override fun sharesLinks(path: String): Boolean = Paths.normalize(path) != "/"

    override suspend fun shareLink(path: String): ShareLink? = io {
        tree {
            val n = need(path)
            if (n.type != FILE) throw FileSystemException("Strata makes MEGA links for files only")
            val id = (api.ask(buildJsonObject { put("a", "l"); put("n", n.id) }) as? JsonPrimitive)?.content ?: throw FileSystemException("MEGA gave no link for ${n.name}")
            ShareLink("https://mega.nz/file/$id#${MegaCrypto.b64(n.fullKey)}")
        }
    }

    override fun openInput(path: String): InputStream {
        val n = tree { need(path) }
        if (n.type != FILE) throw FileSystemException("${n.name} is a folder")
        val from = guarded { with(MegaApi) { (api.ask(buildJsonObject { put("a", "g"); put("g", 1); put("n", n.id); put("ssl", 2) }) as? JsonObject)?.text("g") } }
            ?: throw FileSystemException("MEGA gave no address to read ${n.name} from")
        return Reading(n, from)
    }

    /** Opens the contents as they arrive. A file read from start to end is also checked against its key. */
    private inner class Reading(private val n: Node, private val from: String) : InputStream() {
        private var body: InputStream? = null
        private var cipher: javax.crypto.Cipher? = null
        private var check: MegaCrypto.Check? = MegaCrypto.Check(n.key, n.nonce)
        private var place = 0L
        private var drop = 0
        private val raw = ByteArray(64 * 1024)
        private var clear = ByteArray(0)
        private var at = 0

        private fun fill(): Boolean {
            while (at >= clear.size) {
                if (place >= n.size) return false
                guarded {
                    val source = body ?: open()
                    var got = 0
                    while (got < raw.size) { val r = source.read(raw, got, raw.size - got); if (r < 0) break; got += r }
                    if (got == 0) throw FileSystemException("MEGA stopped sending ${n.name} part-way")
                    clear = cipher!!.update(raw, 0, got) ?: ByteArray(0)
                    check?.add(clear, 0, clear.size)
                    place += got
                    at = minOf(drop, clear.size).also { drop -= it }
                    if (place >= n.size) check?.let { if (!it.finish().contentEquals(n.check)) throw FileSystemException("${n.name} arrived damaged from MEGA. Try again.") }
                }
            }
            return true
        }

        private fun open(): InputStream {
            // Opening starts on a 16-byte step; what comes before the wanted place is thrown away.
            drop = (place % 16).toInt()
            place -= drop
            if (place > 0) check = null
            cipher = MegaCrypto.stream(n.key, n.nonce, place)
            val r = api.http.newCall(Request.Builder().url("$from/$place-${n.size - 1}").build()).execute()
            if (!r.isSuccessful) {
                r.close()
                throw FileSystemException(if (r.code == 509) "Your MEGA transfer allowance is used up for now" else "MEGA wouldn't send ${n.name} (error ${r.code})")
            }
            return r.body!!.byteStream().also { body = it }
        }

        override fun read(): Int = if (fill()) clear[at++].toInt() and 255 else -1

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            if (!fill()) return -1
            val count = minOf(len, clear.size - at)
            System.arraycopy(clear, at, b, off, count)
            at += count
            return count
        }

        override fun skip(count: Long): Long {
            if (count <= 0) return 0
            val here = minOf(count, (clear.size - at).toLong())
            at += here.toInt()
            val rest = minOf(count - here, n.size - place)
            if (rest <= 0) return here
            // Jumping ahead starts a new request there rather than fetching what is skipped.
            if (body == null || rest > 1_000_000) {
                runCatching { body?.close() }
                body = null; clear = ByteArray(0); at = 0
                place += rest
                return here + rest
            }
            return if (here > 0) here else super.skip(rest)
        }

        override fun close() { runCatching { body?.close() } }
    }

    /** What is written is gathered first and sent when the stream is closed, so the old file stays until then. */
    override fun keepsOldUntilClosed(path: String): Boolean = true

    override fun openOutput(path: String): OutputStream {
        val p = Paths.normalize(path)
        if (p == "/") throw FileSystemException("That's the top of MEGA")
        tree { folder(Paths.parent(p) ?: "/") }
        return SpoolOutputStream { file -> guarded { upload(p, file) } }
    }

    /** Sends [file] locked, then has it appear at [path]; what was there before goes to the Rubbish Bin after that. */
    private fun upload(path: String, file: File): Node = guarded {
        val size = file.length()
        val name = Paths.name(path)
        val to = with(MegaApi) { (api.ask(buildJsonObject { put("a", "u"); put("s", size); put("ssl", 2) }) as? JsonObject)?.text("p") }
            ?: throw FileSystemException("MEGA gave no address to send $name to")
        val key = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val nonce = ByteArray(8).also { SecureRandom().nextBytes(it) }
        val check = MegaCrypto.Check(key, nonce)
        var handle = ""
        RandomAccessFile(file, "r").use { raf ->
            var at = 0L
            var piece = 0
            do {
                val clear = ByteArray(minOf(MegaCrypto.pieceSize(piece++).toLong(), size - at).toInt())
                raf.readFully(clear)
                check.add(clear, 0, clear.size)
                val said = send("$to/$at", if (clear.isEmpty()) clear else MegaCrypto.stream(key, nonce, at).doFinal(clear), name)
                if (said.isNotEmpty()) handle = said
                at += clear.size
            } while (at < size)
        }
        if (handle.isEmpty()) throw FileSystemException("MEGA didn't confirm it has all of $name")
        val sum = check.finish()
        val tail = nonce + sum
        val full = MegaCrypto.xor(key, tail) + tail
        tree {
            val parent = folder(Paths.parent(path) ?: "/")
            val old = named(parent)[name]?.takeIf { it.type == FILE }
            val made = add(parent, handle, FILE, key, full, buildJsonObject { put("n", name) })
            if (old != null) bin?.let { moveTo(old, it) }
            made
        }
    }

    private fun send(url: String, bytes: ByteArray, name: String): String {
        var problem = "MEGA wouldn't take $name"
        repeat(5) { attempt ->
            if (attempt > 0) Thread.sleep(500L shl attempt)
            try {
                api.http.newCall(Request.Builder().url(url).post(bytes.toRequestBody(null)).build()).execute().use { r ->
                    val said = r.body?.string().orEmpty()
                    val refused = said.trim().toIntOrNull()?.takeIf { it < 0 }
                    if (refused != null && refused != -3) throw MegaApi.refusal(refused)
                    if (r.isSuccessful && refused == null) return said
                    problem = "MEGA wouldn't take $name (error ${refused ?: r.code})"
                }
            } catch (e: IOException) {
                problem = explain(e)
            }
        }
        throw FileSystemException(problem)
    }

    override fun explain(e: Exception): String = when (e) {
        is FileSystemException -> e.message ?: "MEGA couldn't do that"
        else -> explainNetwork(config.copy(host = "mega.nz", port = 443), e)
    }

    override fun close() = api.close()

    private companion object {
        const val FILE = 0
        const val FOLDER = 1
        const val ROOT = 2
        const val BIN = 4
        const val FRESH_MS = 3_000L
        const val STALE_MS = 60_000L
    }
}

package app.strata.net

import app.strata.net.OAuthApp.Companion.str
import app.strata.vfs.FileEntry
import app.strata.vfs.FileSystemException
import app.strata.vfs.Paths
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.time.Instant
import java.util.concurrent.TimeUnit

/**
 * Dropbox through its HTTP API, version 2. Dropbox knows files by path, like a disk, so paths go straight through.
 * Deleted things stay in Dropbox's own deleted files for a while. Dropbox keeps its own times, so a copied file
 * shows the time it arrived.
 */
class DropboxFileSystem(
    config: NetConfig,
    private val token: () -> String,
    private val onRejected: (String) -> Unit = {},
    api: String = "https://api.dropboxapi.com",
    content: String = "https://content.dropboxapi.com",
) : RemoteFileSystem(config) {
    private val apiBase = api.trimEnd('/')
    private val contentBase = content.trimEnd('/')
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()

    /** Dropbox's own form of a path: "" for the top, "/a/b" below it. */
    private fun box(path: String): String = remote(path).let { if (it == "/") "" else it }

    private fun send(build: (Request.Builder) -> Request.Builder, retry: Boolean = true): Response {
        val bearer = token()
        val response = http.newCall(build(Request.Builder()).header("Authorization", "Bearer $bearer").build()).execute()
        if (response.code == 401 && retry) {
            response.close()
            onRejected(bearer)
            return send(build, retry = false)
        }
        return response
    }

    /** Dropbox's short reason for a refusal, e.g. "path/not_found/". */
    private fun summary(response: Response): String {
        val text = response.body?.string().orEmpty()
        return runCatching { Json.parseToJsonElement(text).jsonObject.str("error_summary") }.getOrNull() ?: text.take(200)
    }

    private fun refusal(response: Response, what: String, summary: String = summary(response)): FileSystemException {
        val reason = when {
            response.code == 401 -> "Dropbox didn't accept the sign-in. Remove Dropbox on the Network screen and add it again."
            response.code == 429 -> "Dropbox is busy; try again in a moment"
            response.code == 507 || summary.contains("insufficient_space") -> "your Dropbox is full"
            summary.contains("not_found") -> "it isn't on Dropbox any more"
            summary.contains("conflict") -> "something with that name is already there"
            summary.contains("disallowed_name") || summary.contains("malformed_path") -> "Dropbox doesn't allow that name"
            summary.contains("no_write_permission") -> "Dropbox doesn't allow changes there"
            summary.contains("too_many_files") -> "that folder holds too many files to do it in one go"
            else -> summary.ifEmpty { "Dropbox answered ${response.code}" }
        }
        return FileSystemException("$what: $reason")
    }

    private fun rpc(endpoint: String, body: JsonElement?, what: String): JsonObject =
        send({ it.url("$apiBase/2/$endpoint").post((body?.toString() ?: "null").toRequestBody(JSON)) }).use { response ->
            if (!response.isSuccessful) throw refusal(response, what)
            val text = response.body?.string().orEmpty()
            if (text.isBlank() || text == "null") JsonObject(emptyMap()) else Json.parseToJsonElement(text).jsonObject
        }

    private fun entry(path: String, o: JsonObject): FileEntry {
        val folder = o.str(".tag") == "folder"
        val name = o.str("name") ?: Paths.name(path)
        val time = (o.str("client_modified") ?: o.str("server_modified"))?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() } ?: 0
        return FileEntry(
            path = path,
            name = name,
            isDirectory = folder,
            size = if (folder) 0 else o.str("size")?.toLongOrNull() ?: 0,
            lastModified = time,
            isHidden = name.startsWith("."),
        )
    }

    private fun metadata(path: String): JsonObject? {
        val body = buildJsonObject { put("path", box(path)) }.toString().toRequestBody(JSON)
        send({ it.url("$apiBase/2/files/get_metadata").post(body) }).use { response ->
            if (!response.isSuccessful) {
                val summary = summary(response)
                if (response.code == 409 && summary.contains("not_found")) return null
                throw refusal(response, "Couldn't look up ${Paths.name(path)}", summary)
            }
            return Json.parseToJsonElement(response.body?.string().orEmpty()).jsonObject
        }
    }

    override suspend fun space(path: String): app.strata.vfs.StorageSpace? = io {
        val answer = rpc("users/get_space_usage", null, "Couldn't ask Dropbox how full it is")
        val used = (answer["used"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toLongOrNull() ?: return@io null
        val allocation = answer["allocation"] as? kotlinx.serialization.json.JsonObject
        app.strata.vfs.StorageSpace(used, allocation?.let { (it["allocated"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toLongOrNull() })
    }

    /** Dropbox's own preview, for photos and PDFs. */
    override suspend fun thumbnail(path: String, px: Int): ByteArray? = io {
        val p = Paths.normalize(path)
        val size = when {
            px <= 128 -> "w128h128"
            px <= 256 -> "w256h256"
            else -> "w480h320"
        }
        val arg = buildJsonObject {
            putJsonObject("resource") { put(".tag", "path"); put("path", box(p)) }
            put("format", "jpeg")
            put("size", size)
            put("mode", "bestfit")
        }
        send({ it.url("$contentBase/2/files/get_thumbnail_v2").header("Dropbox-API-Arg", headerJson(arg)).post(EMPTY) }).use { response ->
            if (response.isSuccessful) response.body?.bytes() else null
        }
    }

    override fun sharesLinks(path: String): Boolean = Paths.normalize(path) != "/"

    /** The item's public link, reusing one made before. */
    override suspend fun shareLink(path: String): app.strata.vfs.ShareLink? = io {
        val p = Paths.normalize(path)
        val what = "Couldn't share ${Paths.name(p)}"
        val old = rpc("sharing/list_shared_links", buildJsonObject { put("path", box(p)); put("direct_only", true) }, what)["links"]?.jsonArray
            ?.firstOrNull()?.jsonObject?.str("url")
        val url = old ?: rpc(
            "sharing/create_shared_link_with_settings",
            buildJsonObject { put("path", box(p)); putJsonObject("settings") { put("requested_visibility", "public") } },
            what,
        ).str("url") ?: throw FileSystemException("Dropbox gave no link for ${Paths.name(p)}")
        app.strata.vfs.ShareLink(url)
    }

    override suspend fun list(path: String): List<FileEntry> = io {
        val p = Paths.normalize(path)
        val out = ArrayList<FileEntry>()
        var page = rpc("files/list_folder", buildJsonObject { put("path", box(p)); put("limit", 2000) }, "Couldn't list the folder")
        while (true) {
            page["entries"]?.jsonArray?.forEach { e ->
                val o = e.jsonObject
                if (o.str(".tag") != "deleted") out += entry(Paths.join(p, o.str("name") ?: return@forEach), o)
            }
            if (page.str("has_more") != "true") break
            val cursor = page.str("cursor") ?: break
            page = rpc("files/list_folder/continue", buildJsonObject { put("cursor", cursor) }, "Couldn't list the folder")
        }
        out
    }

    override suspend fun stat(path: String): FileEntry? = io {
        val p = Paths.normalize(path)
        if (p == "/" && box(p).isEmpty()) return@io rootEntry()
        metadata(p)?.let { entry(p, it) }
    }

    override suspend fun createDirectory(parent: String, name: String): FileEntry = io {
        checkName(name)
        val path = Paths.join(Paths.normalize(parent), name)
        val made = rpc("files/create_folder_v2", buildJsonObject { put("path", box(path)); put("autorename", false) }, "Couldn't make $name")
        entry(path, made["metadata"]?.jsonObject ?: buildJsonObject { put(".tag", "folder"); put("name", name) })
    }

    override suspend fun createFile(parent: String, name: String): FileEntry = io {
        checkName(name)
        val path = Paths.join(Paths.normalize(parent), name)
        if (metadata(path) != null) throw FileSystemException("$name already exists")
        entry(path, upload(path, ByteArray(0).toRequestBody(OCTETS), mode = "add", what = "Couldn't make $name"))
    }

    private fun move(from: String, to: String, what: String): JsonObject =
        rpc("files/move_v2", buildJsonObject { put("from_path", box(from)); put("to_path", box(to)); put("autorename", false) }, what)

    override suspend fun rename(path: String, newName: String): FileEntry = io {
        checkName(newName)
        val p = Paths.normalize(path)
        if (p == "/") throw FileSystemException("Rename it on the Network screen")
        val target = Paths.join(Paths.parent(p) ?: "/", newName)
        // Only the letters' case changing is a rename Dropbox allows onto "itself".
        if (!target.equals(p, ignoreCase = true) && metadata(target) != null) throw FileSystemException("$newName already exists")
        val moved = move(p, target, "Couldn't rename ${Paths.name(p)}")
        entry(target, moved["metadata"]?.jsonObject ?: JsonObject(emptyMap()))
    }

    override suspend fun moveFast(source: String, targetPath: String): Boolean = io {
        val from = Paths.normalize(source)
        val to = Paths.normalize(targetPath)
        if (from == "/" || to == "/" || Paths.isInside(to, from)) return@io false
        if (metadata(to) != null) return@io false
        move(from, to, "Couldn't move ${Paths.name(from)}")
        true
    }

    override suspend fun delete(path: String): Unit = io {
        val p = Paths.normalize(path)
        if (p == "/") throw FileSystemException("Remove Dropbox on the Network screen")
        rpc("files/delete_v2", buildJsonObject { put("path", box(p)) }, "Couldn't delete ${Paths.name(p)}")
    }

    override fun openInput(path: String): InputStream = guarded {
        val p = Paths.normalize(path)
        val arg = buildJsonObject { put("path", box(p)) }
        val response = send({ it.url("$contentBase/2/files/download").header("Dropbox-API-Arg", headerJson(arg)).post(EMPTY) })
        if (!response.isSuccessful) response.use { throw refusal(it, "Couldn't read ${Paths.name(p)}") }
        val stream = response.body?.byteStream() ?: run {
            response.close()
            throw FileSystemException("Dropbox sent nothing for ${Paths.name(p)}")
        }
        object : FilterInputStream(stream) {
            override fun close() {
                runCatching { super.close() }
                response.close()
            }
        }
    }

    /** What is written is gathered first and sent when the stream is closed, so the old file stays until then. */
    override fun keepsOldUntilClosed(path: String): Boolean = true

    override fun openOutput(path: String): OutputStream = guarded {
        val p = Paths.normalize(path)
        if (p == "/") throw FileSystemException("That's the top of Dropbox")
        SpoolOutputStream { file -> guarded { put(p, file) } }
    }

    private fun upload(path: String, body: RequestBody, mode: String, what: String): JsonObject {
        val arg = buildJsonObject {
            put("path", box(path))
            put("mode", mode)
            put("autorename", false)
            put("mute", true)
        }
        return content("files/upload", arg, body, what)
    }

    private fun content(endpoint: String, arg: JsonObject, body: RequestBody, what: String): JsonObject =
        send({ it.url("$contentBase/2/$endpoint").header("Dropbox-API-Arg", headerJson(arg)).post(body) }, retry = false).use { response ->
            if (!response.isSuccessful) throw refusal(response, what)
            val text = response.body?.string().orEmpty()
            if (text.isBlank() || text == "null") JsonObject(emptyMap()) else Json.parseToJsonElement(text).jsonObject
        }

    /** Sends [file] to [path], replacing what is there: in one go when small, otherwise in parts. */
    private fun put(path: String, file: File) {
        val what = "Couldn't write ${Paths.name(path)}"
        val size = file.length()
        if (size <= CHUNK) {
            upload(path, file.readBytes().toRequestBody(OCTETS), mode = "overwrite", what = what)
            return
        }
        RandomAccessFile(file, "r").use { raf ->
            fun part(at: Long): ByteArray {
                val n = minOf(CHUNK.toLong(), size - at).toInt()
                val b = ByteArray(n)
                raf.seek(at)
                raf.readFully(b)
                return b
            }
            val first = part(0)
            val session = content("files/upload_session/start", buildJsonObject { put("close", false) }, first.toRequestBody(OCTETS), what).str("session_id")
                ?: throw FileSystemException("$what: Dropbox didn't start the upload")
            var at = first.size.toLong()
            while (size - at > CHUNK) {
                val b = part(at)
                val arg = buildJsonObject {
                    put("cursor", buildJsonObject { put("session_id", session); put("offset", at) })
                    put("close", false)
                }
                content("files/upload_session/append_v2", arg, b.toRequestBody(OCTETS), what)
                at += b.size
            }
            val last = part(at)
            val arg = buildJsonObject {
                put("cursor", buildJsonObject { put("session_id", session); put("offset", at) })
                put("commit", buildJsonObject { put("path", box(path)); put("mode", "overwrite"); put("autorename", false); put("mute", true) })
            }
            content("files/upload_session/finish", arg, last.toRequestBody(OCTETS), what)
        }
    }

    /** The e-mail address of the signed-in account, which also tests the connection. */
    suspend fun account(): String = io {
        rpc("users/get_current_account", null, "Couldn't reach Dropbox").str("email").orEmpty()
    }

    override fun explain(e: Exception): String = when (e) {
        is FileSystemException -> e.message ?: "Dropbox couldn't do that"
        else -> explainNetwork(config.copy(host = "api.dropboxapi.com", port = 443), e)
    }

    override fun close() {
        runCatching { http.dispatcher.executorService.shutdown() }
        runCatching { http.connectionPool.evictAll() }
    }

    companion object {
        /** Parts of a big upload; Dropbox takes up to 150 MB a part, and a part is held in memory. */
        internal var CHUNK = 8 * 1024 * 1024

        private val JSON = "application/json".toMediaType()
        private val OCTETS = "application/octet-stream".toMediaType()
        private val EMPTY = ByteArray(0).toRequestBody(null)

        /** JSON for an HTTP header: Dropbox wants characters past ASCII written as \u escapes there. */
        internal fun headerJson(o: JsonObject): String {
            val text = o.toString()
            val sb = StringBuilder(text.length)
            for (ch in text) {
                if (ch.code in 0x20..0x7e) sb.append(ch) else sb.append("\\u").append(String.format("%04x", ch.code))
            }
            return sb.toString()
        }
    }
}

/** The sign-in for Dropbox. [key] is the app key from Dropbox's App Console; Strata has no app secret. */
fun dropboxApp(key: String) = OAuthApp(
    service = "Dropbox",
    authorizeUrl = "https://www.dropbox.com/oauth2/authorize",
    tokenUrl = "https://api.dropboxapi.com/oauth2/token",
    clientId = key,
    scope = null,
    extra = mapOf("token_access_type" to "offline"),
)

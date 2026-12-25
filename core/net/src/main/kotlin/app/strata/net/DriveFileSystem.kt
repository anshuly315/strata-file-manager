package app.strata.net

import app.strata.vfs.FileEntry
import app.strata.vfs.FileSystemException
import app.strata.vfs.Paths
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSink
import okio.Pipe
import okio.buffer
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Google Drive through the Drive REST API, version 3. Drive knows files by id and lets one folder
 * hold several files of the same name, so a path is found by walking its folders by name, taking the first
 * match; ids already found are remembered.
 *
 * [NetConfig.share] picks what is at the top: empty is My Drive, a shared (team) drive's id is that drive, and
 * [WITH_ME] is what others shared with the account.
 *
 * [token] gives a current access token for the account in [NetConfig.user]; the app gets it from Google's sign-in.
 * When Drive turns a token down, [onRejected] hears of it, so a fresh one is fetched, and the call is tried once more.
 * Deleting puts things in Drive's own bin. Google Docs, Sheets and Slides are read as Word, Excel and PowerPoint files.
 */
class DriveFileSystem(
    config: NetConfig,
    private val token: () -> String,
    private val onRejected: (String) -> Unit = {},
    api: String = "https://www.googleapis.com",
) : RemoteFileSystem(config) {
    private val apiBase = api.trimEnd('/')
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private class Item(val id: String, val name: String, val mime: String, val size: Long, val time: Long) {
        val isFolder: Boolean get() = mime == FOLDER
    }

    /** Ids (and kinds) by path inside the drive. */
    private val known = HashMap<String, Item>().apply { put("/", Item(config.share.ifEmpty { ROOT }, "", FOLDER, 0, 0)) }

    private fun remembered(path: String): Item? = synchronized(known) { known[path] }

    private fun remember(path: String, item: Item) {
        synchronized(known) { known[path] = item }
    }

    private fun forget(path: String) {
        synchronized(known) { known.keys.removeAll { it != "/" && Paths.isInside(it, path) } }
    }

    // ---- HTTP ----

    private fun url(path: String, vararg query: Pair<String, String>): HttpUrl =
        "$apiBase$path".toHttpUrl().newBuilder().apply {
            for ((k, v) in query) addQueryParameter(k, v)
            // Without this Drive says that anything in a shared drive doesn't exist.
            if ("/files" in path) addQueryParameter("supportsAllDrives", "true")
        }.build()

    /** The shared drive this connection shows, or null for My Drive and "Shared with me". */
    private val team: String? = config.share.takeIf { it.isNotEmpty() && it != WITH_ME }

    /** Sends a request with the account's token; once more with a fresh token if Drive turned the first one down. */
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

    private fun refusal(response: Response, what: String): FileSystemException {
        val reason = runCatching {
            Json.parseToJsonElement(response.body?.string().orEmpty()).jsonObject["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
        }.getOrNull()
        val text = when (response.code) {
            401 -> "Google Drive didn't accept the sign-in. Sign in again on the Network screen."
            403 -> reason ?: "Google Drive said no"
            404 -> "That isn't on Google Drive any more"
            429 -> "Google Drive is busy; try again in a moment"
            else -> reason ?: "Google Drive answered ${response.code}"
        }
        return FileSystemException("$what: $text")
    }

    private fun json(build: (Request.Builder) -> Request.Builder, what: String): JsonObject =
        send(build).use { response ->
            if (!response.isSuccessful) throw refusal(response, what)
            Json.parseToJsonElement(response.body?.string().orEmpty()).jsonObject
        }

    private fun JsonObject.toItem(): Item = Item(
        id = str("id") ?: throw FileSystemException("Google Drive sent an item without an id"),
        name = str("name") ?: "",
        mime = str("mimeType") ?: "",
        size = str("size")?.toLongOrNull() ?: 0,
        time = str("modifiedTime")?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() } ?: 0,
    )

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

    private fun entry(path: String, item: Item) = FileEntry(
        path = path,
        name = item.name,
        isDirectory = item.isFolder,
        size = if (item.isFolder) 0 else item.size,
        lastModified = item.time,
        isHidden = item.name.startsWith("."),
    )

    // ---- Finding things ----

    /** Every item directly in folder [id], or only those named [name]. */
    private fun children(id: String, name: String? = null): List<Item> {
        val q = buildString {
            if (id == WITH_ME) append("sharedWithMe = true") else append("'").append(quote(id)).append("' in parents")
            append(" and trashed = false")
            if (name != null) append(" and name = '").append(quote(name)).append("'")
        }
        val items = ArrayList<Item>()
        var page: String? = null
        do {
            val query = mutableListOf("q" to q, "fields" to "nextPageToken,files($FIELDS)", "pageSize" to "1000", "orderBy" to "folder,name")
            query += "includeItemsFromAllDrives" to "true"
            team?.let { query += "corpora" to "drive"; query += "driveId" to it }
            page?.let { query += "pageToken" to it }
            val answer = json({ it.url(url("/drive/v3/files", *query.toTypedArray())) }, "Couldn't list the folder")
            answer["files"]?.jsonArray?.forEach { items += it.jsonObject.toItem() }
            page = answer.str("nextPageToken")
        } while (page != null)
        return items
    }

    private fun find(path: String): Item? {
        val p = Paths.normalize(path)
        remembered(p)?.let { return it }
        val parent = Paths.parent(p) ?: return null
        val folder = find(parent)?.takeIf { it.isFolder } ?: return null
        val match = children(folder.id, Paths.name(p)).firstOrNull() ?: return null
        remember(p, match)
        return match
    }

    private fun need(path: String): Item = find(path) ?: throw FileSystemException("${Paths.name(path)} isn't on Google Drive any more")

    private fun fetch(id: String): Item? = send({ it.url(url("/drive/v3/files/$id", "fields" to "$FIELDS,trashed")) }).use { response ->
        if (response.code == 404) return null
        if (!response.isSuccessful) throw refusal(response, "Couldn't look it up")
        val o = Json.parseToJsonElement(response.body?.string().orEmpty()).jsonObject
        if (o.str("trashed") == "true") null else o.toItem()
    }

    // ---- FileSystem ----

    override suspend fun space(path: String): app.strata.vfs.StorageSpace? = io {
        // The account's own room says nothing about a shared drive.
        if (config.share.isNotEmpty()) return@io null
        val quota = json({ it.url(url("/drive/v3/about", "fields" to "storageQuota")) }, "Couldn't ask Google Drive how full it is")["storageQuota"] as? JsonObject
            ?: return@io null
        val used = quota.str("usage")?.toLongOrNull() ?: return@io null
        // No limit means an unlimited (or organisation-pooled) account.
        app.strata.vfs.StorageSpace(used, quota.str("limit")?.toLongOrNull())
    }

    /** Drive's own preview, sized by changing the "=s220" at the end of its address. */
    override suspend fun thumbnail(path: String, px: Int): ByteArray? = io {
        val item = find(Paths.normalize(path))?.takeIf { !it.isFolder } ?: return@io null
        val link = json({ it.url(url("/drive/v3/files/${item.id}", "fields" to "thumbnailLink")) }, "Couldn't get a preview").str("thumbnailLink")
            ?: return@io null
        val sized = link.replace(Regex("=s\\d+$"), "=s$px")
        // The address works for a while on its own; if not, with the account's permission.
        val plain = http.newCall(Request.Builder().url(sized).build()).execute()
        val response = if (plain.isSuccessful) plain else { plain.close(); send({ it.url(sized) }) }
        response.use { if (it.isSuccessful) it.body?.bytes() else null }
    }

    override fun sharesLinks(path: String): Boolean = Paths.normalize(path) != "/"

    /** Lets anyone with the link see it (as Drive's own "Anyone with the link" does), and gives that link. */
    override suspend fun shareLink(path: String): app.strata.vfs.ShareLink? = io {
        val item = need(Paths.normalize(path))
        val body = buildJsonObject { put("role", "reader"); put("type", "anyone") }
        json({ it.url(url("/drive/v3/files/${item.id}/permissions")).post(body.toString().toRequestBody(JSON)) }, "Couldn't share ${item.name}")
        val link = json({ it.url(url("/drive/v3/files/${item.id}", "fields" to "webViewLink")) }, "Couldn't get the link to ${item.name}").str("webViewLink")
            ?: throw FileSystemException("Google Drive gave no link for ${item.name}")
        app.strata.vfs.ShareLink(link)
    }

    override suspend fun list(path: String): List<FileEntry> = io {
        val p = Paths.normalize(path)
        val folder = need(p)
        if (!folder.isFolder) throw FileSystemException("${folder.name} isn't a folder")
        children(folder.id).map { item ->
            val child = Paths.join(p, item.name)
            // With two of a name, the first one listed is the one a path leads to.
            if (synchronized(known) { known[child]?.id } == null) remember(child, item)
            entry(child, item)
        }.distinctBy { it.path }
    }

    override suspend fun stat(path: String): FileEntry? = io {
        val p = Paths.normalize(path)
        if (p == "/") return@io rootEntry()
        val have = find(p) ?: return@io null
        // A remembered item may have changed or gone since; ask Drive about it afresh.
        val now = fetch(have.id)
        if (now == null || now.name != have.name) {
            forget(p)
            find(p)?.let { entry(p, it) }
        } else {
            remember(p, now)
            entry(p, now)
        }
    }

    private fun create(parent: String, name: String, folder: Boolean): FileEntry {
        checkName(name)
        val p = Paths.normalize(parent)
        val into = need(p)
        if (into.id == WITH_ME) throw FileSystemException("Things can't be put beside what others shared with you; open one of those folders first")
        if (children(into.id, name).isNotEmpty()) throw FileSystemException("$name already exists")
        val body = buildJsonObject {
            put("name", name)
            if (folder) put("mimeType", FOLDER)
            putJsonArray("parents") { add(JsonPrimitive(into.id)) }
        }
        val made = json({ it.url(url("/drive/v3/files", "fields" to FIELDS)).post(body.toString().toRequestBody(JSON)) }, "Couldn't make $name").toItem()
        val path = Paths.join(p, made.name)
        remember(path, made)
        return entry(path, made)
    }

    override suspend fun createDirectory(parent: String, name: String): FileEntry = io { create(parent, name, folder = true) }

    override suspend fun createFile(parent: String, name: String): FileEntry = io { create(parent, name, folder = false) }

    private fun patch(id: String, body: JsonObject, what: String, vararg query: Pair<String, String>): Item =
        json({ it.url(url("/drive/v3/files/$id", "fields" to FIELDS, *query)).patch(body.toString().toRequestBody(JSON)) }, what).toItem()

    override suspend fun rename(path: String, newName: String): FileEntry = io {
        checkName(newName)
        val p = Paths.normalize(path)
        if (p == "/") throw FileSystemException("Rename it on the Network screen")
        val target = Paths.join(Paths.parent(p) ?: "/", newName)
        if (find(target) != null) throw FileSystemException("$newName already exists")
        val item = patch(need(p).id, buildJsonObject { put("name", newName) }, "Couldn't rename ${Paths.name(p)}")
        forget(p)
        remember(target, item)
        entry(target, item)
    }

    override suspend fun moveFast(source: String, targetPath: String): Boolean = io {
        val from = Paths.normalize(source)
        val to = Paths.normalize(targetPath)
        if (from == "/" || to == "/" || Paths.isInside(to, from)) return@io false
        val oldParent = need(Paths.parent(from) ?: "/")
        val newParent = find(Paths.parent(to) ?: "/")?.takeIf { it.isFolder } ?: return@io false
        // What others shared has its place in their Drive, not here, so it is copied rather than moved.
        if (oldParent.id == WITH_ME || newParent.id == WITH_ME) return@io false
        if (find(to) != null) return@io false
        val item = patch(
            need(from).id,
            buildJsonObject { put("name", Paths.name(to)) },
            "Couldn't move ${Paths.name(from)}",
            "addParents" to newParent.id,
            "removeParents" to oldParent.id,
        )
        forget(from)
        remember(to, item)
        true
    }

    override suspend fun delete(path: String): Unit = io {
        val p = Paths.normalize(path)
        if (p == "/") throw FileSystemException("Remove Google Drive on the Network screen")
        // Into Drive's own bin, where it can be got back for 30 days.
        patch(need(p).id, buildJsonObject { put("trashed", true) }, "Couldn't delete ${Paths.name(p)}")
        forget(p)
    }

    override suspend fun setLastModified(path: String, time: Long) {
        io {
            val p = Paths.normalize(path)
            if (p != "/" && time > 0) {
                val item = patch(need(p).id, buildJsonObject { put("modifiedTime", Instant.ofEpochMilli(time).toString()) }, "Couldn't set the time")
                remember(p, item)
            }
        }
    }

    override fun openInput(path: String): InputStream = guarded {
        val item = need(path)
        if (item.isFolder) throw FileSystemException("${item.name} is a folder")
        val target = EXPORTS[item.mime]?.let { url("/drive/v3/files/${item.id}/export", "mimeType" to it) }
            ?: if (item.mime.startsWith(GOOGLE)) throw FileSystemException("${item.name} is a Google file that can't be downloaded")
            else url("/drive/v3/files/${item.id}", "alt" to "media")
        val response = send({ it.url(target) })
        if (!response.isSuccessful) {
            response.use { throw refusal(it, "Couldn't read ${item.name}") }
        }
        val stream = response.body?.byteStream() ?: run {
            response.close()
            throw FileSystemException("Google Drive sent nothing for ${item.name}")
        }
        object : FilterInputStream(stream) {
            override fun close() {
                runCatching { super.close() }
                response.close()
            }
        }
    }

    /** Drive changes a file only once a whole upload has arrived; one that is cut off is thrown away there. */
    override fun keepsOldUntilClosed(path: String): Boolean = true

    override fun openOutput(path: String): OutputStream = guarded {
        val p = Paths.normalize(path)
        val before = find(p)
        val item = before ?: create(Paths.parent(p) ?: "/", Paths.name(p), folder = false).let { need(it.path) }
        if (item.isFolder) throw FileSystemException("${item.name} is a folder")
        if (item.mime.startsWith(GOOGLE)) throw FileSystemException("${item.name} is a Google file; it can only be changed in Google's apps")
        // The bytes go to Drive as they are written: a pipe feeds the upload running on its own thread.
        val pipe = Pipe(512 * 1024L)
        val body = object : RequestBody() {
            override fun contentType() = null
            override fun isOneShot() = true
            override fun writeTo(sink: BufferedSink) {
                sink.writeAll(pipe.source)
            }
        }
        var failure: Exception? = null
        val sender = thread(name = "drive-upload", isDaemon = true) {
            try {
                // A stream can't be sent twice, so no second try with a fresh token here.
                send({ it.url(url("/upload/drive/v3/files/${item.id}", "uploadType" to "media", "fields" to FIELDS)).patch(body) }, retry = false).use { response ->
                    if (!response.isSuccessful) throw refusal(response, "Couldn't write ${item.name}")
                    val saved = Json.parseToJsonElement(response.body?.string().orEmpty()).jsonObject.toItem()
                    remember(p, saved)
                }
            } catch (e: Exception) {
                failure = e
                pipe.cancel()
            }
        }
        val sink = pipe.sink.buffer()
        // The name had to be there before the upload; if nothing comes of it, it goes again.
        fun undo() { if (before == null) runCatching { patch(item.id, buildJsonObject { put("trashed", true) }, "Couldn't delete ${item.name}"); forget(p) } }
        object : OutputStream(), app.strata.vfs.Abandonable {
            private var done = false

            override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

            override fun write(b: ByteArray, off: Int, len: Int) {
                try {
                    sink.write(b, off, len)
                    sink.emitCompleteSegments()
                } catch (e: IOException) {
                    throw fail(e)
                }
            }

            override fun close() {
                if (done) return
                done = true
                val closeError = runCatching { sink.close() }.exceptionOrNull()
                sender.join()
                val problem = failure ?: closeError as? Exception ?: return
                undo()
                throw fail(problem)
            }

            override fun abandon() {
                if (done) return
                done = true
                // Breaks the upload off instead of ending it, so Drive doesn't take half a file for the whole.
                pipe.cancel()
                sender.join()
                undo()
            }

            private fun fail(e: Exception): Exception {
                val real = failure ?: e
                return real as? FileSystemException ?: FileSystemException(explain(real), real)
            }
        }
    }

    /** The e-mail address of the signed-in account, which also tests the connection. */
    suspend fun account(): String = io {
        json({ it.url(url("/drive/v3/about", "fields" to "user(emailAddress)")) }, "Couldn't reach Google Drive")["user"]
            ?.jsonObject?.str("emailAddress").orEmpty()
    }

    /** The shared (team) drives this account can open: id and name. */
    suspend fun sharedDrives(): List<Pair<String, String>> = io {
        val found = ArrayList<Pair<String, String>>()
        var page: String? = null
        do {
            val query = mutableListOf("pageSize" to "100", "fields" to "nextPageToken,drives(id,name)")
            page?.let { query += "pageToken" to it }
            val answer = json({ it.url(url("/drive/v3/drives", *query.toTypedArray())) }, "Couldn't list the shared drives")
            answer["drives"]?.jsonArray?.forEach { d -> d.jsonObject.let { o -> o.str("id")?.let { id -> found += id to (o.str("name") ?: id) } } }
            page = answer.str("nextPageToken")
        } while (page != null)
        found
    }

    override fun explain(e: Exception): String = when (e) {
        is FileSystemException -> e.message ?: "Google Drive couldn't do that"
        else -> explainNetwork(config.copy(host = "www.googleapis.com", port = 443), e)
    }

    override fun close() {
        runCatching { http.dispatcher.executorService.shutdown() }
        runCatching { http.connectionPool.evictAll() }
    }

    companion object {
        const val ROOT = "root"
        /** [NetConfig.share] for "Shared with me". */
        const val WITH_ME = "shared-with-me"
        const val FOLDER = "application/vnd.google-apps.folder"
        private const val GOOGLE = "application/vnd.google-apps."
        private const val FIELDS = "id,name,mimeType,size,modifiedTime"
        private val JSON = "application/json; charset=utf-8".toMediaType()

        /** What Google's own kinds of file are read as. */
        private val EXPORTS = mapOf(
            "application/vnd.google-apps.document" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.google-apps.spreadsheet" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/vnd.google-apps.presentation" to "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "application/vnd.google-apps.drawing" to "image/png",
        )

        /** A name or id inside a Drive search, with its quotes and backslashes escaped. */
        internal fun quote(text: String): String = text.replace("\\", "\\\\").replace("'", "\\'")
    }
}

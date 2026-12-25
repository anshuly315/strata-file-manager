package app.strata.net

import app.strata.net.OAuthApp.Companion.str
import app.strata.vfs.FileEntry
import app.strata.vfs.FileSystemException
import app.strata.vfs.Paths
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.URLEncoder
import java.time.Instant
import java.util.concurrent.TimeUnit

/**
 * OneDrive through Microsoft Graph. OneDrive finds items by path ("root:/a/b:"), so paths go straight through.
 * Deleting puts things in OneDrive's recycle bin. Big files go up in parts through an upload session.
 */
class OneDriveFileSystem(
    config: NetConfig,
    private val token: () -> String,
    private val onRejected: (String) -> Unit = {},
    api: String = "https://graph.microsoft.com/v1.0",
) : RemoteFileSystem(config) {
    private val apiBase = api.trimEnd('/')
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()

    /** For downloads: Graph answers with a redirect to a download address, which is fetched without the token. */
    private val noRedirects: OkHttpClient = http.newBuilder().followRedirects(false).followSslRedirects(false).build()

    /** Graph's address for the item at [path]: "…/root" or "…/root:/a/b:". */
    private fun item(path: String): String {
        val p = remote(path)
        if (p == "/") return "$apiBase/me/drive/root"
        val encoded = p.split('/').filter { it.isNotEmpty() }.joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
        return "$apiBase/me/drive/root:/$encoded:"
    }

    /** An address below an item, e.g. "children" or "content". */
    private fun under(path: String, what: String): String = item(path) + "/" + what

    private fun send(build: (Request.Builder) -> Request.Builder, retry: Boolean = true, client: OkHttpClient = http): Response {
        val bearer = token()
        val response = client.newCall(build(Request.Builder()).header("Authorization", "Bearer $bearer").build()).execute()
        if (response.code == 401 && retry) {
            response.close()
            onRejected(bearer)
            return send(build, retry = false, client = client)
        }
        return response
    }

    private fun refusal(response: Response, what: String): FileSystemException {
        val error = runCatching {
            Json.parseToJsonElement(response.body?.string().orEmpty()).jsonObject["error"]?.jsonObject
        }.getOrNull()
        val code = error?.str("code").orEmpty()
        val reason = when {
            response.code == 401 -> "OneDrive didn't accept the sign-in. Remove OneDrive on the Network screen and add it again."
            response.code == 404 || code == "itemNotFound" -> "it isn't on OneDrive any more"
            response.code == 409 || code == "nameAlreadyExists" -> "something with that name is already there"
            response.code == 429 || response.code == 503 -> "OneDrive is busy; try again in a moment"
            response.code == 507 || code == "quotaLimitReached" -> "your OneDrive is full"
            else -> error?.str("message") ?: "OneDrive answered ${response.code}"
        }
        return FileSystemException("$what: $reason")
    }

    private fun json(build: (Request.Builder) -> Request.Builder, what: String): JsonObject =
        send(build).use { response ->
            if (!response.isSuccessful) throw refusal(response, what)
            val text = response.body?.string().orEmpty()
            if (text.isBlank()) JsonObject(emptyMap()) else Json.parseToJsonElement(text).jsonObject
        }

    private fun entry(path: String, o: JsonObject): FileEntry {
        val folder = o["folder"] != null || o["package"] != null
        val name = o.str("name") ?: Paths.name(path)
        val time = (o["fileSystemInfo"] as? JsonObject)?.str("lastModifiedDateTime") ?: o.str("lastModifiedDateTime")
        return FileEntry(
            path = path,
            name = name,
            isDirectory = folder,
            size = if (folder) 0 else o.str("size")?.toLongOrNull() ?: 0,
            lastModified = time?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() } ?: 0,
            isHidden = name.startsWith("."),
        )
    }

    private fun lookup(path: String): JsonObject? = send({ it.url(item(path).toHttpUrl().newBuilder().addQueryParameter("\$select", SELECT).build()) }).use { response ->
        if (response.code == 404) return null
        if (!response.isSuccessful) throw refusal(response, "Couldn't look up ${Paths.name(path)}")
        Json.parseToJsonElement(response.body?.string().orEmpty()).jsonObject
    }

    override suspend fun space(path: String): app.strata.vfs.StorageSpace? = io {
        val quota = json({ it.url("$apiBase/me/drive?\$select=quota") }, "Couldn't ask OneDrive how full it is")["quota"] as? kotlinx.serialization.json.JsonObject
            ?: return@io null
        val used = (quota["used"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toLongOrNull() ?: return@io null
        app.strata.vfs.StorageSpace(used, (quota["total"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toLongOrNull())
    }

    /** OneDrive's own preview: photos, videos and documents. */
    override suspend fun thumbnail(path: String, px: Int): ByteArray? = io {
        val size = if (px <= 176) "medium" else "large"
        var response = send({ it.url(under(Paths.normalize(path), "thumbnails/0/$size/content")) }, client = noRedirects)
        val location = response.header("Location")
        if (response.isRedirect && location != null) {
            response.close()
            // As with downloads, the address carries its own permission.
            response = http.newCall(Request.Builder().url(response.request.url.resolve(location) ?: location.toHttpUrl()).build()).execute()
        }
        response.use { if (it.isSuccessful) it.body?.bytes() else null }
    }

    override fun sharesLinks(path: String): Boolean = Paths.normalize(path) != "/"

    /** A view-only link anyone can open; OneDrive gives back the same one when it already exists. */
    override suspend fun shareLink(path: String): app.strata.vfs.ShareLink? = io {
        val body = buildJsonObject { put("type", "view"); put("scope", "anonymous") }
        val answer = json({ it.url(under(path, "createLink")).post(body.toString().toRequestBody(JSON)) }, "Couldn't share ${Paths.name(path)}")
        val url = (answer["link"] as? kotlinx.serialization.json.JsonObject)?.let { (it["webUrl"] as? kotlinx.serialization.json.JsonPrimitive)?.content }
            ?: throw FileSystemException("OneDrive gave no link for ${Paths.name(path)}")
        app.strata.vfs.ShareLink(url)
    }

    override suspend fun list(path: String): List<FileEntry> = io {
        val p = Paths.normalize(path)
        val out = ArrayList<FileEntry>()
        var next: String? = under(p, "children").toHttpUrl().newBuilder()
            .addQueryParameter("\$top", "1000").addQueryParameter("\$select", SELECT).build().toString()
        while (next != null) {
            val page = json({ it.url(next!!) }, "Couldn't list the folder")
            page["value"]?.jsonArray?.forEach { e ->
                val o = e.jsonObject
                val name = o.str("name") ?: return@forEach
                out += entry(Paths.join(p, name), o)
            }
            next = page.str("@odata.nextLink")
        }
        out
    }

    override suspend fun stat(path: String): FileEntry? = io {
        val p = Paths.normalize(path)
        if (p == "/") return@io rootEntry()
        lookup(p)?.let { entry(p, it) }
    }

    override suspend fun createDirectory(parent: String, name: String): FileEntry = io {
        checkName(name)
        val p = Paths.normalize(parent)
        val body = buildJsonObject {
            put("name", name)
            putJsonObject("folder") {}
            put("@microsoft.graph.conflictBehavior", "fail")
        }
        val made = json({ it.url(under(p, "children")).post(body.toString().toRequestBody(JSON)) }, "Couldn't make $name")
        entry(Paths.join(p, name), made)
    }

    override suspend fun createFile(parent: String, name: String): FileEntry = io {
        checkName(name)
        val path = Paths.join(Paths.normalize(parent), name)
        val url = under(path, "content").toHttpUrl().newBuilder().addQueryParameter("@microsoft.graph.conflictBehavior", "fail").build()
        entry(path, json({ it.url(url).put(ByteArray(0).toRequestBody(OCTETS)) }, "Couldn't make $name"))
    }

    private fun patch(path: String, body: JsonObject, what: String): JsonObject =
        json({ it.url(item(path)).patch(body.toString().toRequestBody(JSON)) }, what)

    override suspend fun rename(path: String, newName: String): FileEntry = io {
        checkName(newName)
        val p = Paths.normalize(path)
        if (p == "/") throw FileSystemException("Rename it on the Network screen")
        val target = Paths.join(Paths.parent(p) ?: "/", newName)
        if (!target.equals(p, ignoreCase = true) && lookup(target) != null) throw FileSystemException("$newName already exists")
        entry(target, patch(p, buildJsonObject { put("name", newName) }, "Couldn't rename ${Paths.name(p)}"))
    }

    override suspend fun moveFast(source: String, targetPath: String): Boolean = io {
        val from = Paths.normalize(source)
        val to = Paths.normalize(targetPath)
        if (from == "/" || to == "/" || Paths.isInside(to, from)) return@io false
        if (lookup(to) != null) return@io false
        val parentId = lookup(Paths.parent(to) ?: "/")?.str("id") ?: return@io false
        patch(
            from,
            buildJsonObject {
                put("name", Paths.name(to))
                putJsonObject("parentReference") { put("id", parentId) }
            },
            "Couldn't move ${Paths.name(from)}",
        )
        true
    }

    override suspend fun delete(path: String): Unit = io {
        val p = Paths.normalize(path)
        if (p == "/") throw FileSystemException("Remove OneDrive on the Network screen")
        send({ it.url(item(p)).delete() }).use { response ->
            if (!response.isSuccessful && response.code != 404) throw refusal(response, "Couldn't delete ${Paths.name(p)}")
        }
    }

    override suspend fun setLastModified(path: String, time: Long) {
        io {
            val p = Paths.normalize(path)
            if (p != "/" && time > 0) {
                patch(p, buildJsonObject { putJsonObject("fileSystemInfo") { put("lastModifiedDateTime", Instant.ofEpochMilli(time).toString()) } }, "Couldn't set the time")
            }
        }
    }

    override fun openInput(path: String): InputStream = guarded {
        val p = Paths.normalize(path)
        var response = send({ it.url(under(p, "content")) }, client = noRedirects)
        val location = response.header("Location")
        if (response.isRedirect && location != null) {
            response.close()
            // The download address carries its own permission; the account's token must not go with it.
            response = http.newCall(Request.Builder().url(response.request.url.resolve(location) ?: location.toHttpUrl()).build()).execute()
        }
        if (!response.isSuccessful) response.use { throw refusal(it, "Couldn't read ${Paths.name(p)}") }
        val stream = response.body?.byteStream() ?: run {
            response.close()
            throw FileSystemException("OneDrive sent nothing for ${Paths.name(p)}")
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
        if (p == "/") throw FileSystemException("That's the top of OneDrive")
        SpoolOutputStream { file -> guarded { put(p, file) } }
    }

    /** Sends [file] to [path], replacing what is there: in one go when small, otherwise through an upload session. */
    private fun put(path: String, file: File) {
        val what = "Couldn't write ${Paths.name(path)}"
        val size = file.length()
        if (size <= SIMPLE_LIMIT) {
            json({ it.url(under(path, "content")).put(file.readBytes().toRequestBody(OCTETS)) }, what)
            return
        }
        val session = json(
            {
                it.url(under(path, "createUploadSession"))
                    .post(buildJsonObject { putJsonObject("item") { put("@microsoft.graph.conflictBehavior", "replace") } }.toString().toRequestBody(JSON))
            },
            what,
        )
        val target = session.str("uploadUrl") ?: throw FileSystemException("$what: OneDrive didn't start the upload")
        RandomAccessFile(file, "r").use { raf ->
            var at = 0L
            while (at < size) {
                val n = minOf(CHUNK.toLong(), size - at).toInt()
                val b = ByteArray(n)
                raf.seek(at)
                raf.readFully(b)
                // The upload address carries its own permission; the account's token must not go with it.
                val request = Request.Builder().url(target)
                    .header("Content-Range", "bytes $at-${at + n - 1}/$size")
                    .put(b.toRequestBody(OCTETS))
                    .build()
                http.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw refusal(response, what)
                }
                at += n
            }
        }
    }

    /** The account's sign-in name (usually its e-mail address), which also tests the connection. */
    suspend fun account(): String = io {
        val me = json({ it.url("$apiBase/me") }, "Couldn't reach OneDrive")
        me.str("userPrincipalName") ?: me.str("mail") ?: me.str("displayName") ?: ""
    }

    override fun explain(e: Exception): String = when (e) {
        is FileSystemException -> e.message ?: "OneDrive couldn't do that"
        else -> explainNetwork(config.copy(host = "graph.microsoft.com", port = 443), e)
    }

    override fun close() {
        runCatching { http.dispatcher.executorService.shutdown() }
        runCatching { http.connectionPool.evictAll() }
    }

    companion object {
        private const val SELECT = "id,name,size,lastModifiedDateTime,fileSystemInfo,folder,file,package"

        /** Up to this size a file goes up in one request. */
        internal var SIMPLE_LIMIT = 4L * 1024 * 1024

        /** Parts of a big upload: Graph wants multiples of 320 KiB. */
        internal var CHUNK = 32 * 320 * 1024

        private val JSON = "application/json".toMediaType()
        private val OCTETS = "application/octet-stream".toMediaType()
    }
}

/** The sign-in for OneDrive (personal and work accounts). [clientId] is the app's id from Microsoft Entra. */
fun oneDriveApp(clientId: String) = OAuthApp(
    service = "OneDrive",
    authorizeUrl = "https://login.microsoftonline.com/common/oauth2/v2.0/authorize",
    tokenUrl = "https://login.microsoftonline.com/common/oauth2/v2.0/token",
    clientId = clientId,
    scope = "Files.ReadWrite.All User.Read offline_access",
    scopeOnRefresh = true,
)

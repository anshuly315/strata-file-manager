package app.strata.net

import app.strata.vfs.FileEntry
import app.strata.vfs.FileSystemException
import app.strata.vfs.Paths
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.w3c.dom.Element
import java.io.File
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.time.Instant
import java.util.concurrent.TimeUnit
import javax.xml.parsers.DocumentBuilderFactory

/**
 * S3-compatible object storage: AWS S3, Backblaze B2, Cloudflare R2, Wasabi, MinIO and the like.
 * Folders are key prefixes ending in "/", as every S3 browser shows them; an empty folder is kept as a
 * zero-byte "name/" object. With no bucket set, the top level lists the account's buckets.
 */
class S3FileSystem(config: NetConfig, private val clock: () -> Instant = Instant::now) : RemoteFileSystem(config) {
    private val wait = if (config.timeoutSeconds > 0) config.timeoutSeconds.toLong() else 30L
    private val http = OkHttpClient.Builder()
        .connectTimeout(minOf(wait, 15L), TimeUnit.SECONDS)
        .readTimeout(wait, TimeUnit.SECONDS)
        .writeTimeout(wait, TimeUnit.SECONDS)
        .build()
    private val region = config.domain.trim().ifEmpty { "us-east-1" }
    private val fixedBucket = config.share.trim().trim('/')
    private val endpoint = config.host.trim().removePrefix("https://").removePrefix("http://").trimEnd('/')

    /** Where a path is: the bucket (null at the top when no bucket is set) and the key inside it ("" for the bucket's top). */
    private class Spot(val bucket: String?, val key: String)

    private fun spot(path: String): Spot {
        val r = remote(path).trim('/')
        if (fixedBucket.isNotEmpty()) return Spot(fixedBucket, r)
        if (r.isEmpty()) return Spot(null, "")
        return Spot(r.substringBefore('/'), r.substringAfter('/', ""))
    }

    // ---- Requests ----

    private fun send(
        method: String,
        bucket: String?,
        key: String,
        query: List<Pair<String, String>> = emptyList(),
        body: RequestBody? = null,
        payloadHash: String = S3Sign.EMPTY_SHA256,
        extra: Map<String, String> = emptyMap(),
    ): Response {
        val virtual = config.virtualHost && bucket != null
        val host = if (virtual) "$bucket.$endpoint" else endpoint
        val segments = buildList {
            if (bucket != null && !virtual) add(S3Sign.encode(bucket))
            if (key.isNotEmpty()) addAll(key.split('/').map { S3Sign.encode(it) })
        }
        val encodedPath = "/" + segments.joinToString("/")
        val canonicalQuery = S3Sign.canonicalQuery(query)
        val (hostName, port) = host.substringBefore(':') to (host.substringAfter(':', "").toIntOrNull() ?: config.port.takeIf { it > 0 })
        val url = HttpUrl.Builder()
            .scheme(if (config.secure) "https" else "http")
            .host(hostName)
            .apply { if (port != null) port(port) }
            .encodedPath(encodedPath)
            .apply { if (canonicalQuery.isNotEmpty()) encodedQuery(canonicalQuery) }
            .build()
        val hostHeader = if (port != null && port != (if (config.secure) 443 else 80)) "$hostName:$port" else hostName
        val amzDate = S3Sign.stamp(clock())
        val signedHeaders = linkedMapOf("host" to hostHeader, "x-amz-content-sha256" to payloadHash, "x-amz-date" to amzDate)
        signedHeaders.putAll(extra.mapKeys { it.key.lowercase() })
        val auth = S3Sign.authorization(method, url.encodedPath, canonicalQuery, signedHeaders, payloadHash, config.user.trim(), config.password, region, amzDate)
        val builder = Request.Builder().url(url).method(method, body ?: if (method == "PUT" || method == "POST") ByteArray(0).toRequestBody() else null)
        for ((name, value) in signedHeaders) if (name != "host") builder.header(name, value)
        builder.header("Authorization", auth)
        return http.newCall(builder.build()).execute()
    }

    /** A plain sentence for an S3 error answer. */
    private fun refusal(response: Response, what: String): FileSystemException {
        val text = runCatching { response.body?.string().orEmpty() }.getOrDefault("")
        val code = Regex("<Code>([^<]*)</Code>").find(text)?.groupValues?.get(1).orEmpty()
        val message = Regex("<Message>([^<]*)</Message>").find(text)?.groupValues?.get(1).orEmpty()
        val plain = when (code) {
            "InvalidAccessKeyId" -> "The access key isn't known to ${config.host}"
            "SignatureDoesNotMatch" -> "The secret key doesn't match the access key (or the region is wrong)"
            "AccessDenied" -> "These keys aren't allowed to do that"
            "NoSuchBucket" -> "There is no bucket by that name"
            "NoSuchKey" -> "That file isn't there any more"
            "AuthorizationHeaderMalformed" -> "The region is wrong for this bucket${message.substringAfter("expecting '", "").substringBefore("'").takeIf { it.isNotEmpty() }?.let { ": it should be $it" } ?: ""}"
            "PermanentRedirect" -> "This bucket lives at another address: turn on \"bucket in the address\" or check the region"
            "RequestTimeTooSkewed" -> "The phone's clock is too far off for the server"
            "" -> when (response.code) {
                403 -> "These keys aren't allowed to do that"
                404 -> "That isn't there any more"
                else -> "${config.host} answered ${response.code}"
            }
            else -> message.ifEmpty { code }
        }
        return FileSystemException("$what: $plain")
    }

    private fun <T> call(
        method: String, bucket: String?, key: String, what: String,
        query: List<Pair<String, String>> = emptyList(), body: RequestBody? = null,
        payloadHash: String = S3Sign.EMPTY_SHA256, extra: Map<String, String> = emptyMap(),
        ok: (Int) -> Boolean = { it in 200..299 }, use: (Response) -> T,
    ): T = guarded {
        send(method, bucket, key, query, body, payloadHash, extra).use { response ->
            if (!ok(response.code)) throw refusal(response, what)
            use(response)
        }
    }

    private fun xml(response: Response): org.w3c.dom.Document {
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = true
        runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        return factory.newDocumentBuilder().parse(response.body!!.byteStream())
    }

    private fun Element.child(local: String): String? = getElementsByTagNameNS("*", local).item(0)?.textContent

    private fun time(text: String?): Long = text?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() } ?: 0

    // ---- Listing ----

    private class Listing(val folders: List<String>, val files: List<Triple<String, Long, Long>>)

    /** Everything under [prefix]; one level when [delimited], otherwise all of it. */
    private fun listAll(bucket: String, prefix: String, delimited: Boolean, most: Int = Int.MAX_VALUE): Listing {
        val folders = ArrayList<String>()
        val files = ArrayList<Triple<String, Long, Long>>()
        var token: String? = null
        do {
            val query = buildList {
                add("list-type" to "2")
                add("prefix" to prefix)
                if (delimited) add("delimiter" to "/")
                if (most < 1000) add("max-keys" to most.toString())
                token?.let { add("continuation-token" to it) }
            }
            token = call("GET", bucket, "", "Couldn't list ${Paths.name(prefix.trimEnd('/')).ifEmpty { bucket }}", query) { response ->
                val doc = xml(response)
                val prefixes = doc.getElementsByTagNameNS("*", "CommonPrefixes")
                for (i in 0 until prefixes.length) (prefixes.item(i) as Element).child("Prefix")?.let { folders += it }
                val contents = doc.getElementsByTagNameNS("*", "Contents")
                for (i in 0 until contents.length) {
                    val c = contents.item(i) as Element
                    val key = c.child("Key") ?: continue
                    files += Triple(key, c.child("Size")?.toLongOrNull() ?: 0, time(c.child("LastModified")))
                }
                val truncated = doc.documentElement.child("IsTruncated") == "true"
                if (truncated) doc.documentElement.child("NextContinuationToken") else null
            }
        } while (token != null && files.size + folders.size < most)
        return Listing(folders, files)
    }

    private fun folderEntry(path: String) = FileEntry(path, Paths.name(path), isDirectory = true, size = 0, lastModified = 0)

    override suspend fun list(path: String): List<FileEntry> = io {
        val spot = spot(path)
        val here = Paths.normalize(path)
        if (spot.bucket == null) {
            return@io call("GET", null, "", "Couldn't list the buckets") { response ->
                val doc = xml(response)
                val buckets = doc.getElementsByTagNameNS("*", "Bucket")
                (0 until buckets.length).mapNotNull { i ->
                    val b = buckets.item(i) as Element
                    val name = b.child("Name") ?: return@mapNotNull null
                    FileEntry(Paths.join(here, name), name, isDirectory = true, size = 0, lastModified = time(b.child("CreationDate")))
                }
            }
        }
        val prefix = if (spot.key.isEmpty()) "" else spot.key + "/"
        val listing = listAll(spot.bucket, prefix, delimited = true)
        listing.folders.map { folderEntry(Paths.join(here, it.removePrefix(prefix).trimEnd('/'))) } +
            listing.files.filter { it.first != prefix && !it.first.endsWith("/") }.map { (key, size, modified) ->
                FileEntry(Paths.join(here, key.removePrefix(prefix)), key.substringAfterLast('/'), isDirectory = false, size = size, lastModified = modified)
            }
    }

    override suspend fun stat(path: String): FileEntry? = io { statRaw(path) }

    private fun statRaw(path: String): FileEntry? {
        val spot = spot(path)
        val p = Paths.normalize(path)
        if (spot.bucket == null || spot.key.isEmpty()) return if (p == "/") rootEntry() else folderEntry(p)
        val file = guarded {
            send("HEAD", spot.bucket, spot.key).use { response ->
                if (response.code == 404) null
                else if (!response.isSuccessful) throw FileSystemException("Couldn't look at ${Paths.name(p)}: ${config.host} answered ${response.code}")
                else FileEntry(
                    p, Paths.name(p), isDirectory = false,
                    size = response.header("Content-Length")?.toLongOrNull() ?: 0,
                    lastModified = response.headers.getDate("Last-Modified")?.time ?: 0,
                )
            }
        }
        if (file != null) return file
        val inside = listAll(spot.bucket, spot.key + "/", delimited = true, most = 1)
        return if (inside.files.isNotEmpty() || inside.folders.isNotEmpty()) folderEntry(p) else null
    }

    // ---- Links ----

    override fun sharesLinks(path: String): Boolean = spot(path).let { it.bucket != null && it.key.isNotEmpty() }

    /** A pre-signed link: anyone can download with it for a week, without the keys. Folders have none. */
    override suspend fun shareLink(path: String): app.strata.vfs.ShareLink? = io {
        val spot = spot(path)
        val entry = statRaw(path) ?: throw FileSystemException("${Paths.name(path)} isn't there any more")
        if (entry.isDirectory || spot.bucket == null) throw FileSystemException("S3 can only make links to files, not folders")
        val virtual = config.virtualHost
        val host = if (virtual) "${spot.bucket}.$endpoint" else endpoint
        val encodedPath = "/" + buildList {
            if (!virtual) add(S3Sign.encode(spot.bucket))
            addAll(spot.key.split('/').map { S3Sign.encode(it) })
        }.joinToString("/")
        val now = clock()
        val query = S3Sign.presign(encodedPath, host, config.user.trim(), config.password, region, S3Sign.stamp(now), WEEK)
        app.strata.vfs.ShareLink("${if (config.secure) "https" else "http"}://$host$encodedPath?$query", now.plusSeconds(WEEK).toEpochMilli())
    }

    // ---- Changes ----

    private fun put(bucket: String, key: String, what: String, body: RequestBody, hash: String, extra: Map<String, String> = emptyMap()) =
        call("PUT", bucket, key, what, body = body, payloadHash = hash, extra = extra) { }

    private fun needBucket(spot: Spot, what: String): String =
        spot.bucket ?: throw FileSystemException("$what: make buckets in the provider's own console")

    override suspend fun createDirectory(parent: String, name: String): FileEntry = io {
        checkName(name)
        val path = Paths.join(parent, name)
        val spot = spot(path)
        val bucket = needBucket(spot, "Couldn't make $name")
        put(bucket, spot.key + "/", "Couldn't make $name", ByteArray(0).toRequestBody(), S3Sign.EMPTY_SHA256)
        folderEntry(Paths.normalize(path))
    }

    override suspend fun createFile(parent: String, name: String): FileEntry = io {
        checkName(name)
        val path = Paths.join(parent, name)
        val spot = spot(path)
        val bucket = needBucket(spot, "Couldn't make $name")
        if (statRaw(path) != null) throw FileSystemException("Something called $name is already there")
        put(bucket, spot.key, "Couldn't make $name", ByteArray(0).toRequestBody(), S3Sign.EMPTY_SHA256)
        FileEntry(Paths.normalize(path), name, isDirectory = false, size = 0, lastModified = System.currentTimeMillis())
    }

    /** S3 has no rename: each object is copied to its new key and the old one removed. */
    private fun copyObject(from: Spot, to: Spot) {
        val source = "/" + S3Sign.encode(from.bucket!!) + "/" + S3Sign.encode(from.key, keepSlash = true)
        put(to.bucket!!, to.key, "Couldn't move ${Paths.name(from.key)}", ByteArray(0).toRequestBody(), S3Sign.EMPTY_SHA256, mapOf("x-amz-copy-source" to source))
    }

    private fun deleteObject(bucket: String, key: String) =
        call("DELETE", bucket, key, "Couldn't delete ${Paths.name(key)}", ok = { it in 200..299 || it == 404 }) { }

    private fun relocate(source: String, target: String) {
        val from = spot(source)
        val to = spot(target)
        if (from.bucket == null || from.key.isEmpty() || to.bucket == null || to.key.isEmpty()) {
            throw FileSystemException("Buckets can't be renamed or moved")
        }
        val entry = statRaw(source) ?: throw FileSystemException("${Paths.name(source)} isn't there any more")
        if (!entry.isDirectory) {
            copyObject(from, to)
            deleteObject(from.bucket, from.key)
            return
        }
        val all = listAll(from.bucket, from.key + "/", delimited = false)
        for ((key, _, _) in all.files) {
            copyObject(Spot(from.bucket, key), Spot(to.bucket, to.key + "/" + key.removePrefix(from.key + "/")))
        }
        for ((key, _, _) in all.files) deleteObject(from.bucket, key)
    }

    override suspend fun rename(path: String, newName: String): FileEntry = io {
        checkName(newName)
        val target = Paths.join(Paths.parent(path) ?: "/", newName)
        if (statRaw(target) != null) throw FileSystemException("Something called $newName is already there")
        relocate(path, target)
        statRaw(target) ?: folderEntry(Paths.normalize(target))
    }

    override suspend fun moveFast(source: String, targetPath: String): Boolean = io {
        if (statRaw(targetPath) != null) return@io false
        relocate(source, targetPath)
        true
    }

    override suspend fun delete(path: String) = io {
        val spot = spot(path)
        val bucket = spot.bucket ?: throw FileSystemException("Delete buckets in the provider's own console")
        if (spot.key.isEmpty()) throw FileSystemException("Delete buckets in the provider's own console")
        val entry = statRaw(path) ?: return@io
        if (!entry.isDirectory) {
            deleteObject(bucket, spot.key)
        } else {
            for ((key, _, _) in listAll(bucket, spot.key + "/", delimited = false).files) deleteObject(bucket, key)
            deleteObject(bucket, spot.key + "/")
        }
    }

    // ---- Reading and writing ----

    override fun openInput(path: String): InputStream = guarded {
        val spot = spot(path)
        val bucket = spot.bucket ?: throw FileSystemException("A bucket isn't a file")
        val response = send("GET", bucket, spot.key)
        if (!response.isSuccessful) {
            val problem = refusal(response, "Couldn't open ${Paths.name(path)}")
            response.close()
            throw problem
        }
        object : FilterInputStream(response.body!!.byteStream()) {
            override fun close() { super.close(); response.close() }
        }
    }

    /**
     * Written to a file in the phone's cache first, then sent in one piece with its checksum signed,
     * which S3 needs before the upload starts. One piece holds up to 5 GB.
     */
    /** What is written is gathered first and sent when the stream is closed, so the old file stays until then. */
    override fun keepsOldUntilClosed(path: String): Boolean = true

    override fun openOutput(path: String): OutputStream = guarded {
        val spot = spot(path)
        val bucket = spot.bucket ?: throw FileSystemException("Files go inside a bucket")
        val temp = File.createTempFile("s3-", ".part")
        val digest = MessageDigest.getInstance("SHA-256")
        object : FilterOutputStream(FileOutputStream(temp)), app.strata.vfs.Abandonable {
            private var closed = false
            override fun write(b: Int) { out.write(b); digest.update(b.toByte()) }
            override fun write(b: ByteArray, off: Int, len: Int) { out.write(b, off, len); digest.update(b, off, len) }
            override fun close() {
                if (closed) return
                closed = true
                try {
                    super.close()
                    if (temp.length() > FIVE_GB) throw FileSystemException("${Paths.name(path)} is over 5 GB, more than one upload can carry")
                    val hash = digest.digest().joinToString("") { "%02x".format(it) }
                    guarded { put(bucket, spot.key, "Couldn't save ${Paths.name(path)}", temp.asRequestBody(OCTET), hash) }
                } finally {
                    temp.delete()
                }
            }
            override fun abandon() {
                if (closed) return
                closed = true
                runCatching { out.close() }
                temp.delete()
            }
        }
    }

    override fun close() = Unit

    private companion object {
        val OCTET = "application/octet-stream".toMediaType()
        const val FIVE_GB = 5L * 1024 * 1024 * 1024
        const val WEEK = 7L * 24 * 3600
    }
}

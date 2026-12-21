package app.strata.net

import app.strata.vfs.FileEntry
import app.strata.vfs.FileSystemException
import app.strata.vfs.Paths
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSink
import okio.Pipe
import okio.buffer
import org.w3c.dom.Element
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.concurrent.thread

/** WebDAV over http or https, signing in with a user name and password (Basic). */
class WebDavFileSystem(
    config: NetConfig,
    /** Told the fingerprint of a server's own certificate the first time it is trusted. */
    private val onHostKey: (String) -> Unit = {},
) : RemoteFileSystem(config) {
    /** The certificate trusted for this server ("SHA256:…"), remembered the first time like an SFTP key. */
    @Volatile private var knownCert: String = config.hostKey
    /** A certificate that differs from the remembered one, to name in the error. */
    @Volatile private var mismatch: String? = null

    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .apply {
            if (config.secure && config.trustAll) {
                // A certificate the phone can verify is taken as usual. A home server's own certificate is
                // trusted the first time and remembered by its fingerprint; a different one later is refused,
                // so nobody can slip in between unnoticed.
                val system = javax.net.ssl.TrustManagerFactory.getInstance(javax.net.ssl.TrustManagerFactory.getDefaultAlgorithm())
                    .apply { init(null as java.security.KeyStore?) }
                    .trustManagers.filterIsInstance<X509TrustManager>().first()
                var pinned = false
                val remembering = object : X509TrustManager {
                    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = system.checkClientTrusted(chain, authType)
                    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                        try {
                            system.checkServerTrusted(chain, authType)
                            return
                        } catch (e: java.security.cert.CertificateException) {
                            val leaf = chain?.firstOrNull() ?: throw e
                            val print = fingerprint(leaf)
                            when {
                                knownCert.isEmpty() -> { knownCert = print; onHostKey(print) }
                                knownCert != print -> { mismatch = print; throw java.security.cert.CertificateException("The certificate changed") }
                            }
                            pinned = true
                        }
                    }
                    override fun getAcceptedIssuers(): Array<X509Certificate> = system.acceptedIssuers
                }
                val context = SSLContext.getInstance("TLS").apply { init(null, arrayOf(remembering), SecureRandom()) }
                sslSocketFactory(context.socketFactory, remembering)
                // A home server's certificate rarely names the address it is reached by; the remembered
                // fingerprint is what vouches for it then.
                val usual = okhttp3.internal.tls.OkHostnameVerifier
                hostnameVerifier { host, session -> usual.verify(host, session) || pinned }
            }
        }
        .build()

    private val credentials: String? =
        if (config.user.isEmpty()) null else Credentials.basic(config.user, config.password, Charsets.UTF_8)

    private fun url(path: String, folder: Boolean = false): HttpUrl {
        val builder = HttpUrl.Builder()
            .scheme(if (config.secure) "https" else "http")
            .host(config.host.trim())
            .port(config.effectivePort)
        for (segment in remote(path).split('/')) if (segment.isNotEmpty()) builder.addPathSegment(segment)
        if (folder) builder.addPathSegment("")
        return builder.build()
    }

    private fun request(method: String, url: HttpUrl, body: RequestBody? = null, headers: Map<String, String> = emptyMap()): Request {
        val builder = Request.Builder().url(url).method(method, body)
        credentials?.let { builder.header("Authorization", it) }
        for ((name, value) in headers) builder.header(name, value)
        return builder.build()
    }

    private fun refusal(code: Int, what: String): FileSystemException = FileSystemException(
        when (code) {
            401 -> if (config.user.isEmpty()) "${config.host} needs a user name and password" else "Wrong user name or password for ${config.host}"
            403 -> "${config.user.ifEmpty { "A guest" }} isn't allowed to do that on ${config.host}"
            404, 410 -> "That file or folder isn't there any more"
            405 -> "$what: ${config.host} doesn't allow that here. Check that the address is a WebDAV folder."
            409 -> "$what: the folder it belongs in is missing"
            412 -> "Something with that name already exists"
            423 -> "The file is locked on ${config.host}"
            507 -> "${config.host} is out of space"
            else -> "$what: ${config.host} answered $code"
        },
    )

    private fun <T> call(request: Request, what: String, ok: (Int) -> Boolean = { it in 200..299 }, use: (Response) -> T): T = guarded {
        http.newCall(request).execute().use { response ->
            if (!ok(response.code)) throw refusal(response.code, what)
            use(response)
        }
    }

    private fun propfind(path: String, depth: Int, folder: Boolean): List<FileEntry>? {
        val body = PROPFIND.toRequestBody(XML)
        val request = request("PROPFIND", url(path, folder), body, mapOf("Depth" to depth.toString()))
        return call(request, "Can't open ${Paths.name(path).ifEmpty { "the folder" }}", ok = { it == 207 || it == 404 }) { response ->
            if (response.code == 404) null else parse(response.body?.byteStream() ?: return@call emptyList())
        }
    }

    private fun parse(xml: InputStream): List<FileEntry> {
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = true
        runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { factory.isExpandEntityReferences = false }
        val document = factory.newDocumentBuilder().parse(xml)
        val responses = document.getElementsByTagNameNS("*", "response")
        val result = ArrayList<FileEntry>(responses.length)
        val origin = url("/")
        for (i in 0 until responses.length) {
            val element = responses.item(i) as? Element ?: continue
            val href = element.first("href")?.textContent?.trim() ?: continue
            val resolved = origin.resolve(href) ?: continue
            val full = "/" + resolved.pathSegments.filter { it.isNotEmpty() }.joinToString("/")
            val inner = when {
                base == "/" -> full
                full == base -> "/"
                full.startsWith("$base/") -> full.removePrefix(base)
                else -> continue
            }
            val collection = element.first("resourcetype")?.first("collection") != null
            val size = element.first("getcontentlength")?.textContent?.trim()?.toLongOrNull() ?: 0
            val modified = element.first("getlastmodified")?.textContent?.trim()?.let { text ->
                runCatching { ZonedDateTime.parse(text, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() }.getOrNull()
            } ?: 0
            result += FileEntry(
                path = inner,
                name = Paths.name(inner),
                isDirectory = collection,
                size = if (collection) 0 else size,
                lastModified = modified,
            )
        }
        return result
    }

    private fun Element.first(local: String): Element? = getElementsByTagNameNS("*", local).item(0) as? Element

    /** The standard WebDAV quota properties (RFC 4331), which Nextcloud, ownCloud and most servers give. */
    override suspend fun space(path: String): app.strata.vfs.StorageSpace? = io {
        val body = QUOTA.toRequestBody(XML)
        val request = request("PROPFIND", url("/", true), body, mapOf("Depth" to "0"))
        call(request, "Couldn't ask how full it is", ok = { it == 207 }) { response ->
            val factory = DocumentBuilderFactory.newInstance()
            factory.isNamespaceAware = true
            runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            val doc = factory.newDocumentBuilder().parse(response.body?.byteStream() ?: return@call null)
            fun value(local: String) = (doc.getElementsByTagNameNS("*", local).item(0) as? Element)?.textContent?.trim()?.toLongOrNull()
            val used = value("quota-used-bytes") ?: return@call null
            // A negative or missing free amount means the server sets no limit.
            val free = value("quota-available-bytes")?.takeIf { it >= 0 }
            app.strata.vfs.StorageSpace(used, free?.let { used + it })
        }
    }

    override suspend fun list(path: String): List<FileEntry> = io {
        val p = Paths.normalize(path)
        val all = propfind(p, 1, folder = true) ?: throw FileSystemException("That folder isn't there any more")
        all.filter { it.path != p }
    }

    private fun statRaw(path: String): FileEntry? {
        val p = Paths.normalize(path)
        if (p == "/") return rootEntry()
        return propfind(p, 0, folder = false)?.firstOrNull()?.copy(path = p, name = Paths.name(p))
    }

    override suspend fun stat(path: String): FileEntry? = io { statRaw(path) }

    override suspend fun createDirectory(parent: String, name: String): FileEntry = io {
        checkName(name)
        val path = Paths.join(parent, name)
        if (statRaw(path) != null) throw FileSystemException("$name already exists")
        call(request("MKCOL", url(path, folder = true)), "Couldn't create $name") {}
        statRaw(path) ?: FileEntry(path, name, isDirectory = true, size = 0, lastModified = System.currentTimeMillis())
    }

    override suspend fun createFile(parent: String, name: String): FileEntry = io {
        checkName(name)
        val path = Paths.join(parent, name)
        if (statRaw(path) != null) throw FileSystemException("$name already exists")
        call(request("PUT", url(path), ByteArray(0).toRequestBody(null)), "Couldn't create $name") {}
        statRaw(path) ?: FileEntry(path, name, isDirectory = false, size = 0, lastModified = System.currentTimeMillis())
    }

    private fun move(from: FileEntry, to: String) {
        val headers = mapOf("Destination" to url(to, from.isDirectory).toString(), "Overwrite" to "F")
        call(request("MOVE", url(from.path, from.isDirectory), null, headers), "Couldn't move ${from.name}") {}
    }

    override suspend fun rename(path: String, newName: String): FileEntry = io {
        checkName(newName)
        val p = Paths.normalize(path)
        val target = Paths.join(Paths.parent(p) ?: "/", newName)
        val entry = statRaw(p) ?: throw FileSystemException("That file or folder isn't there any more")
        if (target != p && statRaw(target) != null) throw FileSystemException("$newName already exists")
        move(entry, target)
        statRaw(target) ?: throw FileSystemException("Couldn't rename ${entry.name}")
    }

    override suspend fun moveFast(source: String, targetPath: String): Boolean = io {
        try {
            val entry = statRaw(source) ?: return@io false
            move(entry, Paths.normalize(targetPath))
            true
        } catch (_: FileSystemException) {
            false
        }
    }

    override suspend fun delete(path: String) = io {
        val entry = statRaw(path) ?: return@io
        call(request("DELETE", url(entry.path, entry.isDirectory)), "Couldn't delete ${entry.name}", ok = { it in 200..299 || it == 404 }) {}
    }

    override fun openInput(path: String): InputStream = guarded {
        val response = http.newCall(request("GET", url(path))).execute()
        if (!response.isSuccessful) {
            val code = response.code
            response.close()
            throw refusal(code, "Can't read ${Paths.name(path)}")
        }
        val body = response.body ?: run {
            response.close()
            throw FileSystemException("Can't read ${Paths.name(path)}")
        }
        object : FilterInputStream(body.byteStream()) {
            override fun close() {
                try {
                    super.close()
                } finally {
                    response.close()
                }
            }
        }
    }

    /** Streams the upload: what is written here is sent as it arrives, without holding the file in memory. */
    override fun openOutput(path: String): OutputStream = guarded {
        val pipe = Pipe(512 * 1024L)
        val body = object : RequestBody() {
            override fun contentType() = null
            override fun isOneShot() = true
            override fun writeTo(sink: BufferedSink) {
                sink.writeAll(pipe.source)
            }
        }
        var failure: Exception? = null
        val name = Paths.name(path)
        val sender = thread(name = "webdav-upload", isDaemon = true) {
            try {
                http.newCall(request("PUT", url(path), body)).execute().use { response ->
                    if (!response.isSuccessful) throw refusal(response.code, "Couldn't write $name")
                }
            } catch (e: Exception) {
                failure = e
                // Unblocks the writer if the server stopped listening half way.
                pipe.cancel()
            }
        }
        val sink = pipe.sink.buffer()
        object : OutputStream() {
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
                failure?.let { throw fail(it) }
                if (closeError is Exception) throw fail(closeError)
            }

            private fun fail(e: Exception): Exception {
                val real = failure ?: e
                return real as? FileSystemException ?: FileSystemException(explain(real), real)
            }
        }
    }

    override fun explain(e: Exception): String = mismatch?.let { seen ->
        "${config.host} now shows a different certificate ($seen) than the one remembered. If the server's " +
            "certificate was renewed, edit the connection and choose Forget server certificate."
    } ?: super.explain(e)

    /** "SHA256:" and the certificate's SHA-256 in base64, as SFTP keys are shown. */
    private fun fingerprint(cert: X509Certificate): String =
        "SHA256:" + java.util.Base64.getEncoder().withoutPadding()
            .encodeToString(java.security.MessageDigest.getInstance("SHA-256").digest(cert.encoded))

    override fun close() {
        runCatching { http.dispatcher.executorService.shutdown() }
        runCatching { http.connectionPool.evictAll() }
    }

    private companion object {
        val XML = "application/xml; charset=utf-8".toMediaType()
        const val PROPFIND =
            "<?xml version=\"1.0\" encoding=\"utf-8\"?><D:propfind xmlns:D=\"DAV:\"><D:prop>" +
                "<D:resourcetype/><D:getcontentlength/><D:getlastmodified/></D:prop></D:propfind>"
        const val QUOTA =
            "<?xml version=\"1.0\" encoding=\"utf-8\"?><D:propfind xmlns:D=\"DAV:\"><D:prop>" +
                "<D:quota-used-bytes/><D:quota-available-bytes/></D:prop></D:propfind>"
    }
}

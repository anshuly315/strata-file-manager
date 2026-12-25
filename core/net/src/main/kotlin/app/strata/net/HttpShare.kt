package app.strata.net

import app.strata.vfs.Paths
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URLDecoder
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.concurrent.thread

/**
 * A small web server over one folder. A browser gets a page to look around, download and
 * upload; a computer can also mount it as a WebDAV drive. Written for a home network:
 * plain http, an optional user name and password.
 */
open class HttpShare(
    private val settings: ShareSettings,
    private val title: String = "Strata",
    /** A key store from [ShareKeys.tlsStore]: with it everything sent is encrypted (https). */
    private val tls: File? = null,
    /** Gets text typed on the web page. Without it, or on a read-only share, the page has no box for it. */
    private val onText: ((String) -> Unit)? = null,
) : Closeable {
    private var socket: ServerSocket? = null
    private var workers: ExecutorService? = null
    private val tree = settings.tree()
    private val root: File = tree.top

    val isRunning: Boolean get() = socket?.isClosed == false

    /** The port it listens on, which Android picks when the settings say 0. */
    internal val boundPort: Int get() = socket?.localPort ?: settings.port

    @Synchronized
    fun start() {
        if (isRunning) return
        val server = tls?.let { store ->
            val password = ShareKeys.STORE_PASSWORD.toCharArray()
            val keys = java.security.KeyStore.getInstance("PKCS12").apply { store.inputStream().use { load(it, password) } }
            val managers = javax.net.ssl.KeyManagerFactory.getInstance(javax.net.ssl.KeyManagerFactory.getDefaultAlgorithm()).apply { init(keys, password) }
            javax.net.ssl.SSLContext.getInstance("TLS").apply { init(managers.keyManagers, null, null) }.serverSocketFactory.createServerSocket()
        } ?: ServerSocket()
        server.reuseAddress = true
        server.bind(InetSocketAddress(settings.port))
        val pool = Executors.newCachedThreadPool { task -> Thread(task, "http-share").apply { isDaemon = true } }
        socket = server
        workers = pool
        thread(name = "http-share-accept", isDaemon = true) {
            while (!server.isClosed) {
                val client = try {
                    server.accept()
                } catch (_: IOException) {
                    break
                }
                pool.execute { serve(client) }
            }
        }
    }

    @Synchronized
    fun stop() {
        runCatching { socket?.close() }
        workers?.shutdownNow()
        socket = null
        workers = null
    }

    override fun close() = stop()

    // ---- One connection ----

    internal class Request(
        val method: String,
        val path: String,
        val query: String,
        val headers: Map<String, String>,
        val body: InputStream,
        val keepAlive: Boolean,
        /** The address of the device that asks. */
        val from: String = "",
    )

    internal class Reply(
        val code: Int,
        val headers: MutableMap<String, String> = LinkedHashMap(),
        val bytes: ByteArray? = null,
        val file: File? = null,
        val from: Long = 0,
        val length: Long = bytes?.size?.toLong() ?: 0,
        /** Writes an answer whose size isn't known ahead, such as a folder packed on the way out. */
        val pour: ((OutputStream) -> Unit)? = null,
    )

    private fun serve(client: Socket) {
        val gate = settings.gate
        gate?.entered()
        try {
            client.soTimeout = 60_000
            client.tcpNoDelay = true
            val input = BufferedInputStream(client.getInputStream(), 64 * 1024)
            val output = BufferedOutputStream(client.getOutputStream(), 64 * 1024)
            if (gate != null && !gate.admit(client.inetAddress?.hostAddress.orEmpty())) {
                val text = "This phone's owner hasn't allowed this device. Ask them, then try again.".toByteArray()
                output.write("HTTP/1.1 403 Forbidden\r\nContent-Type: text/plain; charset=utf-8\r\nContent-Length: ${text.size}\r\nConnection: close\r\n\r\n".toByteArray())
                output.write(text)
                output.flush()
                return
            }
            while (true) {
                val request = readRequest(input, output, client.inetAddress?.hostAddress.orEmpty()) ?: break
                val reply = try {
                    handle(request)
                } catch (e: Refusal) {
                    text(e.code, e.message ?: "")
                } catch (e: IOException) {
                    text(500, e.message ?: "Something went wrong")
                }
                // Whatever the handler left of the request body must go before the next request starts.
                val drained = runCatching { request.body.skipAll() }.isSuccess
                write(output, request, reply, request.keepAlive && drained && reply.pour == null)
                if (!request.keepAlive || !drained || reply.pour != null) break
            }
        } catch (_: IOException) {
        } finally {
            runCatching { client.close() }
            gate?.left()
        }
    }

    private fun InputStream.skipAll() {
        val scratch = ByteArray(16 * 1024)
        while (read(scratch) >= 0) Unit
    }

    private fun readLine(input: InputStream): String? {
        val line = ByteArrayOutputStream(128)
        while (true) {
            val b = input.read()
            if (b < 0) return if (line.size() == 0) null else line.toString(Charsets.ISO_8859_1.name())
            if (b == '\n'.code) break
            if (b != '\r'.code) line.write(b)
            if (line.size() > 16 * 1024) throw IOException("Header too long")
        }
        return line.toString(Charsets.ISO_8859_1.name())
    }

    private fun readRequest(input: InputStream, output: OutputStream, from: String): Request? {
        var first = readLine(input) ?: return null
        while (first.isEmpty()) first = readLine(input) ?: return null
        val parts = first.split(' ')
        if (parts.size < 3) return null
        val headers = HashMap<String, String>()
        while (true) {
            val line = readLine(input) ?: return null
            if (line.isEmpty()) break
            val colon = line.indexOf(':')
            if (colon > 0) headers[line.substring(0, colon).trim().lowercase(Locale.ROOT)] = line.substring(colon + 1).trim()
        }
        val target = parts[1]
        val (rawPath, query) = splitTarget(target)
        if (headers["expect"]?.equals("100-continue", ignoreCase = true) == true) {
            output.write("HTTP/1.1 100 Continue\r\n\r\n".toByteArray(Charsets.ISO_8859_1))
            output.flush()
        }
        val body: InputStream = when {
            headers["transfer-encoding"]?.contains("chunked", ignoreCase = true) == true -> ChunkedInput(input)
            else -> LimitedInput(input, headers["content-length"]?.toLongOrNull() ?: 0)
        }
        val keepAlive = when (headers["connection"]?.lowercase(Locale.ROOT)) {
            "close" -> false
            "keep-alive" -> true
            else -> parts[2] == "HTTP/1.1"
        }
        return Request(parts[0].uppercase(Locale.ROOT), decodePath(rawPath), query, headers, body, keepAlive, from)
    }

    private fun splitTarget(target: String): Pair<String, String> {
        var t = target
        // Some clients send the whole address.
        val scheme = t.indexOf("://")
        if (scheme in 1..8) t = t.substring(t.indexOf('/', scheme + 3).let { if (it < 0) t.length else it }).ifEmpty { "/" }
        val q = t.indexOf('?')
        return if (q < 0) t to "" else t.substring(0, q) to t.substring(q + 1)
    }

    private fun decodePath(raw: String): String = try {
        Paths.normalize(URLDecoder.decode(raw.replace("+", "%2B"), "UTF-8"))
    } catch (_: Exception) {
        Paths.normalize(raw)
    }

    private fun write(output: OutputStream, request: Request, reply: Reply, keepAlive: Boolean) {
        val head = StringBuilder()
        head.append("HTTP/1.1 ").append(reply.code).append(' ').append(REASONS[reply.code] ?: "OK").append("\r\n")
        // Sent in measured pieces, so a browser can tell a whole download from one that broke off.
        if (reply.pour != null) reply.headers["Transfer-Encoding"] = "chunked" else reply.headers["Content-Length"] = reply.length.toString()
        reply.headers["Connection"] = if (keepAlive) "keep-alive" else "close"
        reply.headers["Date"] = httpDate(System.currentTimeMillis())
        reply.headers["Server"] = "Strata"
        for ((name, value) in reply.headers) head.append(name).append(": ").append(value).append("\r\n")
        head.append("\r\n")
        output.write(head.toString().toByteArray(Charsets.ISO_8859_1))
        if (request.method != "HEAD") {
            reply.bytes?.let { output.write(it) }
            reply.pour?.let { pour ->
                ChunkedOutput(output).also { chunks -> pour(chunks); chunks.finish() }
            }
            reply.file?.let { file ->
                RandomAccessFile(file, "r").use { source ->
                    source.seek(reply.from)
                    val buffer = ByteArray(64 * 1024)
                    var left = reply.length
                    while (left > 0) {
                        val n = source.read(buffer, 0, minOf(buffer.size.toLong(), left).toInt())
                        if (n < 0) throw SocketException("File got shorter while sending")
                        output.write(buffer, 0, n)
                        left -= n
                    }
                }
            }
        }
        output.flush()
    }

    // ---- Requests ----

    private class Refusal(val code: Int, message: String) : IOException(message)

    internal open fun handle(request: Request): Reply {
        if (settings.user.isNotEmpty() && !signedIn(request)) {
            return text(401, "Sign in to see these files").apply { headers["WWW-Authenticate"] = "Basic realm=\"$title\", charset=\"UTF-8\"" }
        }
        val file = resolve(request.path)
        return when (request.method) {
            "OPTIONS" -> Reply(200).apply {
                headers["DAV"] = "1, 2"
                headers["MS-Author-Via"] = "DAV"
                headers["Allow"] = "OPTIONS, GET, HEAD, PUT, DELETE, MKCOL, MOVE, COPY, PROPFIND, LOCK, UNLOCK"
            }
            "GET", "HEAD" -> get(request, file)
            "PROPFIND" -> propfind(request, file)
            "PUT" -> writing { put(request, file) }
            "DELETE" -> writing { delete(request, file) }
            "MKCOL" -> writing { mkcol(file) }
            "MOVE" -> writing { transfer(request, file, move = true) }
            "COPY" -> writing { transfer(request, file, move = false) }
            "LOCK" -> writing { lock(request) }
            "UNLOCK" -> Reply(204)
            "POST" -> writing { takeText(request) }
            "PROPPATCH" -> writing { propfind(request, file) }
            else -> text(405, "Not supported")
        }
    }

    /** Text from the page's own box. The odd header keeps other web sites open in the same browser from sending any. */
    private fun takeText(request: Request): Reply {
        val take = onText ?: return text(405, "Not supported")
        if (request.headers["x-strata"] != "text") return text(403, "Not allowed")
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (true) {
            val n = request.body.read(buffer)
            if (n < 0) break
            out.write(buffer, 0, n)
            if (out.size() > MOST_TEXT) return text(413, "That is too long. Send it as a file.")
        }
        val words = out.toString("UTF-8")
        if (words.isBlank()) return text(400, "There is no text")
        take(words)
        return Reply(204)
    }

    private fun writing(block: () -> Reply): Reply =
        if (settings.readOnly) text(403, "This share is read-only") else block()

    private fun signedIn(request: Request): Boolean {
        val header = request.headers["authorization"] ?: return false
        if (!header.startsWith("Basic ", ignoreCase = true)) return false
        val decoded = try {
            String(Base64.getDecoder().decode(header.substring(6).trim()), Charsets.UTF_8)
        } catch (_: Exception) {
            return false
        }
        val colon = decoded.indexOf(':')
        if (colon < 0) return false
        // Compared in the same time whatever is wrong, and a wrong try costs a moment, so guessing is slow.
        fun same(a: String, b: String) = java.security.MessageDigest.isEqual(a.toByteArray(), b.toByteArray())
        val right = same(decoded.substring(0, colon), settings.user) and same(decoded.substring(colon + 1), settings.password)
        if (!right) runCatching { Thread.sleep(400) }
        return right
    }

    /** The file a request path stands for; never anything outside the shared folder. */
    private fun resolve(path: String): File {
        return tree.find(path) ?: throw Refusal(if (tree.several) 404 else 403, if (tree.several) "Not found" else "Not allowed")
    }

    private fun pathOf(file: File): String = tree.pathOf(file)

    internal fun get(request: Request, file: File): Reply {
        if (!file.exists()) return text(404, "Not found")
        if (file.isDirectory && request.query.split('&').contains("zip")) return zipped(file)
        if (file.isDirectory) {
            val page = page(file).toByteArray(Charsets.UTF_8)
            return Reply(200, bytes = page).apply {
                headers["Content-Type"] = "text/html; charset=utf-8"
                headers["Cache-Control"] = "no-store"
            }
        }
        val size = file.length()
        val range = request.headers["range"]?.let { parseRange(it, size) }
        if (request.headers.containsKey("range") && range == null) {
            return text(416, "That part of the file doesn't exist").apply { headers["Content-Range"] = "bytes */$size" }
        }
        val from = range?.first ?: 0
        val length = if (range == null) size else range.second - range.first + 1
        return Reply(if (range == null) 200 else 206, file = file, from = from, length = length).apply {
            headers["Content-Type"] = MIME[file.extension.lowercase(Locale.ROOT)] ?: "application/octet-stream"
            headers["Accept-Ranges"] = "bytes"
            headers["Last-Modified"] = httpDate(file.lastModified())
            if (range != null) headers["Content-Range"] = "bytes $from-${range.second}/$size"
            if (request.query.split('&').contains("download")) {
                headers["Content-Disposition"] = "attachment; filename*=UTF-8''${encode(file.name)}"
            }
        }
    }

    /** [folder] as one zip, packed while it is being downloaded. Links leading out of the shared folder are left out. */
    internal fun zipped(folder: File, links: Boolean = true): Reply {
        val name = if (folder == root) title else tree.nameOf(folder)
        return Reply(200, pour = { out ->
            val zip = java.util.zip.ZipOutputStream(out).apply { setLevel(1) }
            fun add(file: File, path: String) {
                val real = runCatching { file.canonicalPath }.getOrNull() ?: return
                if (real != file.absoluteFile.normalize().path && !(links && tree.holds(real))) return
                if (file.isDirectory) {
                    // A link back to a folder further up would go round for ever.
                    if (path.count { it == '/' } > 60) return
                    zip.putNextEntry(java.util.zip.ZipEntry("$path/").apply { time = file.lastModified() })
                    zip.closeEntry()
                    tree.children(file).sortedBy { tree.nameOf(it) }.forEach { add(it, "$path/${tree.nameOf(it)}") }
                } else if (file.canRead()) {
                    zip.putNextEntry(java.util.zip.ZipEntry(path).apply { time = file.lastModified() })
                    file.inputStream().use { it.copyTo(zip, 64 * 1024) }
                    zip.closeEntry()
                }
            }
            add(folder, name)
            zip.finish()
        }).apply {
            headers["Content-Type"] = "application/zip"
            headers["Content-Disposition"] = "attachment; filename*=UTF-8''${encode("$name.zip")}"
        }
    }

    /** One "bytes=a-b" range as inclusive positions, or null if it can't be served. */
    private fun parseRange(header: String, size: Long): Pair<Long, Long>? {
        if (!header.startsWith("bytes=") || header.contains(',')) return null
        val spec = header.substring(6).trim()
        val dash = spec.indexOf('-')
        if (dash < 0) return null
        val a = spec.substring(0, dash).trim()
        val b = spec.substring(dash + 1).trim()
        val range = when {
            a.isEmpty() -> {
                val last = b.toLongOrNull() ?: return null
                if (last <= 0) return null
                maxOf(0, size - last) to size - 1
            }
            else -> {
                val from = a.toLongOrNull() ?: return null
                val to = if (b.isEmpty()) size - 1 else minOf(b.toLongOrNull() ?: return null, size - 1)
                from to to
            }
        }
        return if (range.first < 0 || range.first > range.second || range.first >= size) null else range
    }

    private fun put(request: Request, file: File): Reply {
        if (tree.fixed(file) || file.isDirectory) return text(405, "That is a folder")
        val parent = file.parentFile
        if (parent == null || !parent.isDirectory) return text(409, "The folder is missing")
        val existed = file.exists()
        // Written beside the target first, so a broken upload never replaces a good file with half of one.
        val part = File(parent, ".${file.name}.strata-upload")
        try {
            part.outputStream().use { out -> request.body.copyTo(out, 64 * 1024) }
            if (!inPlaceOf(file) { part.renameTo(file) }) throw IOException("Couldn't save ${file.name}")
        } finally {
            part.delete()
        }
        return Reply(if (existed) 204 else 201)
    }

    /**
     * Lets [bring] put something new at [target]. What was there waits under a hidden name until that has worked, and
     * comes back when it hasn't.
     */
    private fun inPlaceOf(target: File, bring: () -> Boolean): Boolean {
        if (!target.exists()) return bring()
        val aside = File(target.parentFile, ".${target.name}.${java.lang.Long.toString(System.nanoTime(), 36)}.strata-old")
        if (!target.renameTo(aside)) return false
        val ok = try { bring() } catch (_: IOException) { false }
        if (ok) { aside.deleteRecursively(); return true }
        target.deleteRecursively()
        aside.renameTo(target)
        return false
    }

    private fun same(a: File, b: File): Boolean = a == b || a.exists() && b.exists() && runCatching { java.nio.file.Files.isSameFile(a.toPath(), b.toPath()) }.getOrDefault(false)

    private fun inside(child: File, folder: File): Boolean = generateSequence(child.absoluteFile.parentFile) { it.parentFile }.any { same(it, folder.absoluteFile) }

    private fun delete(request: Request, file: File): Reply {
        if (tree.fixed(file)) return text(403, "The shared folder itself can't be deleted")
        if (!file.exists()) return text(404, "Not found")
        val ok = if (file.isDirectory) file.deleteRecursively() else file.delete()
        return if (ok) Reply(204) else text(500, "Couldn't delete ${file.name}")
    }

    private fun mkcol(file: File): Reply = when {
        file.exists() -> text(405, "Already exists")
        file.parentFile?.isDirectory != true -> text(409, "The folder it belongs in is missing")
        file.mkdir() -> Reply(201)
        else -> text(500, "Couldn't create ${file.name}")
    }

    private fun transfer(request: Request, file: File, move: Boolean): Reply {
        if (!file.exists()) return text(404, "Not found")
        if (tree.fixed(file)) return text(403, "Not allowed")
        val destination = request.headers["destination"] ?: return text(400, "No destination")
        val target = resolve(decodePath(splitTarget(destination).first))
        if (tree.fixed(target) || target.path == file.path) return text(403, "Not allowed")
        if (target.parentFile?.isDirectory != true) return text(409, "The folder it belongs in is missing")
        // Phones don't tell "a.txt" from "A.txt": a new way of writing the same name is a rename, not a replacement.
        if (same(file, target)) return if (move && file.renameTo(target)) Reply(201) else text(403, "Not allowed")
        // A folder can't go into itself, and nothing can take the place of the folder it is in.
        if (inside(target, file) || inside(file, target)) return text(403, "One of the two is inside the other")
        val existed = target.exists()
        if (existed && request.headers["overwrite"]?.equals("F", ignoreCase = true) == true) return text(412, "Already exists")
        val ok = inPlaceOf(target) { move && file.renameTo(target) || file.copyRecursively(target, overwrite = true) }
        if (ok && move && file.exists()) file.deleteRecursively()
        return if (ok) Reply(if (existed) 204 else 201) else text(500, "Couldn't ${if (move) "move" else "copy"} ${file.name}")
    }

    /** Computers ask for a lock before they write. Nothing else writes here, so every lock is granted. */
    private fun lock(request: Request): Reply {
        val token = "opaquelocktoken:strata-${System.nanoTime()}"
        val xml = "<?xml version=\"1.0\" encoding=\"utf-8\"?><D:prop xmlns:D=\"DAV:\"><D:lockdiscovery><D:activelock>" +
            "<D:locktype><D:write/></D:locktype><D:lockscope><D:exclusive/></D:lockscope><D:depth>infinity</D:depth>" +
            "<D:timeout>Second-3600</D:timeout><D:locktoken><D:href>$token</D:href></D:locktoken>" +
            "</D:activelock></D:lockdiscovery></D:prop>"
        return Reply(200, bytes = xml.toByteArray(Charsets.UTF_8)).apply {
            headers["Content-Type"] = "application/xml; charset=utf-8"
            headers["Lock-Token"] = "<$token>"
        }
    }

    private fun propfind(request: Request, file: File): Reply {
        if (!file.exists()) return text(404, "Not found")
        val depth = request.headers["depth"] ?: "1"
        val items = mutableListOf(file)
        if (depth != "0" && file.isDirectory) items += tree.children(file).sortedBy { tree.nameOf(it).lowercase(Locale.ROOT) }
        val xml = StringBuilder("<?xml version=\"1.0\" encoding=\"utf-8\"?><D:multistatus xmlns:D=\"DAV:\">")
        for (item in items) {
            val dir = item.isDirectory
            val href = encodePath(pathOf(item)) + if (dir && item != root) "/" else ""
            xml.append("<D:response><D:href>").append(href).append("</D:href><D:propstat><D:prop>")
            xml.append("<D:displayname>").append(escape(if (item == root) title else tree.nameOf(item))).append("</D:displayname>")
            if (dir) {
                xml.append("<D:resourcetype><D:collection/></D:resourcetype>")
            } else {
                xml.append("<D:resourcetype/><D:getcontentlength>").append(item.length()).append("</D:getcontentlength>")
            }
            xml.append("<D:getlastmodified>").append(httpDate(item.lastModified())).append("</D:getlastmodified>")
            xml.append("</D:prop><D:status>HTTP/1.1 200 OK</D:status></D:propstat></D:response>")
        }
        xml.append("</D:multistatus>")
        return Reply(207, bytes = xml.toString().toByteArray(Charsets.UTF_8)).apply {
            headers["Content-Type"] = "application/xml; charset=utf-8"
        }
    }

    // ---- The page a browser sees ----

    private fun page(folder: File): String {
        val here = pathOf(folder)
        val items = tree.children(folder)
            .filter { !it.name.endsWith(".strata-upload") }
            .sortedWith(compareBy<File>({ !it.isDirectory }, { tree.nameOf(it).lowercase(Locale.ROOT) }))
        // Above several shared folders there is nowhere to put anything.
        val open = !settings.readOnly && !(tree.several && folder == root)
        val html = StringBuilder(PAGE_HEAD.replace("{title}", escape(title)))
        html.append("<header><h1>").append(escape(title)).append("</h1><nav>")
        var walked = ""
        html.append("<a href=\"/\">Home</a>")
        for (part in here.split('/').filter { it.isNotEmpty() }) {
            walked += "/$part"
            html.append(" / <a href=\"").append(encodePath(walked)).append("/\">").append(escape(part)).append("</a>")
        }
        html.append("</nav></header>")
        if (open) {
            html.append(
                "<div class=\"bar\"><label class=\"btn\">Upload files<input id=\"pick\" type=\"file\" multiple hidden></label>" +
                    "<button class=\"btn\" id=\"mk\">New folder</button><span id=\"state\"></span></div>",
            )
            if (onText != null) html.append(
                "<div class=\"bar\"><textarea id=\"words\" rows=\"2\" placeholder=\"Text or a link to copy to the phone\"></textarea>" +
                    "<button class=\"btn\" id=\"send\">Copy to phone</button></div>",
            )
        }
        html.append("<ul>")
        if (here != "/") {
            html.append("<li><a class=\"n d\" href=\"").append(encodePath(Paths.parent(here) ?: "/").let { if (it == "/") it else "$it/" })
                .append("\">..</a></li>")
        }
        for (item in items) {
            val name = tree.nameOf(item)
            val link = encodePath(Paths.join(here, name))
            html.append("<li>")
            if (item.isDirectory) {
                html.append("<a class=\"n d\" href=\"").append(link).append("/\">").append(escape(name)).append("</a>")
                html.append("<a class=\"a\" href=\"").append(link).append("/?zip\">Download as ZIP</a>")
            } else {
                html.append("<a class=\"n\" href=\"").append(link).append("\">").append(escape(name)).append("</a>")
                html.append("<span class=\"s\">").append(size(item.length())).append("</span>")
                html.append("<a class=\"a\" href=\"").append(link).append("?download\">Download</a>")
            }
            if (open) {
                html.append("<button class=\"a x\" data-path=\"").append(link).append("\" data-name=\"").append(escape(name))
                    .append("\">Delete</button>")
            }
            html.append("</li>")
        }
        if (items.isEmpty()) html.append("<li class=\"e\">This folder is empty</li>")
        html.append("</ul>")
        html.append(PAGE_SCRIPT.replace("{here}", encodePath(here).let { if (it == "/") it else "$it/" }))
        html.append("</body></html>")
        return html.toString()
    }


    internal fun text(code: Int, message: String): Reply =
        Reply(code, bytes = message.toByteArray(Charsets.UTF_8)).apply { headers["Content-Type"] = "text/plain; charset=utf-8" }

    // ---- Request bodies ----

    private class ChunkedOutput(private val out: OutputStream) : OutputStream() {
        private val buffer = ByteArray(32 * 1024)
        private var used = 0
        override fun write(b: Int) { if (used == buffer.size) send(); buffer[used++] = b.toByte() }
        override fun write(b: ByteArray, off: Int, len: Int) {
            var at = off
            var left = len
            while (left > 0) {
                if (used == buffer.size) send()
                val n = minOf(left, buffer.size - used)
                System.arraycopy(b, at, buffer, used, n)
                used += n; at += n; left -= n
            }
        }
        private fun send() {
            if (used == 0) return
            out.write((Integer.toHexString(used) + "\r\n").toByteArray())
            out.write(buffer, 0, used)
            out.write("\r\n".toByteArray())
            used = 0
        }
        fun finish() { send(); out.write("0\r\n\r\n".toByteArray()) }
    }

    private class LimitedInput(private val source: InputStream, private var left: Long) : InputStream() {
        override fun read(): Int {
            if (left <= 0) return -1
            val b = source.read()
            if (b >= 0) left--
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (left <= 0) return -1
            val n = source.read(b, off, minOf(len.toLong(), left).toInt())
            if (n < 0) throw IOException("The upload stopped early")
            left -= n
            return n
        }
    }

    private inner class ChunkedInput(private val source: InputStream) : InputStream() {
        private var left = 0L
        private var done = false

        private fun next(): Boolean {
            if (done) return false
            if (left > 0) return true
            var line = readLine(source) ?: throw IOException("The upload stopped early")
            if (line.isEmpty()) line = readLine(source) ?: throw IOException("The upload stopped early")
            left = line.substringBefore(';').trim().toLongOrNull(16) ?: throw IOException("Bad upload")
            if (left == 0L) {
                // Trailer lines, then the blank line that ends the body.
                while (true) {
                    val trailer = readLine(source) ?: break
                    if (trailer.isEmpty()) break
                }
                done = true
                return false
            }
            return true
        }

        override fun read(): Int {
            val one = ByteArray(1)
            return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xff
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            if (!next()) return -1
            val n = source.read(b, off, minOf(len.toLong(), left).toInt())
            if (n < 0) throw IOException("The upload stopped early")
            left -= n
            return n
        }
    }

    companion object {
        private val DATE = DateTimeFormatter.ofPattern("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.US).withZone(ZoneOffset.UTC)

        internal fun httpDate(millis: Long): String = DATE.format(Instant.ofEpochMilli(millis))

        internal fun size(bytes: Long): String = when {
            bytes < 1024 -> "$bytes B"
            bytes < 1024L * 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
            bytes < 1024L * 1024 * 1024 -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024))
            else -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024 * 1024))
        }

        internal fun escape(text: String): String = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

        private const val SAFE = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-._~"

        internal fun encode(segment: String): String {
            val out = StringBuilder()
            for (byte in segment.toByteArray(Charsets.UTF_8)) {
                val c = (byte.toInt() and 0xff).toChar()
                if (c in SAFE) out.append(c) else out.append('%').append(String.format(Locale.ROOT, "%02X", byte.toInt() and 0xff))
            }
            return out.toString()
        }

        internal fun encodePath(path: String): String =
            if (path == "/") "/" else path.split('/').filter { it.isNotEmpty() }.joinToString("/", prefix = "/") { encode(it) }

        private val REASONS = mapOf(
            200 to "OK", 201 to "Created", 204 to "No Content", 206 to "Partial Content", 207 to "Multi-Status",
            400 to "Bad Request", 401 to "Unauthorized", 403 to "Forbidden", 404 to "Not Found", 405 to "Method Not Allowed",
            409 to "Conflict", 412 to "Precondition Failed", 416 to "Range Not Satisfiable", 500 to "Internal Server Error",
        )

        private const val MOST_TEXT = 256 * 1024

        private val MIME = mapOf(
            "html" to "text/html; charset=utf-8", "htm" to "text/html; charset=utf-8", "txt" to "text/plain; charset=utf-8",
            "log" to "text/plain; charset=utf-8", "md" to "text/plain; charset=utf-8", "csv" to "text/csv; charset=utf-8",
            "json" to "application/json", "xml" to "application/xml", "css" to "text/css", "js" to "text/javascript",
            "jpg" to "image/jpeg", "jpeg" to "image/jpeg", "png" to "image/png", "gif" to "image/gif", "webp" to "image/webp",
            "svg" to "image/svg+xml", "bmp" to "image/bmp", "heic" to "image/heic", "avif" to "image/avif",
            "mp4" to "video/mp4", "m4v" to "video/mp4", "mkv" to "video/x-matroska", "webm" to "video/webm", "mov" to "video/quicktime",
            "3gp" to "video/3gpp", "mp3" to "audio/mpeg", "m4a" to "audio/mp4", "aac" to "audio/aac", "ogg" to "audio/ogg",
            "opus" to "audio/ogg", "flac" to "audio/flac", "wav" to "audio/wav", "pdf" to "application/pdf",
            "zip" to "application/zip", "apk" to "application/vnd.android.package-archive",
        )

        internal const val PAGE_HEAD = "<!doctype html><html><head><meta charset=\"utf-8\">" +
            "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\"><title>{title}</title><style>" +
            ":root{color-scheme:light dark;--bg:#f6f7f9;--card:#fff;--text:#16181d;--dim:#667085;--line:#e3e6ec;--accent:#2f6fed}" +
            "@media(prefers-color-scheme:dark){:root{--bg:#101216;--card:#191c22;--text:#eceef2;--dim:#9aa3b2;--line:#2a2e37;--accent:#7aa5ff}}" +
            "body{margin:0;font:16px/1.4 system-ui,sans-serif;background:var(--bg);color:var(--text)}" +
            "header{padding:20px 20px 8px}h1{margin:0 0 6px;font-size:22px}nav{color:var(--dim);word-break:break-all}" +
            "a{color:var(--accent);text-decoration:none}.bar{display:flex;gap:10px;align-items:center;padding:8px 20px;flex-wrap:wrap}" +
            ".btn{background:var(--accent);color:#fff;border:0;border-radius:999px;padding:9px 16px;font:inherit;cursor:pointer}" +
            "textarea{flex:1;min-width:200px;font:inherit;color:var(--text);background:var(--card);border:1px solid var(--line);border-radius:12px;padding:9px 12px}" +
            "#state{color:var(--dim)}ul{list-style:none;margin:12px 20px 40px;padding:0;background:var(--card);border-radius:16px;overflow:hidden}" +
            "li{display:flex;gap:12px;align-items:center;padding:12px 16px;border-top:1px solid var(--line)}li:first-child{border-top:0}" +
            ".n{flex:1;word-break:break-all;color:var(--text)}.d{font-weight:600}.d:before{content:'\\1F4C1  '}" +
            ".s{color:var(--dim);white-space:nowrap}.a{white-space:nowrap}.x{background:none;border:0;color:#d4483b;font:inherit;cursor:pointer;padding:0}" +
            ".e{color:var(--dim)}</style></head><body>"

        private const val PAGE_SCRIPT = "<script>const here='{here}',state=document.getElementById('state');" +
            "const say=t=>{if(state)state.textContent=t};const enc=n=>encodeURIComponent(n);" +
            "const pick=document.getElementById('pick');if(pick)pick.onchange=async()=>{const files=[...pick.files];let n=0;" +
            "for(const f of files){say('Uploading '+f.name+' ('+(++n)+' of '+files.length+')');" +
            "const r=await fetch(here+enc(f.name),{method:'PUT',body:f});if(!r.ok){say('Could not upload '+f.name+': '+await r.text());return}}" +
            "location.reload()};" +
            "const mk=document.getElementById('mk');if(mk)mk.onclick=async()=>{const name=prompt('Folder name');if(!name)return;" +
            "const r=await fetch(here+enc(name)+'/',{method:'MKCOL'});if(r.ok)location.reload();else say('Could not create the folder: '+await r.text())};" +
            "const send=document.getElementById('send');if(send)send.onclick=async()=>{const w=document.getElementById('words');if(!w.value.trim())return;" +
            "const r=await fetch(here,{method:'POST',headers:{'X-Strata':'text'},body:w.value});if(r.ok){w.value='';say('Copied to the phone')}else say(await r.text())};" +
            "document.querySelectorAll('.x').forEach(b=>b.onclick=async()=>{if(!confirm('Delete '+b.dataset.name+'?'))return;" +
            "const r=await fetch(b.dataset.path,{method:'DELETE'});if(r.ok)location.reload();else say('Could not delete: '+await r.text())});" +
            "</script>"
    }
}

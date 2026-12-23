package app.strata.net

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.net.DatagramPacket
import java.net.InetAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager
import kotlin.concurrent.thread

/** Another device that speaks LocalSend. */
data class NearbyDevice(
    val name: String,
    val model: String,
    /** "mobile", "desktop", "web", "headless" or "server". */
    val type: String,
    /** The SHA-256 of its certificate, by which it is known again; anything unique when it doesn't encrypt. */
    val fingerprint: String,
    val address: String,
    val port: Int,
    val secure: Boolean,
)

/** A file on offer: [name] may hold folders, "Trip/day 1/a.jpg". */
data class NearbyFile(val id: String, val name: String, val size: Long)

/**
 * LocalSend's protocol, version 2 (github.com/localsend/protocol): devices call out on the local network, then
 * send files straight to each other over HTTPS with certificates of their own.
 */
object LocalSend {
    const val PORT = 53317
    const val GROUP = "224.0.0.167"
    const val API = "/api/localsend/v2"

    internal fun me(name: String, model: String, fingerprint: String, port: Int, announce: Boolean? = null): JsonObject = buildJsonObject {
        put("alias", name)
        put("version", "2.0")
        put("deviceModel", model)
        put("deviceType", "mobile")
        put("fingerprint", fingerprint)
        put("port", port)
        put("protocol", "https")
        put("download", false)
        if (announce != null) put("announce", announce)
    }

    internal fun device(json: JsonObject, address: String, port: Int = PORT, secure: Boolean = true): NearbyDevice? {
        fun text(name: String) = (json[name] as? JsonPrimitive)?.contentOrNull
        return NearbyDevice(
            name = text("alias")?.take(80)?.ifBlank { null } ?: return null,
            model = text("deviceModel").orEmpty().take(80),
            type = text("deviceType") ?: "desktop",
            fingerprint = text("fingerprint") ?: return null,
            address = address,
            port = (json["port"] as? JsonPrimitive)?.intOrNull?.takeIf { it in 1..65535 } ?: port,
            secure = text("protocol")?.let { it == "https" } ?: secure,
        )
    }

    /**
     * Where a sent file may land inside [folder]. The name comes from another device, so whatever could lead out of
     * the folder is taken out, and a name already there gets a number instead of being written over.
     */
    fun landing(folder: File, name: String): File {
        val parts = name.replace('\\', '/').split('/')
            .map { part -> part.filter { it.code >= 32 && it !in ":*?\"<>|" }.trim().take(200) }
            .filter { it.isNotEmpty() && it.any { c -> c != '.' } }
            .ifEmpty { listOf("file") }
        val dir = parts.dropLast(1).fold(folder) { at, part -> File(at, part) }
        // A link already in the folder could still lead elsewhere.
        val top = folder.canonicalFile
        val place = dir.canonicalFile
        val inside = if (place == top || place.path.startsWith(top.path + File.separator)) dir else folder
        val last = parts.last()
        val stem = last.substringBeforeLast('.', last).ifEmpty { last }
        val ending = last.removePrefix(stem)
        var file = File(inside, last)
        var n = 1
        while (file.exists() || File(file.path + PART).exists()) file = File(inside, "$stem (${n++})$ending")
        return file
    }

    /** Every file of [paths]; one inside a folder keeps its place in it. */
    fun offer(paths: List<File>): Map<NearbyFile, File> {
        val out = LinkedHashMap<NearbyFile, File>()
        for (path in paths) {
            val above = path.absoluteFile.parentFile
            path.walkTopDown().filter { it.isFile }.forEach { file ->
                val name = if (above == null) file.name else file.absoluteFile.relativeTo(above).path.replace(File.separatorChar, '/')
                out[NearbyFile(UUID.randomUUID().toString(), name, file.length())] = file
            }
        }
        return out
    }

    internal fun printOf(cert: X509Certificate): String =
        MessageDigest.getInstance("SHA-256").digest(cert.encoded).joinToString("") { "%02X".format(it) }

    /** Devices sign their own certificates, so the one shown must be the one whose fingerprint they gave. */
    internal fun client(fingerprint: String?, onShown: (String) -> Unit = {}): OkHttpClient {
        val trust = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>, type: String) = Unit
            override fun checkServerTrusted(chain: Array<X509Certificate>, type: String) {
                val shown = printOf(chain[0])
                onShown(shown)
                if (fingerprint != null && !shown.equals(fingerprint.replace(":", ""), ignoreCase = true)) {
                    throw CertificateException("This isn't the device it says it is")
                }
            }
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        val context = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), SecureRandom()) }
        return OkHttpClient.Builder().sslSocketFactory(context.socketFactory, trust).hostnameVerifier { _, _ -> true }
            .connectTimeout(5, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).writeTimeout(60, TimeUnit.SECONDS)
            .proxy(java.net.Proxy.NO_PROXY).followRedirects(false).build()
    }

    internal fun parse(text: String): JsonObject? = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull()

    internal const val PART = ".strata-part"

    /** A sender silent this long has gone; the next may come in. */
    const val QUIET_NS = 45_000_000_000L
}

/** Someone wants to send files here, or is doing so. Read by the screen while it moves. */
class NearbyArrival internal constructor(val from: String, val address: String, val files: List<NearbyFile>) {
    val size: Long = files.sumOf { it.size }
    @Volatile var bytes = 0L
        internal set
    @Volatile var done = 0
        internal set
    /** Why it ended early; null while all is well. */
    @Volatile var problem: String? = null
        internal set
    val finished: Boolean get() = problem != null || done == files.size
    /** Where the files landed. */
    val landed: MutableList<File> = java.util.Collections.synchronizedList(ArrayList())

    internal val session: String = UUID.randomUUID().toString()
    internal val tokens: Map<String, String> = files.associate { it.id to UUID.randomUUID().toString() }
    internal val started: MutableSet<String> = ConcurrentHashMap.newKeySet()
    @Volatile internal var touched = System.nanoTime()

    /** Notices a sender that went silent; to be called now and then while waiting. */
    fun look(quietNs: Long = LocalSend.QUIET_NS) {
        if (!finished && System.nanoTime() - touched > quietNs) problem = "The sender went away"
    }

    /** Stops taking it in. */
    fun stop() { if (!finished) problem = "Stopped" }
}

/**
 * This phone among LocalSend devices while it is open: shows itself, finds the others, and takes in files that
 * [ask] agrees to, into [folder].
 */
class LocalSendDesk(
    private val name: String,
    private val model: String,
    /** From [ShareKeys.tlsStore]. */
    private val keys: File,
    private val folder: File,
    private val port: Int = LocalSend.PORT,
    /** Asked on a worker thread and may take its time; false turns the files down. */
    private val ask: (NearbyArrival) -> Boolean,
    private val onArrival: (NearbyArrival) -> Unit = {},
    private val onDevice: (NearbyDevice) -> Unit = {},
) : Closeable {
    val fingerprint: String = checkNotNull(ShareKeys.tlsPrint(keys)).replace(":", "")
    @Volatile private var open = false
    @Volatile private var arrival: NearbyArrival? = null
    @Volatile private var asking = false
    private val sockets = java.util.Collections.synchronizedList(ArrayList<MulticastSocket>())
    val boundPort: Int get() = server.boundPort

    private val server = object : HttpShare(ShareSettings(File("/"), port), "Strata", keys) {
        override fun handle(request: Request): Reply {
            val query = request.query.split('&').associate { it.substringBefore('=') to java.net.URLDecoder.decode(it.substringAfter('=', ""), "UTF-8") }
            return when (request.method + " " + request.path.removePrefix(LocalSend.API)) {
                "GET /info" -> json(200, LocalSend.me(name, model, fingerprint, boundPort))
                "POST /register" -> {
                    LocalSend.parse(read(request))?.let { found(it, request.from) }
                    json(200, LocalSend.me(name, model, fingerprint, boundPort))
                }
                "POST /prepare-upload" -> prepare(request)
                "POST /upload" -> upload(request, query)
                "POST /cancel" -> {
                    arrival?.takeIf { it.session == query["sessionId"] && it.address == request.from && !it.finished }?.problem = "The sender stopped"
                    Reply(200)
                }
                else -> text(404, "Not found")
            }
        }

        private fun json(code: Int, body: JsonObject) = Reply(code, bytes = body.toString().toByteArray()).apply { headers["Content-Type"] = "application/json" }

        private fun read(request: Request): String {
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            while (out.size() <= MOST_ASKED) {
                val n = request.body.read(buffer)
                if (n < 0) return out.toString("UTF-8")
                out.write(buffer, 0, n)
            }
            throw IOException("Too much at once")
        }

        private fun prepare(request: Request): Reply {
            val body = LocalSend.parse(read(request)) ?: return text(400, "Not understood")
            val from = (body["info"] as? JsonObject)?.let { LocalSend.device(it, request.from) } ?: return text(400, "Not understood")
            val files = (body["files"] as? JsonObject)?.mapNotNull { (id, entry) ->
                val o = entry as? JsonObject ?: return@mapNotNull null
                val size = (o["size"] as? JsonPrimitive)?.longOrNull?.takeIf { it >= 0 } ?: return@mapNotNull null
                NearbyFile(id, (o["fileName"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null, size)
            }.orEmpty()
            if (files.isEmpty()) return text(400, "No files")
            val offer = NearbyArrival(from.name, request.from, files)
            synchronized(this@LocalSendDesk) {
                val busy = arrival?.let { !it.finished && System.nanoTime() - it.touched < LocalSend.QUIET_NS } == true
                if (asking || busy) return text(409, "Busy with other files")
                asking = true
            }
            val yes = try { ask(offer) } finally { asking = false }
            if (!yes) return text(403, "Turned down")
            offer.touched = System.nanoTime()
            arrival?.let { if (!it.finished) it.problem = "The sender went away" }
            arrival = offer
            onArrival(offer)
            return json(200, buildJsonObject {
                put("sessionId", offer.session)
                putJsonObject("files") { for ((id, token) in offer.tokens) put(id, token) }
            })
        }

        private fun upload(request: Request, query: Map<String, String>): Reply {
            val now = arrival?.takeIf { it.session == query["sessionId"] && it.address == request.from } ?: return text(403, "No such session")
            val file = now.files.firstOrNull { it.id == query["fileId"] } ?: return text(403, "No such file")
            if (now.problem != null || now.tokens[file.id] != query["token"] || !now.started.add(file.id)) return text(403, "Not agreed to")
            var part: File? = null
            try {
                val target = synchronized(this@LocalSendDesk) {
                    LocalSend.landing(folder, file.name).also {
                        it.parentFile?.mkdirs()
                        part = File(it.path + LocalSend.PART).apply { createNewFile() }
                    }
                }
                var got = 0L
                part!!.outputStream().use { out ->
                    val buffer = ByteArray(128 * 1024)
                    while (true) {
                        val n = request.body.read(buffer)
                        if (n < 0) break
                        if (now.problem != null) throw IOException(now.problem)
                        got += n
                        // Never more than was agreed to.
                        if (got > file.size) throw IOException("More than was offered")
                        out.write(buffer, 0, n)
                        synchronized(now) { now.bytes += n }
                        now.touched = System.nanoTime()
                    }
                }
                if (got != file.size) throw IOException("The connection broke off")
                if (!part!!.renameTo(target)) throw IOException("Couldn't save ${target.name}")
                now.landed += target
                synchronized(now) { now.done++ }
                return Reply(200)
            } catch (e: IOException) {
                part?.delete()
                if (now.problem == null) now.problem = e.message ?: "The connection broke off"
                return text(500, now.problem!!)
            }
        }
    }

    fun start() {
        folder.mkdirs()
        server.start()
        open = true
        val group = InetAddress.getByName(LocalSend.GROUP)
        for (face in faces()) {
            val socket = runCatching {
                MulticastSocket(LocalSend.PORT).apply { networkInterface = face; timeToLive = 1; joinGroup(java.net.InetSocketAddress(group, LocalSend.PORT), face) }
            }.getOrNull() ?: continue
            sockets += socket
            thread(name = "localsend-ears", isDaemon = true) {
                val buffer = ByteArray(8 * 1024)
                while (open) {
                    val packet = DatagramPacket(buffer, buffer.size)
                    try { socket.receive(packet) } catch (_: IOException) { break }
                    val json = LocalSend.parse(String(packet.data, 0, packet.length)) ?: continue
                    val device = found(json, packet.address.hostAddress.orEmpty()) ?: continue
                    if ((json["announce"] as? JsonPrimitive)?.booleanOrNull == true) thread(name = "localsend-answer", isDaemon = true) { answer(device) }
                }
            }
        }
        call()
    }

    /** Calls out to everyone again. */
    fun call() = say(true)

    private fun say(announce: Boolean) {
        val bytes = LocalSend.me(name, model, fingerprint, boundPort, announce).toString().toByteArray()
        val group = InetAddress.getByName(LocalSend.GROUP)
        for (socket in sockets.toList()) runCatching { socket.send(DatagramPacket(bytes, bytes.size, group, LocalSend.PORT)) }
    }

    /** Tells a device that called out that this one is here: straight to it, or to everyone if that fails. */
    private fun answer(device: NearbyDevice) {
        if (register(device.address, device.port, device.secure, device.fingerprint, 4_000) == null) say(false)
    }

    /** Knocks at every address of the phone's own networks, for Wi-Fi that keeps calls to everyone from getting through. */
    fun search() {
        val pool = Executors.newFixedThreadPool(48) { Thread(it, "localsend-knock").apply { isDaemon = true } }
        try {
            for (own in LocalAddresses.find()) for (last in 1..254) {
                val address = own.substringBeforeLast('.') + "." + last
                if (address != own) pool.execute { if (open) register(address, LocalSend.PORT, true, null, 1_200)?.let(onDevice) }
            }
            pool.shutdown()
            pool.awaitTermination(30, TimeUnit.SECONDS)
        } finally {
            pool.shutdownNow()
        }
    }

    /** Introduces this device to the one at [address]; what it says of itself, or null when nobody there speaks LocalSend. */
    fun register(address: String, port: Int = LocalSend.PORT, secure: Boolean = true, known: String? = null, patience: Long = 4_000): NearbyDevice? = runCatching {
        var shown: String? = null
        val http = LocalSend.client(known.takeIf { secure }) { shown = it }.newBuilder()
            .connectTimeout(patience, TimeUnit.MILLISECONDS).readTimeout(patience, TimeUnit.MILLISECONDS).build()
        val body = LocalSend.me(name, model, fingerprint, boundPort).toString().toRequestBody(JSON)
        http.newCall(Request.Builder().url("${if (secure) "https" else "http"}://$address:$port${LocalSend.API}/register").post(body).build()).execute().use { reply ->
            if (!reply.isSuccessful) return null
            val device = LocalSend.device(LocalSend.parse(reply.body?.string().orEmpty()) ?: return null, address, port, secure) ?: return null
            // The certificate just seen must be the one it names, or a later sending would go to someone else.
            device.copy(port = port, secure = secure).takeIf { it.fingerprint != fingerprint && (!secure || shown.equals(it.fingerprint.replace(":", ""), ignoreCase = true)) }
        }
    }.getOrNull()

    private fun found(json: JsonObject, address: String): NearbyDevice? =
        LocalSend.device(json, address)?.takeIf { it.fingerprint != fingerprint }?.also(onDevice)

    private fun faces(): List<NetworkInterface> = runCatching {
        NetworkInterface.getNetworkInterfaces().toList().filter { face ->
            face.isUp && !face.isLoopback && face.supportsMulticast() && face.inetAddresses.toList().any { it is java.net.Inet4Address && it.isSiteLocalAddress }
        }
    }.getOrDefault(emptyList())

    override fun close() {
        open = false
        arrival?.stop()
        sockets.forEach { runCatching { it.close() } }
        sockets.clear()
        server.close()
    }

    private companion object {
        val JSON = "application/json".toMediaType()
        const val MOST_ASKED = 8 * 1024 * 1024
    }
}

/** Files on their way to [device]. [send] blocks until they are there. */
class NearbySending(private val device: NearbyDevice, private val files: Map<NearbyFile, File>, private val desk: LocalSendDesk, private val name: String, private val model: String) {
    val size: Long = files.keys.sumOf { it.size }
    val count: Int = files.size
    @Volatile var bytes = 0L
        private set
    @Volatile var done = 0
        private set
    @Volatile private var stopped = false
    @Volatile private var session: String? = null
    private val http = LocalSend.client(device.fingerprint.takeIf { device.secure })
    @Volatile private var call: okhttp3.Call? = null
    private val base = "${if (device.secure) "https" else "http"}://${device.address}:${device.port}${LocalSend.API}"

    enum class End { SENT, TURNED_DOWN, BUSY, NEEDS_PIN, STOPPED }

    @Throws(IOException::class)
    fun send(pin: String? = null): End {
        val question = buildJsonObject {
            put("info", LocalSend.me(name, model, desk.fingerprint, desk.boundPort))
            putJsonObject("files") {
                for (file in files.keys) putJsonObject(file.id) {
                    put("id", file.id)
                    put("fileName", file.name)
                    put("size", file.size)
                    put("fileType", java.net.URLConnection.guessContentTypeFromName(file.name.substringAfterLast('/')) ?: "application/octet-stream")
                }
            }
        }
        val pinned = if (pin.isNullOrEmpty()) "" else "?pin=" + java.net.URLEncoder.encode(pin, "UTF-8")
        try {
            // The other person needs time to say yes.
            val patient = http.newBuilder().readTimeout(3, TimeUnit.MINUTES).build()
            val agreed = run(patient, Request.Builder().url("$base/prepare-upload$pinned").post(question.toString().toRequestBody("application/json".toMediaType())).build()) { code, text ->
                when (code) {
                    200 -> LocalSend.parse(text) ?: throw IOException("${device.name} answered something Strata doesn't understand")
                    204 -> return End.SENT
                    401 -> return End.NEEDS_PIN
                    403 -> return End.TURNED_DOWN
                    409 -> return End.BUSY
                    else -> throw IOException("${device.name} answered with error $code")
                }
            }
            val id = agreed["sessionId"]?.jsonPrimitive?.contentOrNull ?: throw IOException("${device.name} answered something Strata doesn't understand")
            session = id
            val tokens = agreed["files"] as? JsonObject ?: JsonObject(emptyMap())
            for ((file, source) in files) {
                // A file the other side didn't pick has no token.
                val token = (tokens[file.id] as? JsonPrimitive)?.contentOrNull ?: continue
                fun q(text: String) = java.net.URLEncoder.encode(text, "UTF-8")
                val body = object : RequestBody() {
                    override fun contentType() = "application/octet-stream".toMediaType()
                    override fun contentLength() = file.size
                    override fun isOneShot() = true
                    override fun writeTo(sink: BufferedSink) = source.inputStream().use { input ->
                        val buffer = ByteArray(128 * 1024)
                        var left = file.size
                        while (left > 0) {
                            val n = input.read(buffer, 0, minOf(buffer.size.toLong(), left).toInt())
                            if (n < 0) throw IOException("${source.name} changed while it was sent")
                            sink.write(buffer, 0, n)
                            left -= n
                            bytes += n
                        }
                    }
                }
                run(http, Request.Builder().url("$base/upload?sessionId=${q(id)}&fileId=${q(file.id)}&token=${q(token)}").post(body).build()) { code, _ ->
                    if (code !in 200..299) throw IOException(if (code == 403 || code == 500) "${device.name} stopped taking the files" else "${device.name} answered with error $code")
                }
                done++
            }
            return End.SENT
        } catch (e: IOException) {
            if (stopped) return End.STOPPED
            throw e
        }
    }

    private inline fun <T> run(client: OkHttpClient, request: Request, read: (Int, String) -> T): T {
        if (stopped) throw IOException("Stopped")
        return client.newCall(request).also { call = it }.execute().use { read(it.code, it.body?.string().orEmpty()) }
    }

    /** Stops, and tells the other side. Not for the main thread. */
    fun stop() {
        stopped = true
        call?.cancel()
        session?.let { id ->
            runCatching { http.newCall(Request.Builder().url("$base/cancel?sessionId=" + java.net.URLEncoder.encode(id, "UTF-8")).post(ByteArray(0).toRequestBody()).build()).execute().close() }
        }
    }
}

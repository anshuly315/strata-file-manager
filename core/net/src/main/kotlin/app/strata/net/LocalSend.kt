package app.strata.net

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.BufferedInputStream
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.math.BigInteger
import java.net.DatagramPacket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.Date
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager
import kotlin.concurrent.thread

/*
 * Nearby sharing with LocalSend (localsend.org), an open protocol: the LocalSend apps on Windows, macOS, Linux,
 * Android and iPhone can send to Strata and receive from it over the same Wi-Fi, without the internet.
 * Written from the protocol's own description (github.com/localsend/protocol, v2); RippleFiles
 * (github.com/GokulSB/RippleFiles-FileManager, MIT licence) gave the idea of building it into a file manager.
 */

/** What a LocalSend device says about itself. */
@Serializable
data class LsInfo(
    val alias: String,
    val version: String = "2.0",
    val deviceModel: String? = null,
    val deviceType: String? = "mobile",
    val fingerprint: String,
    val port: Int = LocalSend.PORT,
    val protocol: String = "https",
    val download: Boolean = false,
    val announce: Boolean? = null,
)

/** One file offered in a transfer. [fileName] may hold folders, e.g. "Trip/day 1.jpg". */
@Serializable
data class LsFile(
    val id: String,
    val fileName: String,
    val size: Long,
    val fileType: String = "application/octet-stream",
    val sha256: String? = null,
    val preview: String? = null,
)

@Serializable
private data class LsPrepare(val info: LsInfo, val files: Map<String, LsFile>)

@Serializable
private data class LsPrepared(val sessionId: String, val files: Map<String, String> = emptyMap())

/** A device found on the network. */
data class NearbyDevice(val address: String, val info: LsInfo) {
    val name: String get() = info.alias
    val base: String get() = "${if (info.protocol == "http") "http" else "https"}://${hostFor(address)}:${info.port}"
    private fun hostFor(a: String) = if (':' in a) "[$a]" else a
}

/** A file to send: its name on the other side, its size, and how to read it. */
class Outgoing(val name: String, val size: Long, val type: String, val open: () -> InputStream)

/** Strata's side of an incoming transfer. Called on the server's threads. */
interface LsInbox {
    /** Which of [files] to take, or null to refuse all; may wait for the person to answer. */
    fun decide(from: NearbyDevice, files: List<LsFile>): Set<String>?

    /** The folder new files go to. */
    fun folder(): File

    fun progress(file: LsFile, bytes: Long) {}
    fun received(file: LsFile, saved: File) {}
    /** The transfer ended: all done, cancelled by the sender, or broken off. */
    fun finished(ok: Boolean) {}
}

class LsException(message: String, val code: Int = 0) : IOException(message)

/** This device's lasting LocalSend key and certificate, so other devices see the same fingerprint each time. */
class LsIdentity private constructor(val keyStore: KeyStore, val certificate: X509Certificate) {
    /** SHA-256 of the certificate, in lowercase hex, as LocalSend computes it. */
    val fingerprint: String = MessageDigest.getInstance("SHA-256").digest(certificate.encoded).joinToString("") { "%02x".format(it) }

    fun sslContext(): SSLContext {
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
        kmf.init(keyStore, PASS)
        return SSLContext.getInstance("TLS").apply { init(kmf.keyManagers, null, SecureRandom()) }
    }

    companion object {
        private val PASS = "localsend".toCharArray()

        /** Loads the identity kept in [file], or makes one and keeps it there. */
        @Synchronized
        fun load(file: File): LsIdentity {
            if (file.isFile) {
                try {
                    val store = KeyStore.getInstance("PKCS12")
                    file.inputStream().use { store.load(it, PASS) }
                    val cert = store.getCertificate("localsend") as X509Certificate
                    return LsIdentity(store, cert)
                } catch (_: Exception) {
                    file.delete()
                }
            }
            val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
            val name = X500Name("CN=LocalSend User")
            val now = System.currentTimeMillis()
            val holder = JcaX509v3CertificateBuilder(
                name, BigInteger(64, SecureRandom()), Date(now - 86_400_000L), Date(now + 10L * 365 * 86_400_000L), name, pair.public,
            ).build(JcaContentSignerBuilder("SHA256withRSA").build(pair.private))
            val cert = JcaX509CertificateConverter().getCertificate(holder)
            val store = KeyStore.getInstance("PKCS12").apply {
                load(null, null)
                setKeyEntry("localsend", pair.private, PASS, arrayOf(cert))
            }
            file.parentFile?.mkdirs()
            file.outputStream().use { store.store(it, PASS) }
            return LsIdentity(store, cert)
        }
    }
}

object LocalSend {
    const val PORT = 53317
    const val GROUP = "224.0.0.167"
    private const val API = "/api/localsend/v2"
    internal val json = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true }
    private val JSON_TYPE = "application/json".toMediaType()

    /** LocalSend devices use self-made certificates, so the client takes any; the fingerprint only tells devices apart. */
    private val trustAll = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    internal fun client(connectSeconds: Long = 5, readSeconds: Long = 60): OkHttpClient {
        val tls = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trustAll), SecureRandom()) }
        return OkHttpClient.Builder()
            .sslSocketFactory(tls.socketFactory, trustAll)
            .hostnameVerifier { _, _ -> true }
            .connectTimeout(connectSeconds, TimeUnit.SECONDS)
            .readTimeout(readSeconds, TimeUnit.SECONDS)
            .writeTimeout(readSeconds, TimeUnit.SECONDS)
            .build()
    }

    /** Introduces [me] to the device at [address]:[port] and returns what it says about itself, or null. */
    fun register(me: LsInfo, address: String, port: Int = PORT, https: Boolean = true, timeoutMs: Long = 1500): NearbyDevice? {
        val probe = NearbyDevice(address, LsInfo(alias = "", fingerprint = "", port = port, protocol = if (https) "https" else "http"))
        val http = client().newBuilder().callTimeout(timeoutMs, TimeUnit.MILLISECONDS).build()
        return try {
            http.newCall(
                Request.Builder().url("${probe.base}$API/register")
                    .post(json.encodeToString(me.copy(announce = null)).toRequestBody(JSON_TYPE)).build(),
            ).execute().use { response ->
                if (!response.isSuccessful) return null
                val info = json.decodeFromString<LsInfo>(response.body?.string().orEmpty())
                NearbyDevice(address, info.copy(port = port, protocol = probe.info.protocol))
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Sends [files] to [to]. [pin] answers a device that asks for one. [progress] gets the bytes sent so far
     * of all files together. Returns how many files the other side took; throws [LsException] when it refuses.
     */
    fun send(
        me: LsInfo,
        to: NearbyDevice,
        files: List<Outgoing>,
        pin: String? = null,
        cancelled: () -> Boolean = { false },
        progress: (Long) -> Unit = {},
    ): Int {
        val http = client(readSeconds = 120)
        val offered = files.mapIndexed { i, f -> LsFile(id = "f$i-" + UUID.randomUUID().toString().take(8), fileName = f.name, size = f.size, fileType = f.type) }
        val body = json.encodeToString(LsPrepare(me.copy(announce = null), offered.associateBy { it.id }))
        val pinPart = if (pin.isNullOrEmpty()) "" else "?pin=" + java.net.URLEncoder.encode(pin, "UTF-8")
        // The other side may wait for its owner to accept, so this call is given time.
        val prepared = http.newBuilder().readTimeout(5, TimeUnit.MINUTES).build().newCall(
            Request.Builder().url("${to.base}$API/prepare-upload$pinPart").post(body.toRequestBody(JSON_TYPE)).build(),
        ).execute().use { response ->
            when (response.code) {
                200 -> json.decodeFromString<LsPrepared>(response.body?.string().orEmpty())
                204 -> return 0
                401 -> throw LsException("${to.name} asks for a PIN", 401)
                403 -> throw LsException("${to.name} declined", 403)
                409 -> throw LsException("${to.name} is busy with another transfer", 409)
                else -> throw LsException("${to.name} answered ${response.code}", response.code)
            }
        }
        var sent = 0L
        var taken = 0
        try {
            for ((i, file) in files.withIndex()) {
                val id = offered[i].id
                val token = prepared.files[id] ?: continue
                if (cancelled()) throw LsException("Cancelled")
                val stream = object : RequestBody() {
                    override fun contentType() = "application/octet-stream".toMediaType()
                    override fun contentLength() = file.size
                    override fun writeTo(sink: BufferedSink) {
                        file.open().use { input ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                if (cancelled()) throw IOException("Cancelled")
                                val n = input.read(buffer)
                                if (n < 0) break
                                sink.write(buffer, 0, n)
                                sent += n
                                progress(sent)
                            }
                        }
                    }
                }
                val url = "${to.base}$API/upload?sessionId=${enc(prepared.sessionId)}&fileId=${enc(id)}&token=${enc(token)}"
                http.newCall(Request.Builder().url(url).post(stream).build()).execute().use { response ->
                    if (!response.isSuccessful) throw LsException("${to.name} stopped taking ${file.name} (${response.code})", response.code)
                }
                taken++
            }
        } catch (e: Exception) {
            runCatching {
                http.newCall(Request.Builder().url("${to.base}$API/cancel?sessionId=${enc(prepared.sessionId)}").post(ByteArray(0).toRequestBody()).build())
                    .execute().close()
            }
            throw if (e is LsException) e else LsException(if (cancelled()) "Cancelled" else e.message ?: "The transfer broke off")
        }
        return taken
    }

    private fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8")

    /** A file name from another device made safe: no way out of the receiving folder, no empty parts. */
    fun safeRelative(name: String): String {
        val parts = name.replace('\\', '/').split('/')
            .map { it.trim().replace(Regex("[\\u0000-\\u001f:*?\"<>|]"), "_") }
            .filter { it.isNotEmpty() && it != "." && it != ".." }
        return parts.joinToString("/").ifEmpty { "file" }
    }

    /** [wanted] inside [folder], or "name (2).ext" and so on when that is taken: nothing is ever overwritten. */
    fun freeFile(folder: File, wanted: String): File {
        val first = File(folder, wanted)
        if (!first.exists()) return first
        val parent = first.parentFile ?: folder
        val dot = first.name.lastIndexOf('.').takeIf { it > 0 } ?: first.name.length
        val stem = first.name.substring(0, dot)
        val ext = first.name.substring(dot)
        var n = 2
        while (true) {
            val f = File(parent, "$stem ($n)$ext")
            if (!f.exists()) return f
            n++
        }
    }

    internal fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}

/**
 * This device on the LocalSend network: it answers other devices, takes files sent to it (asking [inbox] first),
 * and keeps the list of [devices] it has seen. [identity] null means plain http.
 */
class LocalSendNode(
    alias: String,
    deviceModel: String?,
    private val identity: LsIdentity?,
    private val inbox: LsInbox,
    private val port: Int = LocalSend.PORT,
    private val onDevices: (List<NearbyDevice>) -> Unit = {},
) : Closeable {
    val me = LsInfo(
        alias = alias,
        deviceModel = deviceModel,
        deviceType = "mobile",
        fingerprint = identity?.fingerprint ?: UUID.randomUUID().toString().replace("-", ""),
        port = port,
        protocol = if (identity != null) "https" else "http",
    )
    private val seen = ConcurrentHashMap<String, NearbyDevice>()
    val devices: List<NearbyDevice> get() = seen.values.sortedBy { it.name.lowercase() }

    private var server: ServerSocket? = null
    private var multicast: MulticastSocket? = null
    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "localsend").apply { isDaemon = true } }
    @Volatile private var closed = false

    private class Session(val id: String, val from: String, val files: Map<String, LsFile>, val tokens: Map<String, String>) {
        val done = ConcurrentHashMap.newKeySet<String>()
        @Volatile var lastActive = System.currentTimeMillis()
    }
    @Volatile private var session: Session? = null
    private val sessionLock = Any()

    /** Opens the server and starts listening for other devices. Throws when the port is taken. */
    fun start(listenMulticast: Boolean = true) {
        val socket = identity?.sslContext()?.serverSocketFactory?.createServerSocket() ?: ServerSocket()
        socket.reuseAddress = true
        socket.bind(InetSocketAddress(port))
        server = socket
        thread(name = "localsend-accept", isDaemon = true) {
            while (!closed) {
                val client = try { socket.accept() } catch (_: IOException) { break }
                pool.execute { serve(client) }
            }
        }
        if (listenMulticast) startMulticast()
    }

    private fun startMulticast() {
        val group = InetAddress.getByName(LocalSend.GROUP)
        val socket = try {
            MulticastSocket(LocalSend.PORT).apply {
                reuseAddress = true
                joinAll(this, group)
            }
        } catch (_: Exception) {
            return
        }
        multicast = socket
        thread(name = "localsend-multicast", isDaemon = true) {
            val buffer = ByteArray(8192)
            while (!closed) {
                val packet = DatagramPacket(buffer, buffer.size)
                try { socket.receive(packet) } catch (_: IOException) { break }
                val text = String(packet.data, 0, packet.length, Charsets.UTF_8)
                val info = runCatching { LocalSend.json.decodeFromString<LsInfo>(text) }.getOrNull() ?: continue
                if (info.fingerprint == me.fingerprint) continue
                val address = packet.address.hostAddress ?: continue
                remember(NearbyDevice(address, info))
                if (info.announce == true) {
                    // Answer over http first, as LocalSend does; a multicast reply when that fails.
                    pool.execute {
                        val ok = LocalSend.register(me, address, info.port, info.protocol != "http") != null
                        if (!ok) sendMulticast(me.copy(announce = false))
                    }
                }
            }
        }
    }

    private fun joinAll(socket: MulticastSocket, group: InetAddress) {
        var joined = false
        for (face in NetworkInterface.getNetworkInterfaces().toList()) {
            val usable = runCatching { face.isUp && face.supportsMulticast() && !face.isLoopback }.getOrDefault(false)
            if (!usable || face.inetAddresses.toList().none { it is java.net.Inet4Address }) continue
            runCatching { socket.joinGroup(InetSocketAddress(group, LocalSend.PORT), face); joined = true }
        }
        if (!joined) socket.joinGroup(InetSocketAddress(group, LocalSend.PORT), null)
    }

    /** Tells every LocalSend device on the network that this one is here; they answer with themselves. */
    fun announce() {
        pool.execute { sendMulticast(me.copy(announce = true)) }
    }

    private fun sendMulticast(info: LsInfo) {
        val data = LocalSend.json.encodeToString(info).toByteArray()
        val group = InetAddress.getByName(LocalSend.GROUP)
        val socket = multicast
        try {
            if (socket != null) {
                socket.send(DatagramPacket(data, data.size, group, LocalSend.PORT))
            } else {
                MulticastSocket().use { it.send(DatagramPacket(data, data.size, group, LocalSend.PORT)) }
            }
        } catch (_: Exception) {
        }
    }

    /** The slow way, for networks that drop multicast: knock on every address of the local network. */
    fun sweep(addresses: List<String>) {
        for (address in addresses) {
            pool.execute {
                val found = LocalSend.register(me, address, LocalSend.PORT, true, 1200)
                    ?: LocalSend.register(me, address, LocalSend.PORT, false, 1200)
                if (found != null && found.info.fingerprint != me.fingerprint) remember(found)
            }
        }
    }

    fun forgetDevices() {
        seen.clear()
        onDevices(devices)
    }

    private fun remember(device: NearbyDevice) {
        seen[device.info.fingerprint.ifEmpty { device.address }] = device
        onDevices(devices)
    }

    // ---- The server ----

    private class Req(val method: String, val path: String, val query: Map<String, String>, val headers: Map<String, String>, val body: InputStream)

    private fun serve(socket: Socket) {
        socket.use {
            socket.soTimeout = 120_000
            val input = BufferedInputStream(socket.getInputStream(), 64 * 1024)
            val output = socket.getOutputStream()
            while (!closed) {
                val req = try { readRequest(input, socket) } catch (_: Exception) { null } ?: return
                val keep = !req.headers["connection"].equals("close", ignoreCase = true)
                try {
                    handle(req, socket, output)
                } catch (_: Exception) {
                    return
                }
                // Whatever of the body the handler didn't read is skipped, so the next request starts in the right place.
                try { while (req.body.read(SKIP) >= 0) Unit } catch (_: IOException) { return }
                if (!keep) return
            }
        }
    }

    private fun readRequest(input: InputStream, socket: Socket): Req? {
        val line = readLine(input) ?: return null
        val parts = line.split(' ')
        if (parts.size < 2) return null
        val headers = HashMap<String, String>()
        while (true) {
            val h = readLine(input) ?: return null
            if (h.isEmpty()) break
            val colon = h.indexOf(':')
            if (colon > 0) headers[h.substring(0, colon).trim().lowercase()] = h.substring(colon + 1).trim()
        }
        val target = parts[1]
        val q = target.indexOf('?')
        val path = if (q >= 0) target.substring(0, q) else target
        val query = if (q < 0) emptyMap() else target.substring(q + 1).split('&').filter { it.isNotEmpty() }.associate {
            val eq = it.indexOf('=')
            if (eq < 0) URLDecoder.decode(it, "UTF-8") to ""
            else URLDecoder.decode(it.substring(0, eq), "UTF-8") to URLDecoder.decode(it.substring(eq + 1), "UTF-8")
        }
        val body: InputStream = when {
            headers["transfer-encoding"]?.contains("chunked", ignoreCase = true) == true -> ChunkedInput(input)
            else -> LimitedInput(input, headers["content-length"]?.toLongOrNull() ?: 0L)
        }
        return Req(parts[0].uppercase(), path, query, headers, body)
    }

    private fun handle(req: Req, socket: Socket, out: OutputStream) {
        val from = socket.inetAddress.hostAddress ?: ""
        val api = req.path.removePrefix("/api/localsend/v2").removePrefix("/api/localsend/v1")
        when {
            api == "/info" -> respond(out, 200, LocalSend.json.encodeToString(me.copy(announce = null)))
            api == "/register" && req.method == "POST" -> {
                val info = runCatching { LocalSend.json.decodeFromString<LsInfo>(readText(req.body)) }.getOrNull()
                if (info == null) return respond(out, 400, "")
                if (info.fingerprint != me.fingerprint) remember(NearbyDevice(from, info))
                respond(out, 200, LocalSend.json.encodeToString(me.copy(announce = null)))
            }
            api == "/prepare-upload" && req.method == "POST" -> prepare(req, from, out)
            api == "/upload" && req.method == "POST" -> upload(req, from, out)
            api == "/cancel" && req.method == "POST" -> {
                val s = session
                if (s != null && (req.query["sessionId"] == null || req.query["sessionId"] == s.id)) endSession(ok = false)
                respond(out, 200, "")
            }
            else -> respond(out, 404, "")
        }
    }

    private fun prepare(req: Req, from: String, out: OutputStream) {
        val asked = runCatching { LocalSend.json.decodeFromString<LsPrepare>(readText(req.body)) }.getOrNull()
            ?: return respond(out, 400, "")
        synchronized(sessionLock) {
            val busy = session
            // A transfer that has gone quiet for two minutes is given up.
            if (busy != null && System.currentTimeMillis() - busy.lastActive < 120_000) return respond(out, 409, "")
            if (busy != null) endSession(ok = false)
            // Holds the place while the person decides.
            session = Session("asking", from, emptyMap(), emptyMap())
        }
        val device = NearbyDevice(from, asked.info)
        if (asked.info.fingerprint != me.fingerprint) remember(device)
        val chosen = try {
            inbox.decide(device, asked.files.values.toList())
        } catch (_: Exception) {
            null
        }
        if (chosen == null) {
            synchronized(sessionLock) { session = null }
            return respond(out, 403, "")
        }
        val take = asked.files.filterKeys { it in chosen }
        if (take.isEmpty()) {
            synchronized(sessionLock) { session = null }
            return respond(out, 204, "")
        }
        val tokens = take.keys.associateWith { UUID.randomUUID().toString() }
        val s = Session(UUID.randomUUID().toString(), from, take, tokens)
        synchronized(sessionLock) { session = s }
        respond(out, 200, LocalSend.json.encodeToString(LsPrepared(s.id, tokens)))
    }

    private fun upload(req: Req, from: String, out: OutputStream) {
        val s = session
        val fileId = req.query["fileId"]
        if (s == null || req.query["sessionId"] != s.id || fileId == null) return respond(out, if (s == null) 409 else 400, "")
        if (s.tokens[fileId] != req.query["token"] || s.from != from) return respond(out, 403, "")
        val file = s.files.getValue(fileId)
        val folder = inbox.folder()
        val target = synchronized(sessionLock) {
            LocalSend.freeFile(folder, LocalSend.safeRelative(file.fileName)).also { f ->
                f.parentFile?.mkdirs()
                f.createNewFile() // keeps the name taken while the data comes in
            }
        }
        val part = File(target.parentFile, ".${target.name}.part")
        var ok = false
        try {
            part.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                var lastReport = 0L
                while (true) {
                    val n = req.body.read(buffer)
                    if (n < 0) break
                    output.write(buffer, 0, n)
                    total += n
                    s.lastActive = System.currentTimeMillis()
                    if (total - lastReport >= 256 * 1024) {
                        lastReport = total
                        inbox.progress(file, total)
                    }
                    if (session !== s) throw IOException("Cancelled")
                }
                inbox.progress(file, total)
                if (file.size >= 0 && total != file.size) throw IOException("Got $total of ${file.size} bytes")
            }
            val expected = file.sha256
            if (expected != null && !LocalSend.sha256Hex(part).equals(expected, ignoreCase = true)) {
                respond(out, 422, "")
                return
            }
            if (!part.renameTo(target)) {
                target.delete()
                if (!part.renameTo(target)) throw IOException("Couldn't save ${target.name}")
            }
            ok = true
            inbox.received(file, target)
            s.done += fileId
            respond(out, 200, "")
            if (s.done.size == s.files.size) endSession(ok = true, of = s)
        } catch (e: IOException) {
            runCatching { respond(out, 500, "") }
            throw e
        } finally {
            if (!ok) {
                part.delete()
                if (target.length() == 0L) target.delete()
            }
        }
    }

    private fun endSession(ok: Boolean, of: Session? = null) {
        synchronized(sessionLock) {
            val s = session ?: return
            if (of != null && of !== s) return
            session = null
        }
        inbox.finished(ok)
    }

    private fun respond(out: OutputStream, code: Int, body: String) {
        val bytes = body.toByteArray()
        val reason = when (code) { 200 -> "OK"; 204 -> "No Content"; 400 -> "Bad Request"; 403 -> "Forbidden"; 404 -> "Not Found"; 409 -> "Conflict"; 422 -> "Unprocessable Entity"; else -> "Error" }
        val head = buildString {
            append("HTTP/1.1 $code $reason\r\n")
            if (bytes.isNotEmpty()) append("Content-Type: application/json\r\n")
            append("Content-Length: ${bytes.size}\r\n\r\n")
        }
        out.write(head.toByteArray())
        out.write(bytes)
        out.flush()
    }

    private fun readText(input: InputStream): String {
        val bytes = input.readNBytes(4 * 1024 * 1024)
        return String(bytes, Charsets.UTF_8)
    }

    override fun close() {
        closed = true
        runCatching { server?.close() }
        runCatching { multicast?.close() }
        if (session != null) endSession(ok = false)
        pool.shutdownNow()
    }

    private companion object {
        val SKIP = ByteArray(8192)

        fun readLine(input: InputStream): String? {
            val sb = StringBuilder()
            while (true) {
                val c = input.read()
                if (c < 0) return if (sb.isEmpty()) null else sb.toString()
                if (c == '\n'.code) return sb.toString().trimEnd('\r')
                if (sb.length > 16_384) throw IOException("Header too long")
                sb.append(c.toChar())
            }
        }
    }

    private class LimitedInput(private val input: InputStream, private var left: Long) : InputStream() {
        override fun read(): Int {
            if (left <= 0) return -1
            val c = input.read()
            if (c >= 0) left-- else left = 0
            return c
        }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (left <= 0) return -1
            val n = input.read(b, off, minOf(len.toLong(), left).toInt())
            if (n < 0) { left = 0; return -1 }
            left -= n
            return n
        }
    }

    private class ChunkedInput(private val input: InputStream) : InputStream() {
        private var left = 0L
        private var ended = false
        private fun next(): Boolean {
            if (ended) return false
            if (left == 0L) {
                var line = readLine(input) ?: return false.also { ended = true }
                if (line.isEmpty()) line = readLine(input) ?: return false.also { ended = true }
                left = line.substringBefore(';').trim().toLong(16)
                if (left == 0L) {
                    while (true) { val t = readLine(input) ?: break; if (t.isEmpty()) break }
                    ended = true
                    return false
                }
            }
            return true
        }
        override fun read(): Int {
            if (!next()) return -1
            val c = input.read()
            if (c >= 0) left--
            return c
        }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (!next()) return -1
            val n = input.read(b, off, minOf(len.toLong(), left).toInt())
            if (n < 0) { ended = true; return -1 }
            left -= n
            return n
        }
    }
}

package app.strata.net

import app.strata.vfs.FileEntry
import app.strata.vfs.FileSystemException
import app.strata.vfs.Paths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.w3c.dom.Element
import java.io.InputStream
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.net.URI
import java.util.concurrent.TimeUnit
import javax.xml.parsers.DocumentBuilderFactory

/** A media server (DLNA / UPnP) found on the local network. */
data class MediaServer(
    val name: String,
    /** Where its description lives, e.g. "http://192.168.1.5:8200/rootDesc.xml". */
    val location: String,
    /** Its own lasting name ("uuid:…"), which stays the same when its address or port changes. */
    val udn: String,
    /** The address browsing requests are sent to. */
    val control: String,
)

/** One thing in a media server's library. */
internal data class DlnaItem(
    val id: String,
    val title: String,
    val folder: Boolean,
    val url: String = "",
    val size: Long = 0,
    val mime: String = "",
    val date: Long = 0,
    val thumb: String = "",
)

/** Finds media servers and reads their descriptions and libraries. */
object Dlna {
    private const val SEARCH = "urn:schemas-upnp-org:device:MediaServer:1"
    private const val DIRECTORY = "urn:schemas-upnp-org:service:ContentDirectory:1"
    private val SOAP = "text/xml; charset=\"utf-8\"".toMediaType()

    internal val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()

    /**
     * Asks the network who is a media server and waits [waitMs] for answers; each is passed to [onFound]
     * as soon as its description has been read. [target] is the usual group address, replaced in tests.
     */
    suspend fun find(
        waitMs: Int = 3500,
        target: InetSocketAddress = InetSocketAddress("239.255.255.250", 1900),
        onFound: (MediaServer) -> Unit = {},
    ): List<MediaServer> = withContext(Dispatchers.IO) {
        val out = ArrayList<MediaServer>()
        for (location in whoIs(SEARCH, waitMs, target)) {
            val server = runCatching { describe(location) }.getOrNull() ?: continue
            if (out.none { it.udn == server.udn }) {
                out += server
                onFound(server)
            }
        }
        out.sortedBy { it.name.lowercase() }
    }

    /** Where the devices of the kind [search] on this network describe themselves. */
    internal fun whoIs(search: String, waitMs: Int, target: InetSocketAddress): Set<String> {
        val locations = LinkedHashSet<String>()
        val ask = ("M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: $search\r\n\r\n").toByteArray()
        runCatching {
            DatagramSocket().use { socket ->
                socket.soTimeout = 400
                // Asked three times: one lost packet shouldn't hide a server.
                repeat(3) { socket.send(DatagramPacket(ask, ask.size, target)) }
                val until = System.currentTimeMillis() + waitMs
                val buffer = ByteArray(2048)
                while (System.currentTimeMillis() < until) {
                    val packet = DatagramPacket(buffer, buffer.size)
                    try {
                        socket.receive(packet)
                    } catch (_: SocketTimeoutException) {
                        continue
                    }
                    locationOf(String(packet.data, 0, packet.length))?.let { locations += it }
                }
            }
        }
        return locations
    }

    internal fun locationOf(answer: String): String? =
        answer.lineSequence().firstOrNull { it.startsWith("location:", ignoreCase = true) }?.substringAfter(':')?.trim()?.takeIf { it.startsWith("http") }

    /** Reads a server's description; null when it has no library to browse. */
    fun describe(location: String): MediaServer? {
        val text = http.newCall(Request.Builder().url(location).build()).execute().use { r ->
            if (!r.isSuccessful) throw FileSystemException("The media server answered ${r.code}")
            r.body?.string().orEmpty()
        }
        return parseDescription(location, text)
    }

    internal fun parseDescription(location: String, xml: String): MediaServer? {
        val doc = parse(xml)
        val base = doc.getElementsByTagNameNS("*", "URLBase").item(0)?.textContent?.trim().takeUnless { it.isNullOrEmpty() } ?: location
        val services = doc.getElementsByTagNameNS("*", "service")
        for (i in 0 until services.length) {
            val service = services.item(i) as Element
            if (service.child("serviceType") != DIRECTORY) continue
            val control = service.child("controlURL") ?: continue
            // The device this service belongs to carries the name; fall back to the first one.
            val device = generateSequence(service.parentNode) { it.parentNode }.filterIsInstance<Element>().firstOrNull { it.localName == "device" }
            val name = device?.child("friendlyName") ?: doc.getElementsByTagNameNS("*", "friendlyName").item(0)?.textContent
            val udn = device?.child("UDN") ?: doc.getElementsByTagNameNS("*", "UDN").item(0)?.textContent
            return MediaServer(
                name = name?.trim().takeUnless { it.isNullOrEmpty() } ?: URI(location).host,
                location = location,
                udn = udn?.trim().orEmpty(),
                control = URI(base).resolve(control.trim()).toString(),
            )
        }
        return null
    }

    /** Everything directly inside the library folder [id] ("0" is the top), asked for in pages. */
    internal fun browse(control: String, id: String): List<DlnaItem> {
        val out = ArrayList<DlnaItem>()
        var start = 0
        while (true) {
            val body = """<?xml version="1.0" encoding="utf-8"?>
<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/"><s:Body>
<u:Browse xmlns:u="$DIRECTORY"><ObjectID>${escape(id)}</ObjectID><BrowseFlag>BrowseDirectChildren</BrowseFlag><Filter>*</Filter>
<StartingIndex>$start</StartingIndex><RequestedCount>200</RequestedCount><SortCriteria></SortCriteria></u:Browse></s:Body></s:Envelope>"""
            val request = Request.Builder().url(control)
                .header("SOAPACTION", "\"$DIRECTORY#Browse\"")
                .post(body.toRequestBody(SOAP)).build()
            val answer = http.newCall(request).execute().use { r ->
                val text = r.body?.string().orEmpty()
                if (!r.isSuccessful) {
                    val why = runCatching { parse(text).getElementsByTagNameNS("*", "errorDescription").item(0)?.textContent }.getOrNull()
                    throw FileSystemException("The media server refused: ${why ?: "error ${r.code}"}")
                }
                text
            }
            val doc = parse(answer)
            val result = doc.getElementsByTagName("Result").item(0)?.textContent.orEmpty()
            val returned = doc.getElementsByTagName("NumberReturned").item(0)?.textContent?.trim()?.toIntOrNull() ?: 0
            val total = doc.getElementsByTagName("TotalMatches").item(0)?.textContent?.trim()?.toIntOrNull() ?: 0
            out += parseItems(result, control)
            start += returned
            if (returned == 0 || (total in 1..start) || start >= 20_000) break
        }
        return out
    }

    internal fun parseItems(didl: String, base: String): List<DlnaItem> {
        if (didl.isBlank()) return emptyList()
        val root = parse(didl).documentElement
        val out = ArrayList<DlnaItem>()
        var node = root.firstChild
        while (node != null) {
            val e = node as? Element
            node = node.nextSibling
            if (e == null) continue
            val id = e.getAttribute("id")
            val title = e.child("title")?.trim().orEmpty().ifEmpty { id }
            when (e.localName) {
                "container" -> out += DlnaItem(id, title, folder = true)
                "item" -> {
                    // The first address is the file itself; later ones are the server's re-encoded copies.
                    val res = e.children("res").firstOrNull { it.textContent.trim().startsWith("http") || !it.textContent.contains("://") } ?: continue
                    val mime = res.getAttribute("protocolInfo").split(':').getOrNull(2).orEmpty().takeIf { '/' in it }.orEmpty()
                    out += DlnaItem(
                        id = id, title = title, folder = false,
                        url = URI(base).resolve(res.textContent.trim().replace(" ", "%20")).toString(),
                        size = res.getAttribute("size").toLongOrNull() ?: 0,
                        mime = mime,
                        date = e.child("date")?.let(::dateOf) ?: 0,
                        thumb = e.child("albumArtURI")?.trim().orEmpty(),
                    )
                }
            }
        }
        return out
    }

    private fun dateOf(text: String): Long = runCatching {
        val t = text.trim()
        val pattern = if (t.length >= 19) "yyyy-MM-dd'T'HH:mm:ss" else "yyyy-MM-dd"
        java.text.SimpleDateFormat(pattern, java.util.Locale.US).parse(t.take(if (t.length >= 19) 19 else 10))?.time ?: 0
    }.getOrDefault(0)

    internal fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    internal fun parse(xml: String) = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        // Nothing outside the text itself is ever fetched or expanded.
        runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        isExpandEntityReferences = false
    }.newDocumentBuilder().parse(xml.trim().byteInputStream())

    private fun Element.children(name: String): List<Element> {
        val out = ArrayList<Element>()
        var n = firstChild
        while (n != null) {
            if (n is Element && n.localName == name) out += n
            n = n.nextSibling
        }
        return out
    }

    internal fun Element.child(name: String): String? = children(name).firstOrNull()?.textContent

    /** The file ending for a kind of media, for titles that carry none. */
    internal fun endingFor(mime: String): String = when (mime.lowercase().substringBefore(';')) {
        "audio/mpeg", "audio/mp3" -> "mp3"
        "audio/mp4", "audio/x-m4a", "audio/m4a" -> "m4a"
        "audio/flac", "audio/x-flac" -> "flac"
        "audio/ogg", "application/ogg" -> "ogg"
        "audio/wav", "audio/x-wav", "audio/wave" -> "wav"
        "audio/aac" -> "aac"
        "audio/x-ms-wma" -> "wma"
        "audio/opus" -> "opus"
        "video/mp4" -> "mp4"
        "video/x-matroska" -> "mkv"
        "video/x-msvideo", "video/avi" -> "avi"
        "video/quicktime" -> "mov"
        "video/mpeg" -> "mpg"
        "video/webm" -> "webm"
        "video/x-ms-wmv" -> "wmv"
        "video/mp2t", "video/vnd.dlna.mpeg-tts" -> "ts"
        "video/3gpp" -> "3gp"
        "video/x-flv" -> "flv"
        "image/jpeg" -> "jpg"
        "image/png" -> "png"
        "image/gif" -> "gif"
        "image/webp" -> "webp"
        "image/bmp" -> "bmp"
        "image/heic" -> "heic"
        else -> ""
    }
}

/**
 * A media server's library as folders and files. Nothing can be changed there: DLNA only lets a library
 * be looked through and played or copied from. [NetConfig.host] and port are the server, share the path
 * browsing requests go to, domain the server's lasting name, used to find it again when its port changes.
 */
class DlnaFileSystem(config: NetConfig) : RemoteFileSystem(config) {
    @Volatile private var control: String = "http://${config.host}:${config.effectivePort}/${config.share.trimStart('/')}"
    private val ids = java.util.concurrent.ConcurrentHashMap<String, String>().apply { put("/", "0") }
    private val items = java.util.concurrent.ConcurrentHashMap<String, DlnaItem>()
    private val listed = java.util.concurrent.ConcurrentHashMap<String, List<FileEntry>>()

    private fun no(): Nothing = throw FileSystemException("${config.name} is a media library: it can be played and copied from, not changed.")

    /** Browses, and when the server has moved to another port since it was saved, finds it again once. */
    private fun browse(id: String): List<DlnaItem> = try {
        Dlna.browse(control, id)
    } catch (e: FileSystemException) {
        throw e
    } catch (e: java.io.IOException) {
        val again = if (config.domain.isEmpty()) null else kotlinx.coroutines.runBlocking { Dlna.find(2500) }.firstOrNull { it.udn == config.domain }
        if (again == null || again.control == control) throw e
        control = again.control
        Dlna.browse(control, id)
    }

    private fun load(path: String): List<FileEntry> {
        val p = Paths.normalize(path)
        val id = ids[p] ?: run {
            // Not seen yet (opened from a bookmark, say): walk down from the top.
            if (p == "/") "0" else {
                load(Paths.parent(p) ?: "/")
                ids[p] ?: throw FileSystemException("${Paths.name(p)} is no longer in ${config.name}")
            }
        }
        val used = HashSet<String>()
        val out = ArrayList<FileEntry>()
        for (item in browse(id)) {
            var name = item.title.replace('/', '∕').replace('\u0000', ' ').trim().ifEmpty { "Untitled" }
            if (!item.folder) {
                val ending = Dlna.endingFor(item.mime)
                if (ending.isNotEmpty() && !name.endsWith(".$ending", ignoreCase = true) && name.substringAfterLast('.', "").let { it.isEmpty() || it.length > 5 || ' ' in it }) name += ".$ending"
            }
            // Libraries may hold two things with one title; each still needs a path of its own.
            if (!used.add(name.lowercase())) {
                val stem = if (item.folder) name else name.substringBeforeLast('.', name)
                val tail = if (item.folder || '.' !in name) "" else "." + name.substringAfterLast('.')
                var n = 2
                while (!used.add("$stem ($n)$tail".lowercase())) n++
                name = "$stem ($n)$tail"
            }
            val child = Paths.join(p, name)
            if (item.folder) ids[child] = item.id else items[child] = item
            out += FileEntry(child, name, isDirectory = item.folder, size = item.size, lastModified = item.date)
        }
        listed[p] = out
        return out
    }

    override suspend fun list(path: String): List<FileEntry> = io { load(remote(path)).map { it.copy(path = local(it.path)) } }

    /** Paths are kept as the server's; shown ones leave the start folder off. */
    private fun local(serverPath: String): String = if (base == "/") serverPath else serverPath.removePrefix(base).ifEmpty { "/" }

    override suspend fun stat(path: String): FileEntry? = io {
        val p = remote(path)
        if (p == "/") return@io rootEntry()
        val parent = Paths.parent(p) ?: "/"
        (listed[parent] ?: runCatching { load(parent) }.getOrNull())?.firstOrNull { it.path == p }?.let { it.copy(path = local(it.path)) }
    }

    override fun openInput(path: String): InputStream = guarded {
        val p = remote(path)
        val item = items[p] ?: run { runCatching { load(Paths.parent(p) ?: "/") }; items[p] } ?: throw FileSystemException("${Paths.name(p)} is no longer in ${config.name}")
        val response = Dlna.http.newCall(Request.Builder().url(item.url).build()).execute()
        if (!response.isSuccessful) {
            response.close()
            throw FileSystemException("${config.name} would not send ${Paths.name(p)} (error ${response.code})")
        }
        val body = response.body ?: throw FileSystemException("${config.name} sent nothing")
        object : java.io.FilterInputStream(body.byteStream()) {
            override fun close() { super.close(); response.close() }
        }
    }

    override suspend fun thumbnail(path: String, px: Int): ByteArray? = io {
        val thumb = items[remote(path)]?.thumb?.takeIf { it.startsWith("http") } ?: return@io null
        Dlna.http.newCall(Request.Builder().url(thumb).build()).execute().use { r ->
            if (r.isSuccessful) r.body?.bytes()?.takeIf { it.size in 1..2_000_000 } else null
        }
    }

    override suspend fun createDirectory(parent: String, name: String): FileEntry = no()
    override suspend fun createFile(parent: String, name: String): FileEntry = no()
    override suspend fun rename(path: String, newName: String): FileEntry = no()
    override suspend fun moveFast(source: String, targetPath: String): Boolean = false
    override suspend fun delete(path: String) = no()
    override fun openOutput(path: String): OutputStream = no()
    override fun close() = Unit
}

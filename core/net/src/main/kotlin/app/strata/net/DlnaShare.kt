package app.strata.net

import java.io.Closeable
import java.io.File
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.URLDecoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

/**
 * A media server (DLNA) over one folder: televisions and players on the same network find it by themselves and
 * play its videos, music and photos. Only looking and playing: nothing can be changed, other kinds of files are
 * never shown, and neither are hidden folders or ones marked .nomedia. DLNA knows no passwords.
 */
class DlnaShare(
    private val settings: ShareSettings,
    private val name: String,
    /** Its lasting id, so a television recognises it next time. */
    private val uuid: String,
    private val findPort: Int = 1900,
) : Closeable {
    private val tree = settings.tree()
    private val root = tree.top
    private var finder: Closeable? = null

    private val server = object : HttpShare(settings.copy(user = "", password = "", readOnly = true), name) {
        override fun handle(request: Request): Reply = answer(this, request)
    }

    val isRunning: Boolean get() = server.isRunning

    fun start() {
        if (isRunning) return
        server.start()
        finder = runCatching { Announcer() }.getOrNull()
    }

    override fun close() {
        runCatching { finder?.close() }
        finder = null
        server.close()
    }

    // ---- What a player asks for ----

    private fun answer(http: HttpShare, request: HttpShare.Request): HttpShare.Reply {
        fun xml(text: String, code: Int = 200) = HttpShare.Reply(code, bytes = text.toByteArray()).apply {
            headers["Content-Type"] = "text/xml; charset=\"utf-8\""
            headers["Ext"] = ""
        }
        val reading = request.method == "GET" || request.method == "HEAD"
        return when {
            reading && request.path == "/device.xml" -> xml(device())
            reading && request.path == "/library.xml" -> xml(LIBRARY)
            reading && request.path == "/connection.xml" -> xml(CONNECTION)
            request.method == "POST" && request.path.startsWith("/control/") -> {
                val action = request.headers["soapaction"].orEmpty().trim('"', ' ').substringAfter('#')
                val service = if (request.path == "/control/library") "ContentDirectory" else "ConnectionManager"
                val body = String(request.body.readNBytesUpTo(64 * 1024))
                val host = request.headers["host"].orEmpty().filter { it.isLetterOrDigit() || it in ".:-[]" }
                val out = respond(action, body, host)
                if (out == null) xml(fault(401, "Invalid Action"), 500)
                else if (out.isFailure) xml(fault(701, "No such object"), 500)
                else xml("$ENVELOPE<u:${action}Response xmlns:u=\"urn:schemas-upnp-org:service:$service:1\">${out.getOrThrow()}</u:${action}Response></s:Body></s:Envelope>")
            }
            // Changes are not announced; players look again when a folder is opened.
            request.method == "SUBSCRIBE" -> HttpShare.Reply(200).apply { headers["SID"] = "uuid:$uuid"; headers["TIMEOUT"] = "Second-1800" }
            request.method == "UNSUBSCRIBE" -> HttpShare.Reply(200)
            reading && request.path.startsWith("/media/") -> {
                val file = fileOf(request.path.removePrefix("/media/"))
                val mime = file?.takeIf { it.isFile }?.let(::mimeOf) ?: return http.text(404, "Not found")
                http.get(request, file).apply {
                    headers["Content-Type"] = mime
                    headers["transferMode.dlna.org"] = if (mime.startsWith("image/")) "Interactive" else "Streaming"
                    headers["contentFeatures.dlna.org"] = FEATURES
                }
            }
            else -> http.text(404, "Not found")
        }
    }

    private fun java.io.InputStream.readNBytesUpTo(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (out.size() < limit) {
            val n = read(buffer, 0, minOf(buffer.size, limit - out.size()))
            if (n < 0) break
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }

    /** The answer's inside; null for a question it doesn't know, a failure when the thing asked about isn't there. */
    private fun respond(action: String, body: String, host: String): Result<String>? = when (action) {
        "Browse" -> runCatching { browse(body, host) }
        "GetSystemUpdateID" -> Result.success("<Id>1</Id>")
        "GetSearchCapabilities" -> Result.success("<SearchCaps></SearchCaps>")
        "GetSortCapabilities" -> Result.success("<SortCaps></SortCaps>")
        "GetProtocolInfo" -> Result.success("<Source>${TYPES.values.distinct().joinToString(",") { "http-get:*:$it:*" }}</Source><Sink></Sink>")
        "GetCurrentConnectionIDs" -> Result.success("<ConnectionIDs>0</ConnectionIDs>")
        "GetCurrentConnectionInfo" -> Result.success(
            "<RcsID>-1</RcsID><AVTransportID>-1</AVTransportID><ProtocolInfo></ProtocolInfo><PeerConnectionManager></PeerConnectionManager>" +
                "<PeerConnectionID>-1</PeerConnectionID><Direction>Output</Direction><Status>OK</Status>",
        )
        else -> null
    }

    private fun browse(body: String, host: String): String {
        fun field(tag: String) = Regex("<(?:\\w+:)?$tag(?:\\s[^>]*)?>([^<]*)<").find(body)?.groupValues?.get(1)?.trim().orEmpty()
        val id = field("ObjectID").replace("&amp;", "&").ifEmpty { "0" }
        val file = fileOf(if (id == "0") "" else decode(id)) ?: throw java.io.FileNotFoundException()
        val all = if (field("BrowseFlag") == "BrowseMetadata") listOf(file) else {
            if (!file.isDirectory) throw java.io.FileNotFoundException()
            inside(file)
        }
        val from = (field("StartingIndex").toIntOrNull() ?: 0).coerceIn(0, all.size)
        val count = (field("RequestedCount").toIntOrNull() ?: 0).let { if (it <= 0) all.size else it }
        val part = all.drop(from).take(count)
        val didl = buildString {
            append("<DIDL-Lite xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\" xmlns:dc=\"http://purl.org/dc/elements/1.1/\" xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\">")
            part.forEach { append(describe(it, host)) }
            append("</DIDL-Lite>")
        }
        return "<Result>${esc(didl)}</Result><NumberReturned>${part.size}</NumberReturned><TotalMatches>${all.size}</TotalMatches><UpdateID>1</UpdateID>"
    }

    private fun describe(file: File, host: String): String {
        val id = idOf(file)
        val parent = if (file == root) "-1" else tree.pathOf(file).substringBeforeLast('/').let { up -> if (up.isEmpty()) "0" else idOf(up) }
        val title = esc(if (file == root) name else if (file.isDirectory) tree.nameOf(file) else file.nameWithoutExtension)
        if (file.isDirectory) return "<container id=\"$id\" parentID=\"$parent\" restricted=\"1\"><dc:title>$title</dc:title><upnp:class>object.container.storageFolder</upnp:class></container>"
        val mime = mimeOf(file).orEmpty()
        val kind = when (mime.substringBefore('/')) { "video" -> "videoItem"; "audio" -> "audioItem.musicTrack"; else -> "imageItem.photo" }
        val date = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).format(Date(file.lastModified()))
        // The ending stays on the address, because some players go by it.
        return "<item id=\"$id\" parentID=\"$parent\" restricted=\"1\"><dc:title>$title</dc:title><dc:date>$date</dc:date><upnp:class>object.item.$kind</upnp:class>" +
            "<res protocolInfo=\"http-get:*:$mime:$FEATURES\" size=\"${file.length()}\">http://$host/media/$id</res></item>"
    }

    /** What is shown inside [folder]: other folders first, then its media, by name. */
    private fun inside(folder: File): List<File> = tree.children(folder)
        .filter { if (it.isDirectory) open(it) else !it.name.startsWith(".") && it.isFile && mimeOf(it) != null }
        .sortedWith(compareBy({ !it.isDirectory }, { tree.nameOf(it).lowercase() }))

    private fun open(folder: File) = !folder.name.startsWith(".") && !File(folder, ".nomedia").exists()

    /** The file or folder at [path] under the shared folder, or null when it is outside, hidden or not there. */
    private fun fileOf(path: String): File? {
        val file = tree.find(path) ?: return null
        val real = runCatching { file.canonicalFile }.getOrNull() ?: return null
        if (!real.exists()) return null
        // Both the way there and where it really is must be open, so a link can't lead into a hidden folder.
        for (start in listOf(file, real)) {
            var at: File? = start
            // A shared folder itself was chosen by the owner, so only what lies below it is judged.
            while (at != null && !tree.fixed(at)) {
                if (if (at.isDirectory) !open(at) else at.name.startsWith(".")) return null
                at = at.parentFile
            }
        }
        return file
    }

    /** Its path under the shared folder, safe inside an address and in XML. The folder itself is "0". */
    private fun idOf(file: File): String =
        if (file == root) "0" else idOf(tree.pathOf(file))

    private fun idOf(path: String): String = path.trim('/').split('/').joinToString("/") { HttpShare.encode(it) }

    private fun decode(id: String) = runCatching { URLDecoder.decode(id.replace("+", "%2B"), "UTF-8") }.getOrDefault(id)
    private fun mimeOf(file: File): String? = TYPES[file.extension.lowercase(Locale.ROOT)]

    private fun device() = "<?xml version=\"1.0\" encoding=\"utf-8\"?><root xmlns=\"urn:schemas-upnp-org:device-1-0\"><specVersion><major>1</major><minor>0</minor></specVersion>" +
        "<device><dlna:X_DLNADOC xmlns:dlna=\"urn:schemas-dlna-org:device-1-0\">DMS-1.50</dlna:X_DLNADOC><deviceType>$DEVICE</deviceType><friendlyName>${esc(name)}</friendlyName>" +
        "<manufacturer>Strata</manufacturer><modelName>Strata</modelName><modelNumber>1</modelNumber><UDN>uuid:$uuid</UDN><serviceList>" +
        "<service><serviceType>${SERVICES[0]}</serviceType><serviceId>urn:upnp-org:serviceId:ContentDirectory</serviceId><SCPDURL>/library.xml</SCPDURL><controlURL>/control/library</controlURL><eventSubURL>/events/library</eventSubURL></service>" +
        "<service><serviceType>${SERVICES[1]}</serviceType><serviceId>urn:upnp-org:serviceId:ConnectionManager</serviceId><SCPDURL>/connection.xml</SCPDURL><controlURL>/control/connection</controlURL><eventSubURL>/events/connection</eventSubURL></service>" +
        "</serviceList></device></root>"

    // ---- Being found ----

    /** Answers "who is a media server?" on the network, and says hello and goodbye. */
    private inner class Announcer : Closeable {
        private val group = InetAddress.getByName("239.255.255.250")
        private val socket = MulticastSocket(null).apply { reuseAddress = true; bind(InetSocketAddress(findPort)) }
        private val faces = NetworkInterface.getNetworkInterfaces().toList().filter { f ->
            runCatching { f.isUp && !f.isLoopback && f.supportsMulticast() && f.inetAddresses.toList().any { it is Inet4Address && it.isSiteLocalAddress } }.getOrDefault(false)
        }.filter { runCatching { socket.joinGroup(InetSocketAddress(group, findPort), it) }.isSuccess }
        private val names = listOf("upnp:rootdevice", "uuid:$uuid", DEVICE) + SERVICES

        init {
            thread(name = "dlna-find", isDaemon = true) {
                val buffer = ByteArray(2048)
                while (!socket.isClosed) {
                    val packet = DatagramPacket(buffer, buffer.size)
                    try { socket.receive(packet) } catch (_: java.io.IOException) { if (socket.isClosed) break else continue }
                    runCatching { reply(String(packet.data, 0, packet.length), packet.socketAddress as InetSocketAddress) }
                }
            }
            thread(name = "dlna-hello", isDaemon = true) {
                // Often enough that a television switched on later still hears it before the last hello runs out.
                while (!socket.isClosed) {
                    say("ssdp:alive")
                    try { Thread.sleep(600_000) } catch (_: InterruptedException) { break }
                }
            }
        }

        private fun usn(target: String) = if (target.startsWith("uuid:")) target else "uuid:$uuid::$target"

        private fun reply(text: String, from: InetSocketAddress) {
            if (!text.startsWith("M-SEARCH")) return
            val wanted = text.lineSequence().firstOrNull { it.startsWith("ST:", ignoreCase = true) }?.substringAfter(':')?.trim() ?: return
            val asked = if (wanted == "ssdp:all") names else names.filter { it == wanted }
            if (asked.isEmpty()) return
            // Which of the phone's addresses that device can reach.
            val mine = DatagramSocket().use { it.connect(from); it.localAddress.hostAddress }
            for (target in asked) {
                val answer = "HTTP/1.1 200 OK\r\nCACHE-CONTROL: max-age=1800\r\nEXT:\r\nLOCATION: http://$mine:${settings.port}/device.xml\r\n" +
                    "SERVER: Android/1 UPnP/1.0 Strata/1\r\nST: $target\r\nUSN: ${usn(target)}\r\n\r\n"
                // From the port that was asked: firewalls and strict players drop an answer from any other.
                socket.send(DatagramPacket(answer.toByteArray(), answer.toByteArray().size, from))
            }
        }

        private fun say(what: String) {
            for (face in faces) runCatching {
                val mine = face.inetAddresses.toList().first { it is Inet4Address && it.isSiteLocalAddress }
                MulticastSocket(InetSocketAddress(mine, 0)).use { out ->
                    out.networkInterface = face
                    out.timeToLive = 4
                    for (target in names) {
                        val hello = "NOTIFY * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nCACHE-CONTROL: max-age=1800\r\nLOCATION: http://${mine.hostAddress}:${settings.port}/device.xml\r\n" +
                            "SERVER: Android/1 UPnP/1.0 Strata/1\r\nNT: $target\r\nNTS: $what\r\nUSN: ${usn(target)}\r\n\r\n"
                        out.send(DatagramPacket(hello.toByteArray(), hello.toByteArray().size, group, findPort))
                    }
                }
            }
        }

        override fun close() {
            say("ssdp:byebye")
            socket.close()
        }
    }

    internal companion object {
        const val DEVICE = "urn:schemas-upnp-org:device:MediaServer:1"
        val SERVICES = listOf("urn:schemas-upnp-org:service:ContentDirectory:1", "urn:schemas-upnp-org:service:ConnectionManager:1")

        /** Tells players they can jump to any place in a file. */
        const val FEATURES = "DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000"
        const val ENVELOPE = "<?xml version=\"1.0\" encoding=\"utf-8\"?><s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body>"

        fun fault(code: Int, why: String) = "$ENVELOPE<s:Fault><faultcode>s:Client</faultcode><faultstring>UPnPError</faultstring><detail><UPnPError xmlns=\"urn:schemas-upnp-org:control-1-0\">" +
            "<errorCode>$code</errorCode><errorDescription>$why</errorDescription></UPnPError></detail></s:Fault></s:Body></s:Envelope>"

        fun esc(s: String) = s.filter { it >= ' ' }.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

        val TYPES = mapOf(
            "mp4" to "video/mp4", "m4v" to "video/mp4", "mkv" to "video/x-matroska", "webm" to "video/webm", "mov" to "video/quicktime", "avi" to "video/x-msvideo",
            "3gp" to "video/3gpp", "ts" to "video/mp2t", "mpg" to "video/mpeg", "mpeg" to "video/mpeg", "wmv" to "video/x-ms-wmv", "flv" to "video/x-flv",
            "mp3" to "audio/mpeg", "m4a" to "audio/mp4", "aac" to "audio/aac", "ogg" to "audio/ogg", "opus" to "audio/ogg", "flac" to "audio/flac", "wav" to "audio/wav", "wma" to "audio/x-ms-wma",
            "jpg" to "image/jpeg", "jpeg" to "image/jpeg", "png" to "image/png", "gif" to "image/gif", "webp" to "image/webp", "bmp" to "image/bmp", "heic" to "image/heic",
        )

        /** A service's list of questions, as players expect to read it: name, then its arguments with the variable each belongs to. */
        fun service(variables: String, vararg actions: Pair<String, List<Triple<String, String, String>>>) =
            "<?xml version=\"1.0\" encoding=\"utf-8\"?><scpd xmlns=\"urn:schemas-upnp-org:service-1-0\"><specVersion><major>1</major><minor>0</minor></specVersion><actionList>" +
                actions.joinToString("") { (name, arguments) ->
                    "<action><name>$name</name><argumentList>" + arguments.joinToString("") { (a, way, v) ->
                        "<argument><name>$a</name><direction>$way</direction><relatedStateVariable>$v</relatedStateVariable></argument>"
                    } + "</argumentList></action>"
                } + "</actionList><serviceStateTable>" + variables.split(' ').joinToString("") { v ->
                    val (name, type) = v.split(':')
                    "<stateVariable sendEvents=\"no\"><name>$name</name><dataType>$type</dataType></stateVariable>"
                } + "</serviceStateTable></scpd>"

        val LIBRARY = service(
            "A_ARG_TYPE_ObjectID:string A_ARG_TYPE_Result:string A_ARG_TYPE_BrowseFlag:string A_ARG_TYPE_Filter:string A_ARG_TYPE_SortCriteria:string A_ARG_TYPE_Index:ui4 " +
                "A_ARG_TYPE_Count:ui4 A_ARG_TYPE_UpdateID:ui4 SearchCapabilities:string SortCapabilities:string SystemUpdateID:ui4",
            "Browse" to listOf(
                Triple("ObjectID", "in", "A_ARG_TYPE_ObjectID"), Triple("BrowseFlag", "in", "A_ARG_TYPE_BrowseFlag"), Triple("Filter", "in", "A_ARG_TYPE_Filter"),
                Triple("StartingIndex", "in", "A_ARG_TYPE_Index"), Triple("RequestedCount", "in", "A_ARG_TYPE_Count"), Triple("SortCriteria", "in", "A_ARG_TYPE_SortCriteria"),
                Triple("Result", "out", "A_ARG_TYPE_Result"), Triple("NumberReturned", "out", "A_ARG_TYPE_Count"), Triple("TotalMatches", "out", "A_ARG_TYPE_Count"), Triple("UpdateID", "out", "A_ARG_TYPE_UpdateID"),
            ),
            "GetSystemUpdateID" to listOf(Triple("Id", "out", "SystemUpdateID")),
            "GetSearchCapabilities" to listOf(Triple("SearchCaps", "out", "SearchCapabilities")),
            "GetSortCapabilities" to listOf(Triple("SortCaps", "out", "SortCapabilities")),
        )
        val CONNECTION = service(
            "SourceProtocolInfo:string SinkProtocolInfo:string CurrentConnectionIDs:string",
            "GetProtocolInfo" to listOf(Triple("Source", "out", "SourceProtocolInfo"), Triple("Sink", "out", "SinkProtocolInfo")),
            "GetCurrentConnectionIDs" to listOf(Triple("ConnectionIDs", "out", "CurrentConnectionIDs")),
        )
    }
}

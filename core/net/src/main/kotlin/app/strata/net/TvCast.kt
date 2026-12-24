package app.strata.net

import app.strata.net.Dlna.child
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URI
import java.security.SecureRandom
import java.util.Locale

/** A television or speaker on this network that plays what it is told to (a DLNA renderer). */
data class Television(
    val name: String,
    val location: String,
    val udn: String,
    /** Where play, pause and the rest are sent. */
    val transport: String,
    val transportType: String,
    /** Where the volume is set, if it lets others do that. */
    val volume: String?,
    val volumeType: String?,
)

/** What a television is doing. Times are in milliseconds, 0 when it doesn't say. */
data class CastStatus(val state: State, val positionMs: Long, val durationMs: Long) {
    enum class State { PLAYING, PAUSED, STOPPED, LOADING }
}

/** Finds televisions and works them. Every call but [find] waits for the network, so none belongs on the main thread. */
object TvCast {
    private const val SEARCH = "urn:schemas-upnp-org:device:MediaRenderer:1"
    private val SOAP = "text/xml; charset=\"utf-8\"".toMediaType()

    suspend fun find(
        waitMs: Int = 3500, target: InetSocketAddress = InetSocketAddress("239.255.255.250", 1900), onFound: (Television) -> Unit = {},
    ): List<Television> = withContext(Dispatchers.IO) {
        val out = ArrayList<Television>()
        for (location in Dlna.whoIs(SEARCH, waitMs, target)) {
            val tv = runCatching { describe(location) }.getOrNull() ?: continue
            if (out.none { it.udn == tv.udn }) { out += tv; onFound(tv) }
        }
        out.sortedBy { it.name.lowercase() }
    }

    internal fun describe(location: String): Television? =
        Dlna.http.newCall(Request.Builder().url(location).build()).execute().use { r ->
            if (!r.isSuccessful) null else parseDescription(location, r.body?.string().orEmpty())
        }

    internal fun parseDescription(location: String, xml: String): Television? {
        val doc = Dlna.parse(xml)
        val base = doc.getElementsByTagNameNS("*", "URLBase").item(0)?.textContent?.trim().takeUnless { it.isNullOrEmpty() } ?: location
        val nodes = doc.getElementsByTagNameNS("*", "service")
        val services = (0 until nodes.length).map { nodes.item(it) as Element }
        fun service(kind: String) = services.firstOrNull { it.child("serviceType").orEmpty().trim().startsWith("urn:schemas-upnp-org:service:$kind:") && it.child("controlURL") != null }
        fun address(e: Element) = URI(base).resolve(e.child("controlURL")!!.trim()).toString()
        val transport = service("AVTransport") ?: return null
        val volume = service("RenderingControl")
        val device = generateSequence(transport.parentNode) { it.parentNode }.filterIsInstance<Element>().firstOrNull { it.localName == "device" }
        return Television(
            name = device?.child("friendlyName")?.trim().takeUnless { it.isNullOrEmpty() } ?: URI(location).host,
            location = location, udn = device?.child("UDN")?.trim().takeUnless { it.isNullOrEmpty() } ?: location,
            transport = address(transport), transportType = transport.child("serviceType")!!.trim(),
            volume = volume?.let(::address), volumeType = volume?.child("serviceType")?.trim(),
        )
    }

    /** Whether a file called [name] is of a kind televisions know. */
    fun canPlay(name: String): Boolean = mimeOf(name) != null
    fun isPicture(name: String): Boolean = mimeOf(name)?.startsWith("image/") == true
    internal fun mimeOf(name: String): String? = DlnaShare.TYPES[name.substringAfterLast('.', "").lowercase(Locale.ROOT)]

    /** Has [tv] fetch [file] from [share] and play it. */
    fun play(tv: Television, share: CastShare, file: File) {
        val mime = mimeOf(file.name) ?: throw IOException("Televisions don't know this kind of file")
        val url = share.offer(file, addressTowards(tv))
        val kind = when (mime.substringBefore('/')) { "video" -> "videoItem"; "audio" -> "audioItem.musicTrack"; else -> "imageItem.photo" }
        val about = "<DIDL-Lite xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\" xmlns:dc=\"http://purl.org/dc/elements/1.1/\" xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\">" +
            "<item id=\"1\" parentID=\"0\" restricted=\"1\"><dc:title>${DlnaShare.esc(file.nameWithoutExtension)}</dc:title><upnp:class>object.item.$kind</upnp:class>" +
            "<res protocolInfo=\"http-get:*:$mime:${DlnaShare.FEATURES}\" size=\"${file.length()}\">$url</res></item></DIDL-Lite>"
        // Some sets refuse a new file while the last one is still going.
        runCatching { stop(tv) }
        transport(tv, "SetAVTransportURI", "CurrentURI" to url, "CurrentURIMetaData" to about)
        resume(tv)
    }

    fun resume(tv: Television) { transport(tv, "Play", "Speed" to "1") }
    fun pause(tv: Television) { transport(tv, "Pause") }
    fun stop(tv: Television) { transport(tv, "Stop") }
    fun seek(tv: Television, ms: Long) { transport(tv, "Seek", "Unit" to "REL_TIME", "Target" to clock(ms)) }

    fun status(tv: Television): CastStatus {
        val state = when (transport(tv, "GetTransportInfo").text("CurrentTransportState")) {
            "PLAYING" -> CastStatus.State.PLAYING
            "PAUSED_PLAYBACK" -> CastStatus.State.PAUSED
            "TRANSITIONING" -> CastStatus.State.LOADING
            else -> CastStatus.State.STOPPED
        }
        val place = runCatching { transport(tv, "GetPositionInfo") }.getOrNull()
        return CastStatus(state, millis(place?.text("RelTime")), millis(place?.text("TrackDuration")))
    }

    /** 0 to 100, or null when it doesn't tell. */
    fun volume(tv: Television): Int? = runCatching {
        ask(tv.volume ?: return null, tv.volumeType!!, "GetVolume", "InstanceID" to "0", "Channel" to "Master").text("CurrentVolume")?.toIntOrNull()
    }.getOrNull()

    fun setVolume(tv: Television, level: Int) {
        ask(tv.volume ?: return, tv.volumeType!!, "SetVolume", "InstanceID" to "0", "Channel" to "Master", "DesiredVolume" to "${level.coerceIn(0, 100)}")
    }

    private fun transport(tv: Television, action: String, vararg arguments: Pair<String, String>) =
        ask(tv.transport, tv.transportType, action, "InstanceID" to "0", *arguments)

    private fun ask(address: String, service: String, action: String, vararg arguments: Pair<String, String>): Document {
        val body = DlnaShare.ENVELOPE + "<u:$action xmlns:u=\"$service\">" + arguments.joinToString("") { (k, v) -> "<$k>${DlnaShare.esc(v)}</$k>" } + "</u:$action></s:Body></s:Envelope>"
        val request = Request.Builder().url(address).header("SOAPACTION", "\"$service#$action\"").post(body.toRequestBody(SOAP)).build()
        return Dlna.http.newCall(request).execute().use { r ->
            val text = r.body?.string().orEmpty()
            if (!r.isSuccessful) {
                val why = runCatching { Dlna.parse(text).text("errorDescription") }.getOrNull()
                throw IOException("The television refused: ${why?.ifEmpty { null } ?: "error ${r.code}"}")
            }
            Dlna.parse(text)
        }
    }

    private fun Document.text(name: String): String? = getElementsByTagNameNS("*", name).item(0)?.textContent?.trim()

    internal fun clock(ms: Long): String = (ms.coerceAtLeast(0) / 1000).let { "%d:%02d:%02d".format(Locale.US, it / 3600, it / 60 % 60, it % 60) }

    /** "1:02:03.500" in milliseconds; 0 for the "NOT_IMPLEMENTED" some sets answer. */
    internal fun millis(text: String?): Long {
        val parts = text.orEmpty().substringBefore('.').split(':').map { it.toLongOrNull() ?: return 0 }
        return if (parts.size == 3) (parts[0] * 3600 + parts[1] * 60 + parts[2]) * 1000 else 0
    }

    /** This phone's own address on the network the television is on. Nothing is sent. */
    private fun addressTowards(tv: Television): String = DatagramSocket().use {
        it.connect(InetAddress.getByName(URI(tv.location).host), 9)
        it.localAddress.hostAddress!!.substringBefore('%').let { a -> if (':' in a) "[$a]" else a }
    }
}

/** Hands out only the files offered to a television, each at an address nobody else can guess. */
class CastShare : Closeable {
    private val secret = ByteArray(12).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
    @Volatile private var offered: Pair<Int, File>? = null

    private val server = object : HttpShare(ShareSettings(File("/"), 0, readOnly = true), "Strata") {
        override fun handle(request: Request): Reply {
            val parts = request.path.split('/').filter { it.isNotEmpty() }
            val (number, file) = offered ?: return text(404, "Not found")
            if (request.method !in setOf("GET", "HEAD") || parts.size != 2 || parts[0] != secret || parts[1].substringBefore('.') != "$number" || !file.isFile) return text(404, "Not found")
            return get(request, file).apply {
                val mime = TvCast.mimeOf(file.name)!!
                headers["Content-Type"] = mime
                headers["transferMode.dlna.org"] = if (mime.startsWith("image/")) "Interactive" else "Streaming"
                headers["contentFeatures.dlna.org"] = DlnaShare.FEATURES
            }
        }
    }

    @Synchronized
    internal fun offer(file: File, host: String): String {
        if (!server.isRunning) server.start()
        val number = (offered?.first ?: 0) + 1
        offered = number to file
        // Only the ending of the name goes along, because some sets go by it.
        return "http://$host:${server.boundPort}/$secret/$number.${file.extension.lowercase(Locale.ROOT)}"
    }

    @Synchronized
    override fun close() { offered = null; server.close() }
}

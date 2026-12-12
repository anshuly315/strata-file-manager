package app.strata.net

import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.rapid7.client.dcerpc.mssrvs.ServerService
import com.rapid7.client.dcerpc.transport.SMBTransportFactories
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit

/** A computer on the local network that answers on the Windows-share port. */
data class FoundComputer(
    val address: String,
    /** Its Windows (NetBIOS) or network name; the address when it gave none. */
    val name: String,
    val port: Int = 445,
)

/** A folder a computer shares. */
data class FoundShare(val name: String, val comment: String = "")

/**
 * Finds Windows and Samba computers on the same network as the phone, and the folders they share.
 * The idea of sweeping the network for the share port and asking each answer for its name comes from
 * RippleFiles (github.com/GokulSB/RippleFiles-FileManager, MIT licence); this code is Strata's own.
 */
object SmbFinder {
    /**
     * The addresses to try: every other address in each local address's /24 network,
     * e.g. 192.168.1.1 to 192.168.1.254 for 192.168.1.20.
     */
    fun neighbours(localAddresses: List<String>): List<String> {
        val out = LinkedHashSet<String>()
        for (own in localAddresses) {
            val parts = own.split('.')
            if (parts.size != 4 || parts.any { it.toIntOrNull() == null }) continue
            val prefix = parts.take(3).joinToString(".")
            for (last in 1..254) {
                val candidate = "$prefix.$last"
                if (candidate != own) out += candidate
            }
        }
        return out.toList()
    }

    /**
     * Knocks on [port] of each address, at most [parallel] at once, and reports each computer that answers
     * to [onFound] as soon as its name is known. Returns all of them, sorted by name.
     */
    suspend fun sweep(
        addresses: List<String>,
        port: Int = 445,
        timeoutMs: Int = 400,
        parallel: Int = 48,
        onFound: (FoundComputer) -> Unit = {},
    ): List<FoundComputer> = withContext(Dispatchers.IO) {
        val gate = Semaphore(parallel)
        coroutineScope {
            addresses.map { address ->
                async {
                    gate.withPermit {
                        if (!answers(address, port, timeoutMs)) return@withPermit null
                        val name = netbiosName(address) ?: reverseName(address) ?: address
                        FoundComputer(address, name, port).also(onFound)
                    }
                }
            }.awaitAll().filterNotNull()
        }.sortedWith(compareBy<FoundComputer> { it.name == it.address }.thenBy { it.name.lowercase() })
    }

    /** Whether something accepts a connection on [port] of [address] within [timeoutMs]. */
    fun answers(address: String, port: Int, timeoutMs: Int): Boolean = try {
        Socket().use { it.connect(InetSocketAddress(address, port), timeoutMs); true }
    } catch (_: Exception) {
        false
    }

    /** The computer's own Windows name, asked with a NetBIOS status query on UDP port 137. */
    fun netbiosName(address: String, timeoutMs: Int = 400): String? = try {
        DatagramSocket().use { socket ->
            socket.soTimeout = timeoutMs
            socket.send(DatagramPacket(STATUS_QUERY, STATUS_QUERY.size, InetAddress.getByName(address), 137))
            val buffer = ByteArray(1024)
            val packet = DatagramPacket(buffer, buffer.size)
            socket.receive(packet)
            parseStatusReply(buffer, packet.length)
        }
    } catch (_: Exception) {
        null
    }

    /** Picks the machine's own name out of a NetBIOS status reply: the first unique name of type 0x00 or 0x20. */
    fun parseStatusReply(reply: ByteArray, length: Int): String? {
        // Header (12) + the asked name (34) + type, class, TTL, data length (10) = 56; then the count of names.
        if (length < 57) return null
        val count = reply[56].toInt() and 0xFF
        var at = 57
        repeat(count) {
            if (at + 18 > length) return null
            val name = String(reply, at, 15, Charsets.US_ASCII).trim()
            val type = reply[at + 15].toInt() and 0xFF
            val group = (reply[at + 16].toInt() and 0x80) != 0
            if (!group && (type == 0x00 || type == 0x20) && name.isNotEmpty()) return name
            at += 18
        }
        return null
    }

    private fun reverseName(address: String): String? = try {
        InetAddress.getByName(address).canonicalHostName
            .takeIf { it.isNotBlank() && it != address }
            ?.removeSuffix(".local")?.removeSuffix(".lan")
    } catch (_: Exception) {
        null
    }

    /**
     * The folders [host] shares, as its server service lists them; hidden ones (ending in $) and printers left out.
     * An empty [user] signs in as a guest.
     */
    suspend fun shares(host: String, port: Int = 445, user: String = "", password: String = "", domain: String = ""): List<FoundShare> =
        withContext(Dispatchers.IO) {
            val client = SMBClient(
                SmbConfig.builder().withTimeout(10, TimeUnit.SECONDS).withSoTimeout(10, TimeUnit.SECONDS)
                    .withMultiProtocolNegotiate(true).build(),
            )
            try {
                client.connect(host, port).use { connection ->
                    val auth = if (user.isEmpty()) AuthenticationContext.guest()
                    else AuthenticationContext(user, password.toCharArray(), domain.ifEmpty { null })
                    val session = connection.authenticate(auth)
                    try {
                        val transport = SMBTransportFactories.SRVSVC.getTransport(session)
                        ServerService(transport).shares1
                            .filter { it.type and 0x0FFFFFFF == 0 } // disk folders only, not printers or IPC
                            .map { FoundShare(it.netName, it.remark.orEmpty()) }
                            .filterNot { it.name.endsWith("$") }
                            .sortedBy { it.name.lowercase() }
                    } finally {
                        runCatching { session.close() }
                    }
                }
            } finally {
                client.close()
            }
        }

    private val STATUS_QUERY: ByteArray = byteArrayOf(
        0x5A, 0x17, // transaction id
        0x00, 0x00, // flags: a plain query
        0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, // one question
        0x20, // the name below is 32 bytes long
        0x43, 0x4B, // "*" encoded, then 15 padding characters as "AA" each
    ) + ByteArray(30) { 0x41 } + byteArrayOf(
        0x00,
        0x00, 0x21, // type: node status
        0x00, 0x01, // class: internet
    )
}

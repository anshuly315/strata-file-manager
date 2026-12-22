package app.strata.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.X509TrustManager

/**
 * Tries a connection one step at a time, so a failure says where it is: the address, the port,
 * the secure connection, or the sign-in. Each step is reported as it starts and again when it ends.
 */
object ConnectionCheck {
    enum class State { RUNNING, OK, FAILED, SKIPPED }

    data class Step(
        val title: String,
        val state: State,
        /** What was found, or what went wrong. */
        val detail: String = "",
        /** What to try, when the step failed. */
        val advice: String = "",
    )

    private const val WAIT_MS = 8000

    /** Kinds whose first bytes are TLS, so the certificate can be looked at before signing in. */
    private fun tlsFirst(config: NetConfig): Boolean = when (config.kind) {
        NetKind.WEBDAV, NetKind.S3 -> config.secure
        NetKind.FTP -> config.secure && config.implicitTls
        else -> false
    }

    /** The host as typed may carry a port or a path (S3's "host:9000"); only the name is looked up. */
    internal fun hostOnly(host: String): String =
        host.trim().substringAfter("://").substringBefore('/').let { h -> if (h.count { it == ':' } == 1) h.substringBefore(':') else h }

    internal fun portOf(config: NetConfig): Int {
        // NFS is first asked for at the server's port mapper.
        if (config.kind == NetKind.NFS && config.port == 0) return 111
        val typed = config.host.trim().substringAfter("://").substringBefore('/')
        val inHost = if (typed.count { it == ':' } == 1) typed.substringAfter(':').toIntOrNull() else null
        return inHost ?: config.effectivePort
    }

    /**
     * Emits the list of steps each time one changes. [open] makes the client for the last step;
     * [resolve] and [connect] can be replaced in tests.
     */
    fun run(
        config: NetConfig,
        open: (NetConfig) -> RemoteFileSystem,
        resolve: (String) -> List<InetAddress> = { InetAddress.getAllByName(it).toList() },
    ): Flow<List<Step>> = flow {
        val host = hostOnly(config.host)
        val port = portOf(config)
        val titles = listOf("Find $host", "Reach port $port", "Secure connection", "Sign in and open the folder")
        val steps = titles.map { Step(it, State.SKIPPED) }.toMutableList()
        suspend fun set(i: Int, state: State, detail: String = "", advice: String = "") {
            steps[i] = Step(titles[i], state, detail, advice)
            emit(steps.toList())
        }

        // 1. The name
        set(0, State.RUNNING)
        val addresses = try {
            resolve(host)
        } catch (e: Exception) {
            set(0, State.FAILED, "No device answers to the name $host.", "Check the spelling. For a computer at home, try its number instead (such as 192.168.1.10), and make sure the phone is on the same Wi-Fi.")
            return@flow
        }
        val address = addresses.firstOrNull()
        if (address == null) {
            set(0, State.FAILED, "No device answers to the name $host.", "Check the spelling of the address.")
            return@flow
        }
        set(0, State.OK, if (address.hostAddress == host) "It is an address already." else "It is at ${address.hostAddress}.")

        // 2. The port
        set(1, State.RUNNING)
        val started = System.nanoTime()
        try {
            Socket().use { it.connect(InetSocketAddress(address, port), config.timeoutSeconds.takeIf { s -> s > 0 }?.times(1000) ?: WAIT_MS) }
        } catch (e: java.net.SocketTimeoutException) {
            set(1, State.FAILED, "Nothing answered on port $port.", "The server may be off or asleep, a firewall may be in the way, or the phone is on another network (mobile data, a guest Wi-Fi).")
            return@flow
        } catch (e: Exception) {
            set(1, State.FAILED, "The device is there but refuses port $port.", "The ${config.kind.label} service may not be switched on there, or it uses another port.")
            return@flow
        }
        set(1, State.OK, "Answered in ${(System.nanoTime() - started) / 1_000_000} ms.")

        // 3. TLS, where the connection starts with it
        if (tlsFirst(config)) {
            set(2, State.RUNNING)
            try {
                val trusted = handshake(address, host, port, SSLSocketFactory.getDefault() as SSLSocketFactory)
                if (trusted != null) {
                    set(2, State.OK, "The certificate is trusted by the phone" + trusted.let { c -> ", good until ${java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.US).format(c.notAfter)}." })
                } else {
                    set(2, State.OK, "Secure.")
                }
            } catch (e: Exception) {
                // Not trusted: look at what the server shows, to say why.
                val shown = runCatching { handshake(address, host, port, trustAll().socketFactory) }.getOrNull()
                when {
                    shown == null -> {
                        set(2, State.FAILED, "The server did not start a secure connection on port $port.", "It may not use https on this port. Try with the secure switch off, or another port.")
                        return@flow
                    }
                    config.trustAll -> set(2, State.OK, "The server's own certificate (${subject(shown)}), which this connection is set to accept.")
                    else -> {
                        val expired = shown.notAfter.time < System.currentTimeMillis()
                        set(
                            2, State.FAILED,
                            if (expired) "The server's certificate ran out on ${java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.US).format(shown.notAfter)}." else "The phone does not know who issued the server's certificate (${subject(shown)}).",
                            if (expired) "Renew the certificate on the server, or accept it as it is for this connection." else "Usual for a home server that made its own. If this is your server, accept its certificate for this connection.",
                        )
                        return@flow
                    }
                }
            }
        } else {
            set(2, State.SKIPPED, when {
                config.kind == NetKind.SFTP -> "SSH secures itself while signing in."
                config.kind == NetKind.SMB -> "Windows sharing secures itself while signing in."
                config.secure -> "Asked for after connecting."
                else -> "This connection is not encrypted."
            })
        }

        // 4. Sign in and list
        set(3, State.RUNNING)
        val fs = try {
            open(config)
        } catch (e: Exception) {
            set(3, State.FAILED, e.message ?: "Couldn't start", "")
            return@flow
        }
        try {
            val count = fs.list("/").size
            set(3, State.OK, "Signed in. The folder has ${if (count == 1) "1 item" else "$count items"}.")
        } catch (e: Exception) {
            val said = e.message ?: "The server said no."
            val low = said.lowercase()
            val advice = when {
                "auth" in low || "login" in low || "password" in low || "401" in low || "403" in low || "denied" in low || "logon" in low ->
                    "Check the user name and password. Services with two-step sign-in want an app password made on their website."
                "404" in low || "not found" in low || "no such" in low -> "The start folder or the share's name may be wrong."
                else -> ""
            }
            set(3, State.FAILED, said, advice)
        } finally {
            runCatching { fs.close() }
        }
    }.flowOn(Dispatchers.IO)

    private fun subject(cert: X509Certificate): String =
        Regex("CN=([^,]+)").find(cert.subjectX500Principal.name)?.groupValues?.get(1) ?: cert.subjectX500Principal.name.take(40)

    private fun handshake(address: InetAddress, host: String, port: Int, factory: SSLSocketFactory): X509Certificate? {
        Socket().use { plain ->
            plain.connect(InetSocketAddress(address, port), WAIT_MS)
            plain.soTimeout = WAIT_MS
            (factory.createSocket(plain, host, port, true) as SSLSocket).use { tls ->
                tls.startHandshake()
                return tls.session.peerCertificates.firstOrNull() as? X509Certificate
            }
        }
    }

    private fun trustAll(): SSLContext = SSLContext.getInstance("TLS").apply {
        init(null, arrayOf(object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }), null)
    }
}

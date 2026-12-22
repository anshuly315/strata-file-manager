package app.strata.net

import org.apache.ftpserver.ConnectionConfigFactory
import org.apache.ftpserver.DataConnectionConfigurationFactory
import org.apache.ftpserver.FtpServer
import org.apache.ftpserver.FtpServerFactory
import org.apache.ftpserver.ftplet.Authority
import org.apache.ftpserver.ftplet.DefaultFtplet
import org.apache.ftpserver.ftplet.FtpSession
import org.apache.ftpserver.ftplet.Ftplet
import org.apache.ftpserver.ftplet.FtpletResult
import org.apache.ftpserver.ssl.SslConfigurationFactory
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.TrustManagerFactory
import org.apache.ftpserver.listener.ListenerFactory
import org.apache.ftpserver.usermanager.ClearTextPasswordEncryptor
import org.apache.ftpserver.usermanager.PropertiesUserManagerFactory
import org.apache.ftpserver.usermanager.impl.BaseUser
import org.apache.ftpserver.usermanager.impl.ConcurrentLoginPermission
import org.apache.ftpserver.usermanager.impl.WritePermission
import java.io.Closeable
import java.io.File

/** What a server on the phone shares and who may use it. */
data class ShareSettings(
    val root: File,
    val port: Int,
    /** Empty means anyone on the network may connect without signing in. */
    val user: String = "",
    val password: String = "",
    val readOnly: Boolean = false,
    /** Asked about every device that connects; null lets everyone through. */
    val gate: ShareGate? = null,
)

/**
 * An FTP server over one folder, for reaching the phone's files from a computer.
 *
 * With [tls], a key store from [ShareKeys.tlsStore], the server can encrypt: programs may ask for
 * it on the ordinary port ("explicit" FTPS), and with [secureOnly] nothing unencrypted is spoken
 * at all ("implicit" FTPS, usually on its own port).
 */
class FtpShare(private val settings: ShareSettings, private val tls: File? = null, private val secureOnly: Boolean = false) : Closeable {
    private var server: FtpServer? = null

    val isRunning: Boolean get() = server?.let { !it.isStopped } == true

    @Synchronized
    fun start() {
        if (isRunning) return
        val factory = FtpServerFactory()
        val secure = tls?.let { store ->
            SslConfigurationFactory().apply {
                keystoreFile = store
                keystorePassword = ShareKeys.STORE_PASSWORD
                setKeystoreType("PKCS12")
                // The defaults name desktop Java's algorithms, which Android doesn't have.
                keystoreAlgorithm = KeyManagerFactory.getDefaultAlgorithm()
                truststoreFile = store
                truststorePassword = ShareKeys.STORE_PASSWORD
                setTruststoreType("PKCS12")
                truststoreAlgorithm = TrustManagerFactory.getDefaultAlgorithm()
                setKeyAlias("strata")
                // The server library stalls on TLS 1.3 handshakes; 1.2 is what FTP programs use anyway.
                setSslProtocol("TLSv1.2")
            }.createSslConfiguration()
        }
        factory.addListener(
            "default",
            ListenerFactory().apply {
                port = settings.port
                idleTimeout = 300
                if (secure != null) {
                    sslConfiguration = secure
                    isImplicitSsl = secureOnly
                }
                dataConnectionConfiguration = DataConnectionConfigurationFactory().apply {
                    // A fixed, small range is easier to let through a firewall than "any port".
                    val from = if (secureOnly) PASSIVE_FROM + 50 else PASSIVE_FROM
                    passivePorts = "$from-${from + 49}"
                    if (secure != null) sslConfiguration = secure
                }.createDataConnectionConfiguration()
            }.createListener(),
        )
        val anonymous = settings.user.isEmpty()
        factory.connectionConfig = ConnectionConfigFactory().apply {
            isAnonymousLoginEnabled = anonymous
            maxLogins = 10
            maxAnonymousLogins = 10
        }.createConnectionConfig()
        val users = PropertiesUserManagerFactory().apply { passwordEncryptor = ClearTextPasswordEncryptor() }.createUserManager()
        users.save(
            BaseUser().apply {
                name = if (anonymous) "anonymous" else settings.user
                if (!anonymous) password = settings.password
                homeDirectory = settings.root.absolutePath
                val rights = mutableListOf<Authority>(ConcurrentLoginPermission(10, 10))
                if (!settings.readOnly) rights += WritePermission()
                authorities = rights
            },
        )
        factory.userManager = users
        settings.gate?.let { gate ->
            factory.ftplets = mutableMapOf<String, Ftplet>(
                "gate" to object : DefaultFtplet() {
                    override fun onConnect(session: FtpSession): FtpletResult {
                        gate.entered()
                        val from = session.clientAddress?.address?.hostAddress.orEmpty()
                        return if (gate.admit(from)) FtpletResult.DEFAULT else FtpletResult.DISCONNECT
                    }

                    override fun onDisconnect(session: FtpSession): FtpletResult {
                        gate.left()
                        return FtpletResult.DEFAULT
                    }
                },
            )
        }
        val created = factory.createServer()
        created.start()
        server = created
    }

    @Synchronized
    fun stop() {
        runCatching { server?.stop() }
        server = null
    }

    override fun close() = stop()

    private companion object {
        const val PASSIVE_FROM = 52300
    }
}

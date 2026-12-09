package app.strata.net

import org.apache.ftpserver.ConnectionConfigFactory
import org.apache.ftpserver.DataConnectionConfigurationFactory
import org.apache.ftpserver.FtpServer
import org.apache.ftpserver.FtpServerFactory
import org.apache.ftpserver.ftplet.Authority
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
)

/** An FTP server over one folder, for reaching the phone's files from a computer. */
class FtpShare(private val settings: ShareSettings) : Closeable {
    private var server: FtpServer? = null

    val isRunning: Boolean get() = server?.let { !it.isStopped } == true

    @Synchronized
    fun start() {
        if (isRunning) return
        val factory = FtpServerFactory()
        factory.addListener(
            "default",
            ListenerFactory().apply {
                port = settings.port
                idleTimeout = 300
                dataConnectionConfiguration = DataConnectionConfigurationFactory().apply {
                    // A fixed, small range is easier to let through a firewall than "any port".
                    passivePorts = "${PASSIVE_FROM}-${PASSIVE_FROM + 49}"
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

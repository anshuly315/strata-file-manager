package app.strata.net

import app.strata.vfs.Paths
import org.apache.ftpserver.ConnectionConfigFactory
import org.apache.ftpserver.DataConnectionConfigurationFactory
import org.apache.ftpserver.FtpServer
import org.apache.ftpserver.FtpServerFactory
import org.apache.ftpserver.ftplet.Authority
import org.apache.ftpserver.ftplet.DefaultFtplet
import org.apache.ftpserver.ftplet.FileSystemFactory
import org.apache.ftpserver.ftplet.FileSystemView
import org.apache.ftpserver.ftplet.FtpFile
import org.apache.ftpserver.ftplet.FtpSession
import org.apache.ftpserver.ftplet.Ftplet
import org.apache.ftpserver.ftplet.FtpletResult
import org.apache.ftpserver.ftplet.User
import org.apache.ftpserver.filesystem.nativefs.impl.NativeFtpFile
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
import java.io.IOException
import java.io.OutputStream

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
    /** Several folders by name, shown side by side; [root] is then the empty folder from [ShareTree.stage]. */
    val folders: Map<String, File> = emptyMap(),
) {
    fun tree() = ShareTree(root, folders)
}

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
        val tree = settings.tree()
        factory.fileSystem = FileSystemFactory { user -> View(tree, user) }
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

    /** The shared folders as one visitor walks through them. */
    private class View(private val tree: ShareTree, private val user: User) : FileSystemView {
        private var here = "/"

        private fun at(path: String): Item? {
            val p = Paths.normalize(if (path.startsWith("/")) path else "$here/$path")
            return Item(p, tree.find(p) ?: return null)
        }

        override fun getHomeDirectory(): FtpFile = Item("/", tree.top)

        override fun getWorkingDirectory(): FtpFile = at("/$here") ?: homeDirectory

        override fun changeWorkingDirectory(path: String): Boolean {
            val to = at(path)?.takeIf { it.isDirectory } ?: return false
            here = to.absolutePath
            return true
        }

        override fun getFile(path: String): FtpFile = at(path) ?: Item(Paths.normalize("/$path"), tree.top, shut = true)

        override fun isRandomAccessible() = true

        override fun dispose() = Unit

        /** [shut]: a place outside what is shared, which looks as if nothing were there. */
        private inner class Item(private val path: String, private val file: File, private val shut: Boolean = false) : NativeFtpFile(path, file, user) {
            private val kept = shut || tree.fixed(file)

            override fun doesExist() = !shut && super.doesExist()

            override fun isDirectory() = !shut && super.isDirectory()

            override fun isFile() = !shut && super.isFile()

            override fun isReadable() = !shut && super.isReadable()

            // A shared folder itself can be written into, but not the top level above several of them.
            override fun isWritable() = !shut && !(tree.several && file == tree.top) && super.isWritable()

            override fun isRemovable() = !kept && super.isRemovable()

            override fun delete() = !kept && super.delete()

            override fun mkdir() = !kept && super.mkdir()

            override fun move(target: FtpFile) = !kept && target is Item && !target.kept && super.move(target)

            override fun setLastModified(time: Long) = !kept && super.setLastModified(time)

            override fun createOutputStream(offset: Long): OutputStream = if (kept) throw IOException("Not allowed") else super.createOutputStream(offset)

            override fun listFiles(): List<FtpFile>? =
                if (!isDirectory) null else tree.children(file).sortedBy { tree.nameOf(it) }.map { Item(path.trimEnd('/') + "/" + tree.nameOf(it), it) }
        }
    }

    private companion object {
        const val PASSIVE_FROM = 52300
    }
}

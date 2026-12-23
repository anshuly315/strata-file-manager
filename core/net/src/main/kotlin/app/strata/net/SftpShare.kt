package app.strata.net

import org.apache.sshd.common.file.FileSystemFactory
import org.apache.sshd.common.file.root.RootedFileSystem
import org.apache.sshd.common.file.root.RootedFileSystemProvider
import org.apache.sshd.common.file.root.RootedPath
import org.apache.sshd.common.keyprovider.KeyPairProvider
import org.apache.sshd.common.session.Session
import org.apache.sshd.common.session.SessionContext
import org.apache.sshd.common.session.SessionListener
import org.apache.sshd.common.util.io.PathUtils
import org.apache.sshd.server.SshServer
import org.apache.sshd.sftp.server.SftpSubsystemFactory
import java.io.Closeable
import java.io.File
import java.io.OutputStream
import java.net.InetSocketAddress
import java.nio.channels.FileChannel
import java.nio.channels.SeekableByteChannel
import java.nio.file.AccessDeniedException
import java.nio.file.CopyOption
import java.nio.file.FileSystem
import java.nio.file.LinkOption
import java.nio.file.OpenOption
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.FileAttribute
import java.security.KeyPair
import java.security.MessageDigest

/**
 * An SFTP server over one folder: the same files as the FTP server, but everything that travels,
 * the password included, is encrypted. A user name and password are always needed. There is no
 * shell: a device can reach files, not run commands.
 */
class SftpShare(private val settings: ShareSettings, private val hostKey: KeyPair) : Closeable {
    private var server: SshServer? = null

    val isRunning: Boolean get() = server?.isStarted == true

    @Synchronized
    fun start() {
        if (isRunning) return
        require(settings.user.isNotEmpty() && settings.password.isNotEmpty()) { "SFTP needs a user name and password" }
        // The platform's own cryptography is enough, and the library's Bouncy Castle hookup expects a desktop Java.
        System.setProperty("org.apache.sshd.security.provider.BC.enabled", "false")
        val root = settings.root.toPath()
        // Android has no "home folder"; the library asks for one while starting.
        PathUtils.setUserHomeFolderResolver { root }
        val created = SshServer.setUpDefaultServer()
        created.port = settings.port
        created.keyPairProvider = KeyPairProvider.wrap(hostKey)
        created.setPasswordAuthenticator { user, password, session ->
            val from = (session.clientAddress as? InetSocketAddress)?.address?.hostAddress.orEmpty()
            same(user, settings.user) && same(password, settings.password) && (settings.gate?.admit(from) ?: true)
        }
        created.subsystemFactories = listOf(SftpSubsystemFactory())
        created.fileSystemFactory = object : FileSystemFactory {
            override fun getUserHomeDir(session: SessionContext?): Path = root

            // A provider holds one file system per folder, so each visitor gets a provider of its own.
            override fun createFileSystem(session: SessionContext?): FileSystem =
                Guarded(settings.tree(), settings.readOnly).newFileSystem(root, emptyMap<String, Any>())
        }
        settings.gate?.let { gate ->
            created.addSessionListener(object : SessionListener {
                override fun sessionCreated(session: Session) = gate.entered()

                override fun sessionClosed(session: Session) = gate.left()
            })
        }
        created.start()
        server = created
    }

    @Synchronized
    fun stop() {
        runCatching { server?.stop(true) }
        server = null
    }

    override fun close() = stop()

    /** Compares without stopping at the first wrong letter, so timing gives nothing away. */
    private fun same(a: String, b: String) = MessageDigest.isEqual(a.toByteArray(), b.toByteArray())

    /** The shared folders, with the changes that aren't allowed refused. */
    private class Guarded(private val tree: ShareTree, private val readOnly: Boolean) : RootedFileSystemProvider() {
        /** Lets a change to [path] through, or refuses it. */
        private fun may(path: Path) {
            if (readOnly) throw AccessDeniedException(path.toString(), null, "This folder is shared read-only")
            if (tree.fixed(unroot(path).toFile())) throw AccessDeniedException(path.toString(), null, "Shared folders themselves can't be changed")
        }

        override fun resolveLocalPath(path: RootedPath): Path {
            if (!tree.several) return super.resolveLocalPath(path)
            val at = path.toAbsolutePath().normalize().toString()
            // What isn't shared resolves to a name in the empty top folder, where nothing is found.
            return (tree.find(at) ?: File(tree.top, "not shared")).toPath()
        }

        override fun root(files: RootedFileSystem, path: Path): Path =
            if (tree.several && path.isAbsolute) files.getPath(tree.pathOf(path.toFile()).let { at ->
                // The stand-in folders of the top level carry the shared folders' names.
                if (at == "/" && path.toFile() != tree.top) "/" + path.fileName else at
            }) else super.root(files, path)

        private fun changes(options: Collection<OpenOption>) = options.any {
            it == StandardOpenOption.WRITE || it == StandardOpenOption.APPEND || it == StandardOpenOption.CREATE ||
                it == StandardOpenOption.CREATE_NEW || it == StandardOpenOption.TRUNCATE_EXISTING || it == StandardOpenOption.DELETE_ON_CLOSE
        }

        override fun newOutputStream(path: Path, vararg options: OpenOption): OutputStream {
            may(path)
            return super.newOutputStream(path, *options)
        }

        override fun newFileChannel(path: Path, options: Set<OpenOption>, vararg attrs: FileAttribute<*>): FileChannel =
            run { if (changes(options)) may(path); super.newFileChannel(path, options, *attrs) }

        override fun newByteChannel(path: Path, options: Set<OpenOption>, vararg attrs: FileAttribute<*>): SeekableByteChannel =
            run { if (changes(options)) may(path); super.newByteChannel(path, options, *attrs) }

        override fun createDirectory(dir: Path, vararg attrs: FileAttribute<*>) {
            may(dir)
            super.createDirectory(dir, *attrs)
        }

        override fun createSymbolicLink(link: Path, target: Path, vararg attrs: FileAttribute<*>) {
            may(link)
            super.createSymbolicLink(link, target, *attrs)
        }

        override fun createLink(link: Path, existing: Path) {
            may(link)
            super.createLink(link, existing)
        }

        override fun delete(path: Path) {
            may(path)
            super.delete(path)
        }

        override fun deleteIfExists(path: Path): Boolean {
            may(path)
            return super.deleteIfExists(path)
        }

        override fun copy(source: Path, target: Path, vararg options: CopyOption) {
            may(target)
            super.copy(source, target, *options)
        }

        override fun move(source: Path, target: Path, vararg options: CopyOption) {
            may(source)
            may(target)
            super.move(source, target, *options)
        }

        override fun setAttribute(path: Path, attribute: String, value: Any?, vararg options: LinkOption) {
            may(path)
            super.setAttribute(path, attribute, value, *options)
        }
    }
}

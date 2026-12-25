package app.strata.net

import app.strata.vfs.FileEntry
import app.strata.vfs.FileSystem
import app.strata.vfs.FileSystemException
import app.strata.vfs.StorageSpace
import app.strata.vfs.Paths
import java.io.InputStream
import java.io.OutputStream

/**
 * Every saved connection as a folder under one root, [prefix]. "/net/Home NAS/films" is the
 * folder "/films" on the connection named "Home NAS". This lets the browser, the clipboard
 * and the operation queue treat network storage like any other path.
 */
class NetMounts(
    val prefix: String = "/net",
    private val configs: () -> List<NetConfig>,
    private val open: (NetConfig) -> RemoteFileSystem,
) : FileSystem {
    override val id: String = "net"

    private class Live(val config: NetConfig, val fs: RemoteFileSystem)

    private val live = HashMap<String, Live>()

    /** True for the network root and everything under it. */
    fun contains(path: String): Boolean = Paths.isInside(Paths.normalize(path), prefix)

    /** The connection a path belongs to, or null for the network root or an unknown name. */
    fun configFor(path: String): NetConfig? {
        val name = mountName(path) ?: return null
        return configs().firstOrNull { it.name == name }
    }

    /** Closes one connection (after it was edited or removed) so the next use signs in again. */
    fun forget(configId: String) {
        val old = synchronized(live) { live.remove(configId) }
        runCatching { old?.fs?.close() }
    }

    fun closeAll() {
        val all = synchronized(live) { live.values.toList().also { live.clear() } }
        all.forEach { runCatching { it.fs.close() } }
    }

    private fun mountName(path: String): String? {
        val p = Paths.normalize(path)
        if (p == prefix || !Paths.isInside(p, prefix)) return null
        return p.removePrefix("$prefix/").substringBefore('/')
    }

    private fun NetConfig.unedited(): NetConfig = copy(hostKey = "", password = if (kind.signsIn) "" else password)

    private class Target(val fs: RemoteFileSystem, val root: String, val inner: String, val config: NetConfig)

    /** Refuses a change through a connection set to read only. */
    private fun Target.writable(): Target {
        if (config.readOnly) throw FileSystemException("${config.name} is set to read only. Change that on the Network screen.")
        return this
    }

    private fun target(path: String): Target {
        val p = Paths.normalize(path)
        val name = mountName(p) ?: throw FileSystemException("Add or change connections on the Network screen")
        val config = configs().firstOrNull { it.name == name } ?: throw FileSystemException("There is no connection named $name")
        val root = "$prefix/$name"
        val inner = p.removePrefix(root).ifEmpty { "/" }
        val fs = synchronized(live) {
            val have = live[config.id]
            // The remembered server key changes by itself after the first sign-in, and a cloud service may hand out
            // a new refresh token now and then; neither is an edit.
            if (have != null && have.config.unedited() == config.unedited()) {
                have.fs
            } else {
                runCatching { have?.fs?.close() }
                open(config).also { live[config.id] = Live(config, it) }
            }
        }
        return Target(fs, root, inner, config)
    }

    private fun Target.outer(entry: FileEntry): FileEntry {
        val inner = Paths.normalize(entry.path)
        return if (inner == "/") {
            entry.copy(path = root, name = Paths.name(root), isHidden = false)
        } else {
            entry.copy(path = root + inner)
        }
    }

    private fun mountEntry(config: NetConfig) =
        FileEntry("$prefix/${config.name}", config.name, isDirectory = true, size = 0, lastModified = 0, isHidden = false)

    override suspend fun list(path: String): List<FileEntry> {
        if (Paths.normalize(path) == prefix) return configs().map(::mountEntry)
        val t = target(path)
        return t.fs.list(t.inner).map { t.outer(it) }
    }

    override suspend fun stat(path: String): FileEntry? {
        val p = Paths.normalize(path)
        if (p == prefix) return FileEntry(prefix, Paths.name(prefix), isDirectory = true, size = 0, lastModified = 0)
        val name = mountName(p) ?: return null
        val config = configs().firstOrNull { it.name == name } ?: return null
        // A connection's own folder exists without asking the server.
        if (p == "$prefix/$name") return mountEntry(config)
        val t = target(p)
        return t.fs.stat(t.inner)?.let { t.outer(it) }
    }

    override suspend fun createDirectory(parent: String, name: String): FileEntry {
        val t = target(parent).writable()
        return t.outer(t.fs.createDirectory(t.inner, name))
    }

    override suspend fun createFile(parent: String, name: String): FileEntry {
        val t = target(parent).writable()
        return t.outer(t.fs.createFile(t.inner, name))
    }

    override suspend fun rename(path: String, newName: String): FileEntry {
        val t = target(path).writable()
        if (t.inner == "/") throw FileSystemException("Rename connections on the Network screen")
        return t.outer(t.fs.rename(t.inner, newName))
    }

    override suspend fun moveFast(source: String, targetPath: String): Boolean {
        if (mountName(source) == null || mountName(source) != mountName(targetPath)) return false
        val from = target(source).writable()
        val to = target(targetPath)
        if (from.inner == "/" || to.inner == "/") return false
        return from.fs.moveFast(from.inner, to.inner)
    }

    override suspend fun delete(path: String) {
        val t = target(path).writable()
        if (t.inner == "/") throw FileSystemException("Remove connections on the Network screen")
        t.fs.delete(t.inner)
    }

    override suspend fun thumbnail(path: String, px: Int): ByteArray? {
        if (mountName(path) == null) return null
        val t = target(path)
        return t.fs.thumbnail(t.inner, px)
    }

    override fun sharesLinks(path: String): Boolean {
        if (mountName(path) == null || Paths.normalize(path).count { it == '/' } < 2) return false
        return runCatching { target(path).let { it.fs.sharesLinks(it.inner) } }.getOrDefault(false)
    }

    override suspend fun shareLink(path: String): app.strata.vfs.ShareLink? {
        if (mountName(path) == null) return null
        val t = target(path)
        return t.fs.shareLink(t.inner)
    }

    override suspend fun space(path: String): StorageSpace? {
        if (mountName(path) == null) return null
        val t = target(path)
        return t.fs.space(t.inner)
    }

    override fun openInput(path: String): InputStream = target(path).let { it.fs.openInput(it.inner) }

    override fun openOutput(path: String): OutputStream = target(path).writable().let { it.fs.openOutput(it.inner) }

    override fun keepsPartFiles(path: String): Boolean =
        runCatching { target(path).let { it.fs.keepsPartFiles(it.inner) } }.getOrDefault(false)

    override fun keepsOldUntilClosed(path: String): Boolean =
        runCatching { target(path).let { it.fs.keepsOldUntilClosed(it.inner) } }.getOrDefault(false)

    override suspend fun setLastModified(path: String, time: Long) {
        val t = target(path)
        if (t.inner != "/") t.fs.setLastModified(t.inner, time)
    }
}

object Remotes {
    /**
     * Swaps Android's cut-down "BC" security provider for the full Bouncy Castle that ships with
     * the app, which SSH key exchange and key files need. Only for Android; call once at start.
     */
    fun useFullCrypto() {
        val full = org.bouncycastle.jce.provider.BouncyCastleProvider()
        val have = java.security.Security.getProvider(full.name)
        if (have != null && have.javaClass == full.javaClass) return
        java.security.Security.removeProvider(full.name)
        java.security.Security.addProvider(full)
    }

    /** The right client for a connection. [onHostKey] is told an SFTP server's key, or an FTP or WebDAV server's own certificate, the first time it is seen. */
    fun open(config: NetConfig, onHostKey: (NetConfig, String) -> Unit = { _, _ -> }): RemoteFileSystem = when (config.kind) {
        NetKind.FTP -> FtpFileSystem(config) { key -> onHostKey(config, key) }
        NetKind.SFTP -> SftpFileSystem(config) { key -> onHostKey(config, key) }
        NetKind.SMB -> SmbFileSystem(config)
        NetKind.WEBDAV -> WebDavFileSystem(config) { key -> onHostKey(config, key) }
        NetKind.S3 -> S3FileSystem(config)
        NetKind.DLNA -> DlnaFileSystem(config)
        NetKind.NFS -> NfsFileSystem(config)
        NetKind.MEGA -> MegaFileSystem(config)
        // Only Android can open these; the app passes its own opener to NetMounts.
        NetKind.DOCUMENTS, NetKind.GDRIVE, NetKind.DROPBOX, NetKind.ONEDRIVE, NetKind.MTP, NetKind.USBDRIVE, NetKind.BLUETOOTH, NetKind.LOCKED -> throw app.strata.vfs.FileSystemException("${config.name} can only be opened on the phone")
    }
}

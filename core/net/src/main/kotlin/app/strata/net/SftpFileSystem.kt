package app.strata.net

import app.strata.vfs.FileEntry
import app.strata.vfs.FileSystemException
import app.strata.vfs.Paths
import net.schmizz.sshj.DefaultConfig
import net.schmizz.sshj.SSHClient
import net.schmizz.sshj.common.SecurityUtils
import net.schmizz.sshj.sftp.FileAttributes
import net.schmizz.sshj.sftp.FileMode
import net.schmizz.sshj.sftp.OpenMode
import net.schmizz.sshj.sftp.RemoteFile
import net.schmizz.sshj.sftp.Response
import net.schmizz.sshj.sftp.SFTPClient
import net.schmizz.sshj.sftp.SFTPException
import net.schmizz.sshj.transport.verification.HostKeyVerifier
import net.schmizz.sshj.userauth.UserAuthException
import net.schmizz.sshj.userauth.password.PasswordUtils
import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.PublicKey
import java.util.EnumSet

/**
 * SFTP over SSH. One SSH connection serves everything; it carries many requests at once.
 * The server's key is remembered on the first sign-in and must match ever after.
 */
class SftpFileSystem(
    config: NetConfig,
    private val onHostKey: (String) -> Unit = {},
) : RemoteFileSystem(config) {
    private var ssh: SSHClient? = null
    private var sftp: SFTPClient? = null
    private var knownKey: String = config.hostKey
    private val lock = Any()
    @Volatile private var closed = false

    private fun client(): SFTPClient = synchronized(lock) {
        if (closed) throw FileSystemException("The connection to ${config.host} is closed")
        val current = ssh
        sftp?.let { if (current != null && current.isConnected && current.isAuthenticated) return it }
        runCatching { sftp?.close() }
        runCatching { current?.disconnect() }
        sftp = null
        ssh = null

        val client = signInSsh(config, knownKey) { knownKey = it; onHostKey(it) }
        return try {
            val opened = client.newSFTPClient()
            ssh = client
            sftp = opened
            opened
        } catch (e: Exception) {
            runCatching { client.disconnect() }
            throw e
        }
    }

    private fun <T> run(block: (SFTPClient) -> T): T = guarded { block(client()) }

    override fun explain(e: Exception): String {
        if (e is SFTPException) {
            return when (e.statusCode) {
                Response.StatusCode.NO_SUCH_FILE -> "That file or folder isn't there any more"
                Response.StatusCode.PERMISSION_DENIED -> "${config.user} isn't allowed to do that on ${config.host}"
                else -> e.message ?: "The server refused"
            }
        }
        return super.explain(e)
    }

    private fun entry(path: String, attrs: FileAttributes, link: Boolean = false): FileEntry {
        val dir = attrs.type == FileMode.Type.DIRECTORY
        return FileEntry(
            path = path,
            name = Paths.name(path),
            isDirectory = dir,
            size = if (dir) 0 else attrs.size.coerceAtLeast(0),
            lastModified = attrs.mtime * 1000L,
            isSymlink = link,
            permissions = permissions(attrs.mode.permissionsMask),
        )
    }

    private fun permissions(mask: Int): String {
        val letters = "rwxrwxrwx"
        return buildString { for (i in 0 until 9) append(if (mask and (1 shl (8 - i)) != 0) letters[i] else '-') }
    }

    override suspend fun list(path: String): List<FileEntry> = io {
        val p = Paths.normalize(path)
        run { c ->
            c.ls(remote(p)).mapNotNull { info ->
                val name = info.name
                if (name == "." || name == "..") return@mapNotNull null
                val child = Paths.join(p, name)
                var attrs = info.attributes
                val link = attrs.type == FileMode.Type.SYMLINK
                // Show a link as what it points at, so a linked folder opens.
                if (link) attrs = runCatching { c.stat(remote(child)) }.getOrDefault(attrs)
                entry(child, attrs, link)
            }
        }
    }

    private fun statRaw(c: SFTPClient, path: String): FileEntry? {
        val p = Paths.normalize(path)
        if (p == "/") return rootEntry()
        val attrs = c.statExistence(remote(p)) ?: return null
        return entry(p, attrs)
    }

    override suspend fun stat(path: String): FileEntry? = io { run { statRaw(it, path) } }

    override suspend fun createDirectory(parent: String, name: String): FileEntry = io {
        checkName(name)
        val path = Paths.join(parent, name)
        run { c ->
            if (c.statExistence(remote(path)) != null) throw FileSystemException("$name already exists")
            c.mkdir(remote(path))
            statRaw(c, path) ?: throw FileSystemException("Couldn't create $name")
        }
    }

    override suspend fun createFile(parent: String, name: String): FileEntry = io {
        checkName(name)
        val path = Paths.join(parent, name)
        run { c ->
            if (c.statExistence(remote(path)) != null) throw FileSystemException("$name already exists")
            c.open(remote(path), EnumSet.of(OpenMode.WRITE, OpenMode.CREAT, OpenMode.EXCL)).close()
            statRaw(c, path) ?: throw FileSystemException("Couldn't create $name")
        }
    }

    override suspend fun rename(path: String, newName: String): FileEntry = io {
        checkName(newName)
        val p = Paths.normalize(path)
        val target = Paths.join(Paths.parent(p) ?: "/", newName)
        run { c ->
            if (target != p && c.statExistence(remote(target)) != null) throw FileSystemException("$newName already exists")
            c.rename(remote(p), remote(target))
            statRaw(c, target) ?: throw FileSystemException("Couldn't rename ${Paths.name(p)}")
        }
    }

    override suspend fun moveFast(source: String, targetPath: String): Boolean = io {
        try {
            run { it.rename(remote(source), remote(targetPath)) }
            true
        } catch (_: FileSystemException) {
            false
        }
    }

    override suspend fun delete(path: String) = io {
        run { c ->
            val p = Paths.normalize(path)
            val attrs = runCatching { c.lstat(remote(p)) }.getOrNull() ?: return@run
            deleteRaw(c, p, attrs.type == FileMode.Type.DIRECTORY)
        }
    }

    private fun deleteRaw(c: SFTPClient, path: String, directory: Boolean) {
        if (directory) {
            for (info in c.ls(remote(path))) {
                if (info.name == "." || info.name == "..") continue
                deleteRaw(c, Paths.join(path, info.name), info.attributes.type == FileMode.Type.DIRECTORY)
            }
            c.rmdir(remote(path))
        } else {
            c.rm(remote(path))
        }
    }

    override fun openInput(path: String): InputStream = run { c ->
        val file: RemoteFile = c.open(remote(path), EnumSet.of(OpenMode.READ))
        // Asks for several chunks ahead, which is much faster than one at a time.
        object : FilterInputStream(file.ReadAheadRemoteFileInputStream(16)) {
            override fun close() {
                try {
                    super.close()
                } finally {
                    runCatching { file.close() }
                }
            }
        }
    }

    override fun keepsPartFiles(path: String): Boolean = true


    override fun openOutput(path: String): OutputStream = run { c ->
        val file: RemoteFile = c.open(remote(path), EnumSet.of(OpenMode.WRITE, OpenMode.CREAT, OpenMode.TRUNC))
        object : FilterOutputStream(file.RemoteFileOutputStream(0, 16)) {
            override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)

            override fun close() {
                try {
                    guarded { super.close() }
                } finally {
                    runCatching { file.close() }
                }
            }
        }
    }

    override suspend fun setLastModified(path: String, time: Long) {
        if (time <= 0) return
        io {
            try {
                run { c ->
                    val seconds = time / 1000
                    c.setattr(remote(path), FileAttributes.Builder().withAtimeMtime(seconds, seconds).build())
                }
            } catch (_: FileSystemException) {
                // The copy itself is fine without the old time.
            }
        }
    }

    override fun close() {
        synchronized(lock) {
            closed = true
            runCatching { sftp?.close() }
            runCatching { ssh?.disconnect() }
            sftp = null
            ssh = null
        }
    }
}

/**
 * Connects and signs in to an SSH server the way [config] says. The server must show [knownKey]; when that is still
 * empty, the first key seen is handed to [onHostKey] to remember.
 */
internal fun signInSsh(config: NetConfig, knownKey: String, onHostKey: (String) -> Unit): SSHClient {
    val client = SSHClient(DefaultConfig())
    var mismatch: String? = null
    var seen = knownKey
    client.addHostKeyVerifier(object : HostKeyVerifier {
        override fun verify(hostname: String, port: Int, key: PublicKey): Boolean {
            val print = SecurityUtils.getFingerprint(key)
            if (seen.isEmpty()) {
                seen = print
                onHostKey(print)
                return true
            }
            if (seen == print) return true
            mismatch = print
            return false
        }

        override fun findExistingAlgorithms(hostname: String, port: Int): List<String> = emptyList()
    })
    client.connectTimeout = CONNECT_MS
    client.timeout = READ_MS
    try {
        try {
            client.connect(config.host, config.effectivePort)
        } catch (e: Exception) {
            if (mismatch != null) {
                throw FileSystemException(
                    "${config.host} now shows a different server key ($mismatch) than the one remembered. " +
                        "If the server was reinstalled, edit the connection and choose Forget server key.",
                )
            }
            throw e
        }
        try {
            if (config.privateKey.isNotBlank()) {
                val keys = if (config.password.isEmpty()) {
                    client.loadKeys(config.privateKey, null, null)
                } else {
                    client.loadKeys(config.privateKey, null, PasswordUtils.createOneOff(config.password.toCharArray()))
                }
                client.authPublickey(config.user, keys)
            } else {
                client.authPassword(config.user, config.password)
            }
        } catch (e: UserAuthException) {
            throw FileSystemException(
                if (config.privateKey.isNotBlank()) "${config.host} didn't accept the key for ${config.user}" else "Wrong user name or password for ${config.host}",
                e,
            )
        }
        return client
    } catch (e: Exception) {
        runCatching { client.disconnect() }
        throw e
    }
}

private const val CONNECT_MS = 10_000
private const val READ_MS = 30_000

package app.strata.net

import app.strata.vfs.FileEntry
import app.strata.vfs.FileSystemException
import app.strata.vfs.Paths
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import org.apache.commons.net.ftp.FTPFile
import org.apache.commons.net.ftp.FTPReply
import org.apache.commons.net.ftp.FTPSClient
import java.io.ByteArrayInputStream
import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.time.Duration
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * FTP, optionally with explicit TLS. An FTP connection carries one conversation at a time,
 * so a few are kept: a download can run while the folder list refreshes.
 */
class FtpFileSystem(
    config: NetConfig,
    /** Told the fingerprint of a server's own certificate the first time it is trusted. */
    onHostKey: (String) -> Unit = {},
) : RemoteFileSystem(config) {
    /** Checks who answers, on the line for commands and on each line for files. The library itself looks at the dates only. */
    private val certificate: OwnCertificate? =
        if (config.secure) OwnCertificate(allowOwn = config.trustAll, config.hostKey, config.host.trim(), onHostKey) else null

    private class Idle(val client: FTPClient, val since: Long)

    private val idle = ArrayDeque<Idle>()
    @Volatile private var closed = false

    private fun connect(): FTPClient {
        val client: FTPClient = if (config.secure) {
            FTPSClient(config.implicitTls).apply { trustManager = certificate }
        } else {
            FTPClient()
        }
        val wait = if (config.timeoutSeconds > 0) config.timeoutSeconds * 1000 else READ_MS
        client.connectTimeout = if (config.timeoutSeconds > 0) wait else CONNECT_MS
        client.defaultTimeout = wait
        // An old server's names in another encoding; otherwise UTF-8, switched on when the server offers it.
        val charset = config.encoding.takeIf { it.isNotBlank() && runCatching { java.nio.charset.Charset.forName(it) }.isSuccess }
        client.controlEncoding = charset ?: "UTF-8"
        client.autodetectUTF8 = charset == null
        client.connect(config.host, config.effectivePort)
        try {
            if (!FTPReply.isPositiveCompletion(client.replyCode)) {
                throw FileSystemException("${config.host} refused the connection: ${client.replyString.trim()}")
            }
            client.soTimeout = wait
            val user = config.user.ifEmpty { "anonymous" }
            val password = if (config.user.isEmpty()) config.password.ifEmpty { "strata@" } else config.password
            if (!client.login(user, password)) {
                throw FileSystemException(
                    if (config.user.isEmpty()) "${config.host} doesn't allow anonymous sign-in" else "Wrong user name or password for ${config.host}",
                )
            }
            if (client is FTPSClient) {
                client.execPBSZ(0)
                client.execPROT("P")
            }
            if (config.activeMode) client.enterLocalActiveMode() else client.enterLocalPassiveMode()
            client.setFileType(FTP.BINARY_FILE_TYPE)
            client.dataTimeout = Duration.ofMillis(wait.toLong())
            client.listHiddenFiles = true
            client.bufferSize = 64 * 1024
            return client
        } catch (e: Exception) {
            runCatching { client.disconnect() }
            throw e
        }
    }

    private fun borrow(): FTPClient {
        if (closed) throw FileSystemException("The connection to ${config.host} is closed")
        while (true) {
            val candidate = synchronized(idle) { idle.removeLastOrNull() } ?: break
            val fresh = System.currentTimeMillis() - candidate.since < FRESH_MS
            val alive = try {
                candidate.client.isConnected && (fresh || candidate.client.sendNoOp())
            } catch (_: Exception) {
                false
            }
            if (alive) return candidate.client
            runCatching { candidate.client.disconnect() }
        }
        return connect()
    }

    private fun giveBack(client: FTPClient, healthy: Boolean) {
        if (healthy && !closed && client.isConnected) {
            val extra = synchronized(idle) {
                idle.addLast(Idle(client, System.currentTimeMillis()))
                if (idle.size > MAX_IDLE) idle.removeFirst() else null
            }
            extra?.let { runCatching { it.client.disconnect() } }
        } else {
            runCatching { client.disconnect() }
        }
    }

    private fun <T> withClient(block: (FTPClient) -> T): T = guarded {
        val client = borrow()
        var healthy = false
        try {
            val result = block(client)
            healthy = true
            result
        } catch (e: FileSystemException) {
            // The server said no; the connection itself is fine.
            healthy = true
            throw e
        } finally {
            giveBack(client, healthy)
        }
    }

    private fun FTPClient.refusal(what: String): FileSystemException {
        val reply = replyString?.trim().orEmpty().substringAfter(' ', "").ifEmpty { "the server refused" }
        return FileSystemException("$what: $reply")
    }

    private fun FTPFile.toEntry(parent: String): FileEntry? {
        val n = name?.substringAfterLast('/') ?: return null
        if (n.isEmpty() || n == "." || n == "..") return null
        return FileEntry(
            path = Paths.join(parent, n),
            name = n,
            isDirectory = isDirectory,
            size = if (isDirectory) 0 else size.coerceAtLeast(0),
            lastModified = timestamp?.timeInMillis ?: 0,
            isSymlink = isSymbolicLink,
        )
    }

    private fun listRaw(client: FTPClient, path: String): List<FileEntry> {
        val p = Paths.normalize(path)
        val files: Array<FTPFile> = if (client.hasFeature("MLSD")) client.mlistDir(remote(p)) else client.listFiles(remote(p))
        if (!FTPReply.isPositiveCompletion(client.replyCode)) throw client.refusal("Can't open ${Paths.name(p).ifEmpty { "the folder" }}")
        return files.mapNotNull { it?.toEntry(p) }
    }

    override suspend fun list(path: String): List<FileEntry> = io { withClient { listRaw(it, path) } }

    private fun statRaw(client: FTPClient, path: String): FileEntry? {
        val p = Paths.normalize(path)
        if (p == "/") return rootEntry()
        val parent = Paths.parent(p) ?: "/"
        if (client.hasFeature("MLST")) {
            val file = client.mlistFile(remote(p))
            if (file != null) {
                // MLST answers with the full path as the name.
                return file.toEntry(parent)?.copy(path = p, name = Paths.name(p))
            }
            if (client.saysAbsent()) return null
            // Anything else, such as "try again later", says nothing about the file: the folder's list decides.
        }
        val name = Paths.name(p)
        return try {
            listRaw(client, parent).firstOrNull { it.name == name }
        } catch (e: FileSystemException) {
            // Only a folder that isn't there proves that the file isn't. Taking "busy" for "gone" would let a copy
            // write over the file without asking.
            if (client.saysAbsent()) null else throw e
        }
    }

    /** Whether the last answer means that there is no such file or folder, rather than that the server couldn't say. */
    private fun FTPClient.saysAbsent(): Boolean = when (replyCode) {
        550, 553 -> true
        // Some servers use a "try again" code for it and say so only in words.
        450 -> replyString.orEmpty().lowercase().let { "no such" in it || "not found" in it || "no files" in it || "not exist" in it }
        else -> false
    }

    override fun explain(e: Exception): String = certificate?.refusal(config) ?: super.explain(e)

    override suspend fun stat(path: String): FileEntry? = io { withClient { statRaw(it, path) } }

    override suspend fun createDirectory(parent: String, name: String): FileEntry = io {
        checkName(name)
        val path = Paths.join(parent, name)
        withClient { client ->
            if (statRaw(client, path) != null) throw FileSystemException("$name already exists")
            if (!client.makeDirectory(remote(path))) throw client.refusal("Couldn't create $name")
            statRaw(client, path) ?: FileEntry(path, name, isDirectory = true, size = 0, lastModified = System.currentTimeMillis())
        }
    }

    override suspend fun createFile(parent: String, name: String): FileEntry = io {
        checkName(name)
        val path = Paths.join(parent, name)
        withClient { client ->
            if (statRaw(client, path) != null) throw FileSystemException("$name already exists")
            if (!client.storeFile(remote(path), ByteArrayInputStream(ByteArray(0)))) throw client.refusal("Couldn't create $name")
            statRaw(client, path) ?: FileEntry(path, name, isDirectory = false, size = 0, lastModified = System.currentTimeMillis())
        }
    }

    override suspend fun rename(path: String, newName: String): FileEntry = io {
        checkName(newName)
        val p = Paths.normalize(path)
        val target = Paths.join(Paths.parent(p) ?: "/", newName)
        withClient { client ->
            if (target != p && statRaw(client, target) != null) throw FileSystemException("$newName already exists")
            if (!client.rename(remote(p), remote(target))) throw client.refusal("Couldn't rename ${Paths.name(p)}")
            statRaw(client, target) ?: throw FileSystemException("Couldn't rename ${Paths.name(p)}")
        }
    }

    override suspend fun moveFast(source: String, targetPath: String): Boolean = io {
        try {
            withClient { it.rename(remote(source), remote(targetPath)) }
        } catch (_: FileSystemException) {
            false
        }
    }

    override suspend fun delete(path: String) = io {
        withClient { client ->
            val entry = statRaw(client, path) ?: return@withClient
            deleteRaw(client, entry)
        }
    }

    private fun deleteRaw(client: FTPClient, entry: FileEntry) {
        if (entry.isDirectory && !entry.isSymlink) {
            for (child in listRaw(client, entry.path)) deleteRaw(client, child)
            if (!client.removeDirectory(remote(entry.path))) throw client.refusal("Couldn't delete ${entry.name}")
        } else if (!client.deleteFile(remote(entry.path))) {
            throw client.refusal("Couldn't delete ${entry.name}")
        }
    }

    override fun openInput(path: String): InputStream = guarded {
        val client = borrow()
        val raw = try {
            client.retrieveFileStream(remote(path))
        } catch (e: Exception) {
            giveBack(client, false)
            throw e
        }
        if (raw == null) {
            val failure = client.refusal("Can't read ${Paths.name(path)}")
            giveBack(client, true)
            throw failure
        }
        object : FilterInputStream(raw) {
            private var done = false

            override fun read(): Int = `in`.read().also { if (it < 0) finish() }

            override fun read(b: ByteArray, off: Int, len: Int): Int = `in`.read(b, off, len).also { if (it < 0) finish() }

            /** FTP ends a file and loses the line in the same way; only the answer that follows tells which it was. */
            private fun finish() {
                if (done) return
                done = true
                var ok = false
                try {
                    `in`.close()
                    if (!client.completePendingCommand()) {
                        ok = true
                        throw client.refusal("${Paths.name(path)} broke off")
                    }
                    ok = true
                } catch (e: FileSystemException) {
                    throw e
                } catch (e: Exception) {
                    throw FileSystemException("${Paths.name(path)} broke off: ${explain(e)}", e)
                } finally {
                    giveBack(client, ok)
                }
            }

            override fun close() {
                if (done) return
                done = true
                var ok = false
                try {
                    super.close()
                    // Closing early aborts the transfer, which the server reports as a failure: that is fine.
                    client.completePendingCommand()
                    ok = true
                } catch (_: Exception) {
                } finally {
                    giveBack(client, ok)
                }
            }
        }
    }

    override fun keepsPartFiles(path: String): Boolean = true


    override fun openOutput(path: String): OutputStream = guarded {
        val client = borrow()
        val raw = try {
            client.storeFileStream(remote(path))
        } catch (e: Exception) {
            giveBack(client, false)
            throw e
        }
        if (raw == null) {
            val failure = client.refusal("Can't write ${Paths.name(path)}")
            giveBack(client, true)
            throw failure
        }
        object : FilterOutputStream(raw) {
            private var done = false

            override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)

            override fun close() {
                if (done) return
                done = true
                var ok = false
                try {
                    super.close()
                    ok = client.completePendingCommand()
                    if (!ok) throw client.refusal("Couldn't finish writing ${Paths.name(path)}")
                } catch (e: FileSystemException) {
                    ok = true
                    throw e
                } catch (e: Exception) {
                    throw FileSystemException(explain(e), e)
                } finally {
                    giveBack(client, ok)
                }
            }
        }
    }

    override suspend fun setLastModified(path: String, time: Long) {
        if (time <= 0) return
        io {
            try {
                withClient { client ->
                    if (client.hasFeature("MFMT")) {
                        val stamp = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
                        client.setModificationTime(remote(path), stamp.format(Date(time)))
                    }
                }
            } catch (_: FileSystemException) {
                // Not every server lets clients set times; the copy itself is fine.
            }
        }
    }

    override fun close() {
        closed = true
        val all = synchronized(idle) { idle.toList().also { idle.clear() } }
        all.forEach { runCatching { it.client.logout() }; runCatching { it.client.disconnect() } }
    }

    private companion object {
        const val CONNECT_MS = 10_000
        const val READ_MS = 30_000
        const val FRESH_MS = 20_000L
        const val MAX_IDLE = 3
    }
}

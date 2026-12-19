package app.strata.net

import app.strata.vfs.FileEntry
import app.strata.vfs.FileSystemException
import app.strata.vfs.Paths
import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msdtyp.FileTime
import com.hierynomus.mserref.NtStatus
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.msfscc.fileinformation.FileBasicInformation
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2CreateOptions
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.mssmb2.SMBApiException
import com.hierynomus.protocol.commons.EnumWithValue
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.connection.Connection
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.EnumSet
import java.util.concurrent.TimeUnit

/** A Windows or Samba share (SMB 2 and 3). The share's top folder, or [NetConfig.path] inside it, is "/". */
class SmbFileSystem(config: NetConfig) : RemoteFileSystem(config) {
    private val client = SMBClient(
        SmbConfig.builder()
            .withTimeout(30, TimeUnit.SECONDS)
            .withSoTimeout(30, TimeUnit.SECONDS)
            .withMultiProtocolNegotiate(true)
            .build(),
    )
    private var connection: Connection? = null
    private var session: Session? = null
    private var share: DiskShare? = null
    private val lock = Any()
    @Volatile private var closed = false

    private fun share(): DiskShare = synchronized(lock) {
        if (closed) throw FileSystemException("The connection to ${config.host} is closed")
        val have = share
        if (have != null && have.isConnected && connection?.isConnected == true) return have
        drop()
        val conn = client.connect(config.host, config.effectivePort)
        try {
            val auth = if (config.user.isEmpty()) {
                AuthenticationContext.guest()
            } else {
                AuthenticationContext(config.user, config.password.toCharArray(), config.domain.ifEmpty { null })
            }
            val s = conn.authenticate(auth)
            val name = config.share.trim('/', '\\')
            val opened = s.connectShare(name) as? DiskShare
                ?: throw FileSystemException("$name on ${config.host} isn't a shared folder")
            connection = conn
            session = s
            share = opened
            opened
        } catch (e: Exception) {
            runCatching { conn.close(true) }
            throw e
        }
    }

    private fun drop() {
        runCatching { share?.close() }
        runCatching { session?.close() }
        runCatching { connection?.close(true) }
        share = null
        session = null
        connection = null
    }

    private fun <T> run(block: (DiskShare) -> T): T = guarded {
        try {
            block(share())
        } catch (e: SMBApiException) {
            throw e
        } catch (e: FileSystemException) {
            throw e
        } catch (e: Exception) {
            // A dropped connection: sign in again once.
            synchronized(lock) { drop() }
            block(share())
        }
    }

    override fun explain(e: Exception): String {
        if (e is SMBApiException) {
            return when (e.status) {
                NtStatus.STATUS_LOGON_FAILURE, NtStatus.STATUS_PASSWORD_EXPIRED, NtStatus.STATUS_ACCOUNT_DISABLED ->
                    "Wrong user name or password for ${config.host}"
                NtStatus.STATUS_ACCESS_DENIED -> "${config.user.ifEmpty { "A guest" }} isn't allowed to do that on ${config.host}"
                NtStatus.STATUS_BAD_NETWORK_NAME -> "${config.host} has no shared folder named ${config.share}"
                NtStatus.STATUS_OBJECT_NAME_NOT_FOUND, NtStatus.STATUS_OBJECT_PATH_NOT_FOUND -> "That file or folder isn't there any more"
                NtStatus.STATUS_OBJECT_NAME_COLLISION -> "Something with that name already exists"
                NtStatus.STATUS_SHARING_VIOLATION -> "The file is in use on ${config.host}"
                NtStatus.STATUS_DISK_FULL -> "${config.host} is out of space"
                else -> "${config.host} refused: ${e.status}"
            }
        }
        return super.explain(e)
    }

    /** SMB paths use backslashes and have no leading one; the top is "". */
    private fun smb(path: String): String = remote(path).trim('/').replace('/', '\\')

    private fun isDirectory(attributes: Long): Boolean =
        EnumWithValue.EnumUtils.isSet(attributes, FileAttributes.FILE_ATTRIBUTE_DIRECTORY)

    private fun isHidden(attributes: Long): Boolean =
        EnumWithValue.EnumUtils.isSet(attributes, FileAttributes.FILE_ATTRIBUTE_HIDDEN)

    override suspend fun space(path: String): app.strata.vfs.StorageSpace? = io {
        val info = share().shareInformation
        app.strata.vfs.StorageSpace(info.totalSpace - info.freeSpace, info.totalSpace)
    }

    override suspend fun list(path: String): List<FileEntry> = io {
        val p = Paths.normalize(path)
        run { s ->
            s.list(smb(p)).mapNotNull { info ->
                val name = info.fileName
                if (name == "." || name == "..") return@mapNotNull null
                val dir = isDirectory(info.fileAttributes)
                FileEntry(
                    path = Paths.join(p, name),
                    name = name,
                    isDirectory = dir,
                    size = if (dir) 0 else info.endOfFile,
                    lastModified = info.lastWriteTime.toEpochMillis(),
                    isHidden = name.startsWith(".") || isHidden(info.fileAttributes),
                )
            }
        }
    }

    private fun statRaw(s: DiskShare, path: String): FileEntry? {
        val p = Paths.normalize(path)
        if (p == "/") return rootEntry()
        val target = smb(p)
        if (!s.fileExists(target) && !s.folderExists(target)) return null
        val info = s.getFileInformation(target)
        val dir = info.standardInformation.isDirectory
        return FileEntry(
            path = p,
            name = Paths.name(p),
            isDirectory = dir,
            size = if (dir) 0 else info.standardInformation.endOfFile,
            lastModified = info.basicInformation.lastWriteTime.toEpochMillis(),
            isHidden = Paths.name(p).startsWith(".") || isHidden(info.basicInformation.fileAttributes),
        )
    }

    override suspend fun stat(path: String): FileEntry? = io { run { statRaw(it, path) } }

    override suspend fun createDirectory(parent: String, name: String): FileEntry = io {
        checkName(name)
        val path = Paths.join(parent, name)
        run { s ->
            if (statRaw(s, path) != null) throw FileSystemException("$name already exists")
            s.mkdir(smb(path))
            statRaw(s, path) ?: throw FileSystemException("Couldn't create $name")
        }
    }

    override suspend fun createFile(parent: String, name: String): FileEntry = io {
        checkName(name)
        val path = Paths.join(parent, name)
        run { s ->
            if (statRaw(s, path) != null) throw FileSystemException("$name already exists")
            s.openFile(
                smb(path), EnumSet.of(AccessMask.GENERIC_WRITE), null, SMB2ShareAccess.ALL,
                SMB2CreateDisposition.FILE_CREATE, null,
            ).close()
            statRaw(s, path) ?: throw FileSystemException("Couldn't create $name")
        }
    }

    private fun move(s: DiskShare, from: String, to: String) {
        val entry = s.open(
            smb(from), EnumSet.of(AccessMask.DELETE, AccessMask.GENERIC_WRITE), null, SMB2ShareAccess.ALL,
            SMB2CreateDisposition.FILE_OPEN, null,
        )
        try {
            entry.rename(smb(to), false)
        } finally {
            runCatching { entry.close() }
        }
    }

    override suspend fun rename(path: String, newName: String): FileEntry = io {
        checkName(newName)
        val p = Paths.normalize(path)
        val target = Paths.join(Paths.parent(p) ?: "/", newName)
        run { s ->
            if (!target.equals(p, ignoreCase = true) && statRaw(s, target) != null) throw FileSystemException("$newName already exists")
            move(s, p, target)
            statRaw(s, target) ?: throw FileSystemException("Couldn't rename ${Paths.name(p)}")
        }
    }

    override suspend fun moveFast(source: String, targetPath: String): Boolean = io {
        try {
            run { move(it, source, targetPath) }
            true
        } catch (_: FileSystemException) {
            false
        }
    }

    override suspend fun delete(path: String) = io {
        run { s ->
            val target = smb(path)
            when {
                s.folderExists(target) -> s.rmdir(target, true)
                s.fileExists(target) -> s.rm(target)
            }
        }
    }

    override fun openInput(path: String): InputStream = run { s ->
        val file = s.openFile(
            smb(path), EnumSet.of(AccessMask.GENERIC_READ), null, SMB2ShareAccess.ALL,
            SMB2CreateDisposition.FILE_OPEN, EnumSet.of(SMB2CreateOptions.FILE_SEQUENTIAL_ONLY),
        )
        object : FilterInputStream(file.inputStream) {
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


    override fun openOutput(path: String): OutputStream = run { s ->
        val file = s.openFile(
            smb(path), EnumSet.of(AccessMask.GENERIC_WRITE), null, SMB2ShareAccess.ALL,
            SMB2CreateDisposition.FILE_OVERWRITE_IF, null,
        )
        object : FilterOutputStream(file.outputStream) {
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
                run { s ->
                    val entry = s.open(
                        smb(path), EnumSet.of(AccessMask.FILE_WRITE_ATTRIBUTES), null, SMB2ShareAccess.ALL,
                        SMB2CreateDisposition.FILE_OPEN, null,
                    )
                    try {
                        val keep = FileBasicInformation.DONT_SET
                        entry.setFileInformation(FileBasicInformation(keep, keep, FileTime.ofEpochMillis(time), keep, 0))
                    } finally {
                        runCatching { entry.close() }
                    }
                }
            } catch (_: FileSystemException) {
                // The copy itself is fine without the old time.
            }
        }
    }

    override fun close() {
        synchronized(lock) {
            closed = true
            drop()
        }
        runCatching { client.close() }
    }
}

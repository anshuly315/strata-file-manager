package app.strata.elevated

import android.os.ParcelFileDescriptor
import app.strata.vfs.FileEntry
import app.strata.vfs.FileSystem
import app.strata.vfs.FileSystemException
import app.strata.vfs.Paths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicLong

/** A [FileSystem] whose every call is carried out by the privileged helper. */
class ElevatedFileSystem(internal val helper: IFileHelper) : FileSystem {
    override val id: String = "elevated"
    private val nextId = AtomicLong(1)

    override suspend fun list(path: String): List<FileEntry> = call {
        ParcelFileDescriptor.AutoCloseInputStream(helper.list(path)).bufferedReader().useLines { lines ->
            lines.mapNotNull { parse(it, path, null) }.toList()
        }
    }

    override suspend fun stat(path: String): FileEntry? = call {
        helper.stat(path).takeIf { it.isNotEmpty() }?.let { parse(it, Paths.parent(path) ?: "/", Paths.normalize(path)) }
    }

    override suspend fun createDirectory(parent: String, name: String): FileEntry = call {
        checkName(name)
        val path = Paths.join(parent, name)
        helper.createDirectory(path)
        entryOrThrow(path)
    }

    override suspend fun createFile(parent: String, name: String): FileEntry = call {
        checkName(name)
        val path = Paths.join(parent, name)
        helper.createFile(path)
        entryOrThrow(path)
    }

    override suspend fun rename(path: String, newName: String): FileEntry = call {
        checkName(newName)
        val target = Paths.join(Paths.parent(path) ?: "/", newName)
        if (helper.stat(target).isNotEmpty()) throw FileSystemException("$newName already exists")
        if (!helper.rename(path, target)) throw FileSystemException("Couldn't rename ${Paths.name(path)}")
        entryOrThrow(target)
    }

    override suspend fun moveFast(source: String, targetPath: String): Boolean = call { helper.rename(source, targetPath) }

    override suspend fun delete(path: String) = call { helper.delete(path) }

    override fun openInput(path: String): InputStream {
        val streamId = nextId.getAndIncrement()
        val pfd = guard { helper.openRead(path, streamId) }
        return object : FilterInputStream(ParcelFileDescriptor.AutoCloseInputStream(pfd)) {
            private var closed = false
            private var sawEnd = false

            override fun read(): Int = super.read().also { if (it < 0) sawEnd = true }

            override fun read(b: ByteArray, off: Int, len: Int): Int =
                super.read(b, off, len).also { if (it < 0) sawEnd = true }

            override fun close() {
                if (closed) return
                closed = true
                super.close()
                val error = guard { helper.finish(streamId) }
                // A reader that stops early breaks the pipe on purpose; that isn't a failure.
                if (sawEnd && error.isNotEmpty()) throw IOException(error)
            }
        }
    }

    override fun keepsPartFiles(path: String): Boolean = true


    override fun openOutput(path: String): OutputStream {
        val streamId = nextId.getAndIncrement()
        val pfd = guard { helper.openWrite(path, streamId) }
        return object : FilterOutputStream(ParcelFileDescriptor.AutoCloseOutputStream(pfd)) {
            private var closed = false
            override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)
            override fun close() {
                if (closed) return
                closed = true
                super.close()
                val error = guard { helper.finish(streamId) }
                if (error.isNotEmpty()) throw IOException(error)
            }
        }
    }

    override suspend fun setLastModified(path: String, time: Long) {
        call { helper.setLastModified(path, time) }
    }

    suspend fun chmod(path: String, mode: Int) = call { helper.chmod(path, mode) }

    private fun entryOrThrow(path: String): FileEntry =
        helper.stat(path).takeIf { it.isNotEmpty() }?.let { parse(it, Paths.parent(path) ?: "/", Paths.normalize(path)) }
            ?: throw FileSystemException("${Paths.name(path)} could not be read back")

    private fun parse(line: String, dir: String, fullPath: String?): FileEntry? {
        val parts = line.split('\t', limit = 5)
        if (parts.size < 5) return null
        val name = if (fullPath != null) Paths.name(fullPath).ifEmpty { "/" } else FileHelperImpl.unescape(parts[4])
        val isDir = parts[0].endsWith("d")
        return FileEntry(
            path = fullPath ?: Paths.join(dir, name),
            name = name,
            isDirectory = isDir,
            size = parts[1].toLongOrNull() ?: 0,
            lastModified = parts[2].toLongOrNull() ?: 0,
            isSymlink = parts[0].startsWith("l"),
            permissions = permissionString(parts[3].toIntOrNull(8) ?: 0),
        )
    }

    private fun checkName(name: String) {
        if (name.isBlank() || name == "." || name == ".." || name.contains('/') || name.contains('\u0000')) {
            throw FileSystemException("\"$name\" isn't a valid name")
        }
    }

    private suspend fun <T> call(block: () -> T): T = withContext(Dispatchers.IO) { guard(block) }

    /** Turns helper and binder failures into [FileSystemException] with a readable message. */
    private fun <T> guard(block: () -> T): T = try {
        block()
    } catch (e: FileSystemException) {
        throw e
    } catch (e: IllegalStateException) {
        throw FileSystemException(e.message ?: "The helper refused the request", e)
    } catch (e: android.os.RemoteException) {
        throw FileSystemException("Elevated access stopped. Turn it on again in Elevated access.", e)
    } catch (e: SecurityException) {
        throw FileSystemException("Elevated access was refused", e)
    }

    companion object {
        /** 0755 -> "rwxr-xr-x". */
        fun permissionString(mode: Int): String {
            val out = StringBuilder(9)
            for (shift in intArrayOf(6, 3, 0)) {
                val bits = mode shr shift and 7
                out.append(if (bits and 4 != 0) 'r' else '-')
                out.append(if (bits and 2 != 0) 'w' else '-')
                out.append(if (bits and 1 != 0) 'x' else '-')
            }
            return out.toString()
        }
    }
}

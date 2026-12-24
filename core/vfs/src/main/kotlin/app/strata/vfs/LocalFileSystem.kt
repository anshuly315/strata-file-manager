package app.strata.vfs

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions

/** Files the app can reach with normal storage access (All files access on Android). */
class LocalFileSystem : FileSystem {
    override val id: String = "local"

    override suspend fun list(path: String): List<FileEntry> = withContext(Dispatchers.IO) {
        val dir = File(path)
        val children = dir.listFiles()
            ?: throw FileSystemException(
                if (!dir.exists()) "$path does not exist" else "Can't open $path: access denied",
            )
        children.map { it.toEntry() }
    }

    override suspend fun stat(path: String): FileEntry? = withContext(Dispatchers.IO) {
        val f = File(path)
        if (f.exists() || Files.isSymbolicLink(f.toPath())) f.toEntry() else null
    }

    override suspend fun createDirectory(parent: String, name: String): FileEntry = withContext(Dispatchers.IO) {
        checkName(name)
        val f = File(parent, name)
        if (f.exists()) throw FileSystemException("$name already exists")
        if (!f.mkdir()) throw FileSystemException("Couldn't create $name")
        f.toEntry()
    }

    override suspend fun createFile(parent: String, name: String): FileEntry = withContext(Dispatchers.IO) {
        checkName(name)
        val f = File(parent, name)
        if (!f.createNewFile()) throw FileSystemException("$name already exists")
        f.toEntry()
    }

    override suspend fun rename(path: String, newName: String): FileEntry = withContext(Dispatchers.IO) {
        checkName(newName)
        val f = File(path)
        val target = File(f.parentFile, newName)
        if (target.exists() && !target.path.equals(f.path, ignoreCase = true)) {
            throw FileSystemException("$newName already exists")
        }
        try {
            Files.move(f.toPath(), target.toPath())
        } catch (e: Exception) {
            throw FileSystemException("Couldn't rename ${f.name}", e)
        }
        target.toEntry()
    }

    override suspend fun moveFast(source: String, targetPath: String): Boolean = withContext(Dispatchers.IO) {
        try {
            Files.move(File(source).toPath(), File(targetPath).toPath(), StandardCopyOption.ATOMIC_MOVE)
            true
        } catch (_: Exception) {
            false
        }
    }

    override suspend fun delete(path: String) = withContext(Dispatchers.IO) {
        val f = File(path)
        if (!deleteTree(f) && f.exists()) throw FileSystemException("Couldn't delete ${f.name}")
    }

    /** Deletes [f] and what is in it. A link is removed itself; what it points to is never entered. */
    private fun deleteTree(f: File): Boolean {
        if (f.isDirectory && !Files.isSymbolicLink(f.toPath())) f.listFiles()?.forEach { if (!deleteTree(it)) return false }
        return f.delete() || !Files.exists(f.toPath(), LinkOption.NOFOLLOW_LINKS)
    }

    override fun openInput(path: String): InputStream = File(path).inputStream()

    override fun openOutput(path: String): OutputStream = File(path).outputStream()

    override fun keepsPartFiles(path: String): Boolean = true

    override fun openAppend(path: String): OutputStream? = java.io.FileOutputStream(File(path), true)

    override suspend fun setLastModified(path: String, time: Long) {
        withContext(Dispatchers.IO) { File(path).setLastModified(time) }
    }

    private fun checkName(name: String) {
        if (name.isBlank() || name == "." || name == ".." || name.contains('/') || name.contains('\u0000')) {
            throw FileSystemException("\"$name\" isn't a valid name")
        }
    }

    private fun File.toEntry(): FileEntry {
        val p = toPath()
        val link = Files.isSymbolicLink(p)
        val perms = try {
            PosixFilePermissions.toString(Files.getPosixFilePermissions(p, LinkOption.NOFOLLOW_LINKS))
        } catch (_: Exception) {
            null
        }
        val dir = isDirectory
        return FileEntry(
            path = Paths.normalize(absolutePath),
            name = name,
            isDirectory = dir,
            size = if (dir) 0 else length(),
            lastModified = lastModified(),
            isSymlink = link,
            permissions = perms,
        )
    }
}

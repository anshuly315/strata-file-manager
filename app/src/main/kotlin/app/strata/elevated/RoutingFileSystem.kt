package app.strata.elevated

import app.strata.net.Net
import app.strata.vfs.FileEntry
import app.strata.vfs.FileSystem
import app.strata.vfs.Paths
import java.io.InputStream
import java.io.OutputStream

/**
 * Sends each path to the right place: normal storage access where that works, the
 * privileged helper for Android/data, Android/obb and everything outside shared storage,
 * and a network connection for everything under [Net.ROOT].
 * Falls back to normal access when no helper is connected.
 */
class RoutingFileSystem(
    private val local: FileSystem,
    private val remote: FileSystem? = null,
    private val elevated: () -> FileSystem?,
) : FileSystem {
    // One id for both routes, so the copy engine may try a same-volume move between them.
    override val id: String = "device"

    /** True when [path] can't be read as an ordinary file on the phone: it is behind the helper or on the network. */
    fun needsCopyToOpen(path: String): Boolean = isRemote(path) || (needsHelper(path) && elevated() != null)

    private fun route(path: String): FileSystem = when {
        remote != null && isRemote(path) -> remote
        needsHelper(path) -> elevated() ?: local
        else -> local
    }

    override suspend fun list(path: String): List<FileEntry> = route(path).list(path)

    override suspend fun stat(path: String): FileEntry? = route(path).stat(path)

    override suspend fun createDirectory(parent: String, name: String): FileEntry =
        route(Paths.join(parent, name)).createDirectory(parent, name)

    override suspend fun createFile(parent: String, name: String): FileEntry =
        route(Paths.join(parent, name)).createFile(parent, name)

    override suspend fun rename(path: String, newName: String): FileEntry = route(path).rename(path, newName)

    override suspend fun moveFast(source: String, targetPath: String): Boolean {
        if (isRemote(source) || isRemote(targetPath)) {
            // Between the phone and a server, or between two servers, the bytes have to be copied.
            return remote != null && isRemote(source) && isRemote(targetPath) && remote.moveFast(source, targetPath)
        }
        val helper = elevated()
        return if (helper != null && (needsHelper(source) || needsHelper(targetPath))) {
            helper.moveFast(source, targetPath)
        } else {
            local.moveFast(source, targetPath)
        }
    }

    override suspend fun delete(path: String) = route(path).delete(path)

    override fun openInput(path: String): InputStream = route(path).openInput(path)

    override fun openOutput(path: String): OutputStream = route(path).openOutput(path)

    override fun keepsPartFiles(path: String): Boolean = route(path).keepsPartFiles(path)
    override fun keepsOldUntilClosed(path: String): Boolean = route(path).keepsOldUntilClosed(path)

    override fun openAppend(path: String): OutputStream? = route(path).openAppend(path)

    override suspend fun space(path: String): app.strata.vfs.StorageSpace? = route(path).space(path)
    override fun sharesLinks(path: String): Boolean = route(path).sharesLinks(path)
    override suspend fun thumbnail(path: String, px: Int): ByteArray? = route(path).thumbnail(path, px)
    override suspend fun shareLink(path: String): app.strata.vfs.ShareLink? = route(path).shareLink(path)

    override suspend fun setLastModified(path: String, time: Long) = route(path).setLastModified(path, time)

    companion object {
        private val sharedStorage = Regex("^/storage/[^/]+(/\\d+)?(/.*)?$")
        private val appFolders = Regex("^/storage/[^/]+(/\\d+)?/Android/(data|obb)(/.*)?$")
        private val volumeParents = setOf("/storage", "/storage/emulated")

        /** True for a network connection's folder and everything in it. */
        fun isRemote(path: String): Boolean = Paths.isInside(Paths.normalize(path), Net.ROOT)

        /** True for files that are deleted outright because no recycle bin can hold them: those are on the phone's storage, cards and drives. */
        fun skipsTrash(path: String): Boolean = needsHelper(path) || isRemote(path)

        /** True for paths that normal storage access can't see. */
        fun needsHelper(path: String): Boolean {
            val p = Paths.normalize(path)
            if (isRemote(p)) return false
            if (p in volumeParents) return true
            if (appFolders.matches(p)) return true
            return !sharedStorage.matches(p)
        }
    }
}

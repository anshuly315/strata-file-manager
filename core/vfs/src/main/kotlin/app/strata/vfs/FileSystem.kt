package app.strata.vfs

import java.io.InputStream
import java.io.OutputStream

/**
 * A place files live: local storage, a privileged helper, an archive or a network share.
 * Every screen and every operation works through this interface, so a new location
 * only has to implement it.
 */
interface FileSystem {
    /** Stable id, e.g. "local" or "root". */
    val id: String

    suspend fun list(path: String): List<FileEntry>

    /** The entry at [path], or null if nothing is there. */
    suspend fun stat(path: String): FileEntry?

    suspend fun createDirectory(parent: String, name: String): FileEntry

    suspend fun createFile(parent: String, name: String): FileEntry

    /** Renames in place, keeping the item in the same folder. */
    suspend fun rename(path: String, newName: String): FileEntry

    /**
     * Moves within this file system without copying bytes, when possible.
     * Returns false if the move needs a copy (for example across volumes).
     */
    suspend fun moveFast(source: String, targetPath: String): Boolean

    /** Deletes a file, or a folder with everything inside it. */
    suspend fun delete(path: String)

    fun openInput(path: String): InputStream

    fun openOutput(path: String): OutputStream

    suspend fun setLastModified(path: String, time: Long) {}

    /**
     * Whether a file being written to [path] can be kept under a hidden name beside it and given its real
     * name only once it is whole. That takes a cheap, dependable rename. Where this is false, a copy that
     * stops half way removes what it wrote instead; see [putFile].
     */
    fun keepsPartFiles(path: String): Boolean = false

    /**
     * Whether the file at [path] stays as it is until the stream from [openOutput] is closed, as with an upload that is
     * sent in one go. Such a stream is [Abandonable].
     */
    fun keepsOldUntilClosed(path: String): Boolean = false

    /** Opens [path] to add to its end, so a stopped copy can go on where it left off. Null if this place can't. */
    fun openAppend(path: String): OutputStream? = null

    /** How full the storage holding [path] is, or null if this place can't say. */
    suspend fun space(path: String = "/"): StorageSpace? = null

    /**
     * A small picture of [path] (JPEG or PNG bytes) made by the service itself, about [px] across, or null
     * when it has none. Cloud drives make these for photos, videos and documents without a download.
     */
    suspend fun thumbnail(path: String, px: Int): ByteArray? = null

    /** Whether [path] is somewhere that can make a link to share, e.g. a cloud drive. */
    fun sharesLinks(path: String): Boolean = false

    /** A web link to [path] that others can open, made on the service; null when this place can't. */
    suspend fun shareLink(path: String): ShareLink? = null
}

/** A link made to share a file. [expires] is when it stops working, in epoch millis, or null for never. */
data class ShareLink(val url: String, val expires: Long? = null)

open class FileSystemException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** How full a storage is. [total] is null when the service sets no limit. */
data class StorageSpace(val used: Long, val total: Long?) {
    val free: Long? get() = total?.let { (it - used).coerceAtLeast(0) }
}

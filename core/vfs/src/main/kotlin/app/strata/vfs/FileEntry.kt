package app.strata.vfs

/** One item in a folder listing, independent of where it lives. */
data class FileEntry(
    /** Absolute path within its [FileSystem], using '/' as separator. */
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    /** Size in bytes; 0 for folders. */
    val size: Long,
    /** Last modified time in epoch milliseconds. */
    val lastModified: Long,
    val isHidden: Boolean = name.startsWith("."),
    val isSymlink: Boolean = false,
    /** Unix permission string such as "rwxr-x---", when known. */
    val permissions: String? = null,
) {
    /** Lower-case extension without the dot, or "" for folders and files without one. */
    val extension: String
        get() = if (isDirectory) "" else name.substringAfterLast('.', "").lowercase()
}

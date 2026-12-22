package app.strata.vfs

import java.io.Closeable
import java.io.File
import java.util.zip.ZipFile

/**
 * A comic book opened for reading: an archive of pictures (.cbz, .cbr, .cb7, .cbt), a page at a time.
 * A .cbz is read in place. The other kinds can't be read from the middle, so they are unpacked once
 * into [scratch] and read from there; [close] removes that copy.
 */
class Comic private constructor(
    private val zip: ZipFile?,
    private val unpacked: File?,
    /** The pages in reading order, by their names inside the book. */
    val pages: List<String>,
) : Closeable {
    /** One page's picture file as bytes, or null if it can't be read. */
    fun page(index: Int): ByteArray? {
        val name = pages.getOrNull(index) ?: return null
        return try {
            if (zip != null) {
                zip.getEntry(name)?.let { entry -> zip.getInputStream(entry).use { it.readBytes() } }
            } else {
                File(unpacked, name).takeIf { it.isFile }?.readBytes()
            }
        } catch (_: Exception) {
            null
        }
    }

    override fun close() {
        runCatching { zip?.close() }
        unpacked?.deleteRecursively()
    }

    companion object {
        val types = setOf("cbz", "cbr", "cb7", "cbt")
        private val pictures = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "avif")

        private fun isPage(path: String): Boolean {
            val parts = path.split('/')
            return path.substringAfterLast('.', "").lowercase() in pictures &&
                parts.none { it.startsWith(".") || it == "__MACOSX" }
        }

        /** Folder by folder, numbers in names counted as numbers ("2" before "10"). */
        private fun inOrder(names: List<String>): List<String> =
            names.filter(::isPage).sortedWith { a, b -> NaturalOrder.compare(a.lowercase(), b.lowercase()) }

        fun open(file: File, scratch: File, isCancelled: () -> Boolean = { false }): Comic {
            if (file.extension.lowercase() == "cbz") {
                val zip = try {
                    ZipFile(file)
                } catch (e: Exception) {
                    throw ArchiveException("${file.name} isn't a comic Strata can read, or it is damaged", e)
                }
                val names = ArrayList<String>()
                val entries = zip.entries()
                while (entries.hasMoreElements()) entries.nextElement().let { if (!it.isDirectory) names += it.name }
                return Comic(zip, null, inOrder(names))
            }
            scratch.deleteRecursively()
            Archives.extract(file, scratch, isCancelled = isCancelled)
            val base = scratch.canonicalFile
            val names = base.walkTopDown().filter { it.isFile }.map { it.path.removePrefix(base.path).replace(File.separatorChar, '/').trimStart('/') }.toList()
            return Comic(null, base, inOrder(names))
        }
    }
}

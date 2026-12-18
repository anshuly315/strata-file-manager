package app.strata.skin

import java.io.File
import java.util.zip.ZipFile

/**
 * Reads the files in a MiXplorer theme (.mit, a zip). Some themes were written with wrong sizes in the
 * header before each file, which a zip read from start to end trips over, so the zip's own index at
 * its end is used, as other zip tools do.
 */
object MitZip {
    private const val MAX_FILES = 600
    private const val MAX_FILE_BYTES = 8 * 1024 * 1024

    /** Each file's path and contents, skipping folders and files too large for a theme. */
    fun read(bytes: ByteArray, wanted: (String) -> Boolean = { true }): Map<String, ByteArray> {
        val temp = File.createTempFile("theme", ".mit")
        try {
            temp.writeBytes(bytes)
            ZipFile(temp).use { zip ->
                val out = LinkedHashMap<String, ByteArray>()
                for (e in zip.entries().asSequence().take(MAX_FILES)) {
                    if (e.isDirectory || e.size > MAX_FILE_BYTES || !wanted(e.name)) continue
                    out[e.name] = zip.getInputStream(e).use { it.readBytes() }
                }
                return out
            }
        } finally {
            temp.delete()
        }
    }
}

package app.strata.vfs

import java.io.File
import java.io.RandomAccessFile

/**
 * A quick look at a PDF without reading it: whether it has both its ends ([complete]), whether its table of contents is
 * also where it says ([whole]; readers can often do without), and whether it is encrypted.
 */
class PdfCheck private constructor(val complete: Boolean, val whole: Boolean, val encrypted: Boolean) {
    companion object {
        private const val ENDS = 4096

        fun of(file: File): PdfCheck = runCatching {
            RandomAccessFile(file, "r").use { f ->
                fun part(at: Long, size: Int = ENDS): String {
                    val from = at.coerceIn(0, f.length())
                    val bytes = ByteArray(minOf(size.toLong(), f.length() - from).toInt())
                    f.seek(from)
                    f.readFully(bytes)
                    return String(bytes, Charsets.ISO_8859_1)
                }
                // Some programs put a few bytes before the start; readers allow for 1024. Places count from the mark.
                val start = part(0, 1024 + 5).indexOf("%PDF-")
                val end = part(f.length() - ENDS)
                // The last lines say where the table of contents is: a file cut short has no such lines.
                val table = Regex("""startxref\s+(\d+)\s+%%EOF""").findAll(end).lastOrNull()?.groupValues?.get(1)?.toLongOrNull()
                if (start < 0 || table == null) return@use PdfCheck(complete = false, whole = false, encrypted = false)
                val there = listOf(table, table + start).map { part(it) }.firstOrNull { Regex("""\s*(xref\b|\d+\s+\d+\s+obj\b)""").matchesAt(it, 0) }
                PdfCheck(complete = true, whole = there != null, encrypted = "/Encrypt" in end || there != null && "/Encrypt" in there)
            }
        }.getOrDefault(PdfCheck(complete = false, whole = false, encrypted = false))
    }
}

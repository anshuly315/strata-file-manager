package app.strata.vfs

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.charset.Charset

/** A text file as the editor holds it: the text with "\n" line ends, and how it was stored. */
data class TextDocument(
    val text: String,
    val charset: Charset = Charsets.UTF_8,
    /** True if the file starts with a byte order mark, which is written back on save. */
    val bom: Boolean = false,
    /** "\n", "\r\n" or "\r": what lines end with in the file. */
    val lineEnd: String = "\n",
    /** True if the bytes don't look like text. */
    val binary: Boolean = false,
) {
    val encodingLabel: String
        get() = when (charset) {
            Charsets.UTF_8 -> if (bom) "UTF-8 with BOM" else "UTF-8"
            Charsets.UTF_16LE -> "UTF-16 LE"
            Charsets.UTF_16BE -> "UTF-16 BE"
            else -> charset.name()
        }

    val lineEndLabel: String
        get() = when (lineEnd) {
            "\r\n" -> "Windows line ends"
            "\r" -> "Old Mac line ends"
            else -> "Unix line ends"
        }
}

class TextTooLargeException(val limit: Int) : Exception("The file is larger than the editor's limit")

object TextFiles {
    /**
     * Extensions that open in the editor when tapped. Left out: ts (also a video format) and
     * html (better in a browser); any file can still be opened with "Edit as text".
     */
    val editable: Set<String> = FileTypes.code + setOf(
        "txt", "md", "markdown", "csv", "tsv", "log", "ini", "cfg", "conf", "config", "prop", "properties", "env",
        "rc", "list", "srt", "vtt", "sub", "lrc", "nfo", "diff", "patch", "tex", "rst", "plist", "gitignore",
        "scss", "less", "vue", "ps1", "cmd", "mk", "cmake", "pro", "smali", "m3u", "m3u8", "cue",
        "ics", "vcf", "proto", "graphql", "r", "pl", "scala", "groovy", "zsh", "bash", "fish", "awk", "sed",
    ) - setOf("ts", "html")

    /** Reads a whole stream, failing with [TextTooLargeException] past [limit] bytes. */
    fun readAll(input: InputStream, limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(32 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            if (out.size() + n > limit) throw TextTooLargeException(limit)
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }

    fun decode(bytes: ByteArray): TextDocument {
        val (charset, skip) = when {
            bytes.startsWith(0xEF, 0xBB, 0xBF) -> Charsets.UTF_8 to 3
            bytes.startsWith(0xFF, 0xFE) -> Charsets.UTF_16LE to 2
            bytes.startsWith(0xFE, 0xFF) -> Charsets.UTF_16BE to 2
            else -> Charsets.UTF_8 to 0
        }
        // A zero byte in the first stretch means this isn't text, unless it is UTF-16.
        val binary = charset == Charsets.UTF_8 && (0 until minOf(bytes.size, 8192)).any { bytes[it] == 0.toByte() }
        val raw = String(bytes, skip, bytes.size - skip, charset)
        val lineEnd = when {
            "\r\n" in raw -> "\r\n"
            '\r' in raw -> "\r"
            else -> "\n"
        }
        val text = if (lineEnd == "\n") raw else raw.replace("\r\n", "\n").replace('\r', '\n')
        return TextDocument(text, charset, bom = skip > 0, lineEnd = lineEnd, binary = binary)
    }

    /** The bytes to store for [text], in the encoding and line ends [like] was read with. */
    fun encode(text: String, like: TextDocument): ByteArray {
        val body = (if (like.lineEnd == "\n") text else text.replace("\n", like.lineEnd)).toByteArray(like.charset)
        if (!like.bom) return body
        val mark = when (like.charset) {
            Charsets.UTF_16LE -> byteArrayOf(0xFF.toByte(), 0xFE.toByte())
            Charsets.UTF_16BE -> byteArrayOf(0xFE.toByte(), 0xFF.toByte())
            else -> byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        }
        return mark + body
    }

    /** Where each match of [query] starts in [text], up to [max] matches. */
    fun find(text: String, query: String, ignoreCase: Boolean = true, max: Int = 5000): List<Int> {
        if (query.isEmpty()) return emptyList()
        val found = ArrayList<Int>()
        var at = text.indexOf(query, 0, ignoreCase)
        while (at >= 0 && found.size < max) {
            found += at
            at = text.indexOf(query, at + query.length, ignoreCase)
        }
        return found
    }

    /** The offset where line [line] (counted from 1) starts, clamped to the text. */
    fun lineStart(text: String, line: Int): Int {
        var offset = 0
        repeat((line - 1).coerceAtLeast(0)) {
            val next = text.indexOf('\n', offset)
            if (next < 0) return offset
            offset = next + 1
        }
        return offset
    }

    private fun ByteArray.startsWith(vararg head: Int): Boolean =
        size >= head.size && head.indices.all { this[it] == head[it].toByte() }
}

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
            TextFiles.WESTERN -> "Western (Windows-1252)"
            else -> TextFiles.readings.firstOrNull { it.second.equals(charset.name(), ignoreCase = true) }?.first ?: charset.name()
        }

    val lineEndLabel: String
        get() = when (lineEnd) {
            "\r\n" -> "Windows line ends"
            "\r" -> "Old Mac line ends"
            else -> "Unix line ends"
        }
}

class TextTooLargeException(val limit: Int) : Exception("The file is larger than the editor's limit")

/** The text holds a character its file's encoding has no room for; saving would lose it. */
class UnencodableTextException(val character: String, val line: Int, val encoding: String) :
    Exception("\"$character\" on line $line can't be stored as $encoding")

object TextFiles {
    /** The usual encoding of older Western European text files, which can show any byte. */
    val WESTERN: Charset = Charset.forName("windows-1252")

    /** The encodings a file can be saved in, by the name the editor shows: charset and whether a byte order mark is written. */
    val encodings: List<Triple<String, Charset, Boolean>> = listOf(
        Triple("UTF-8", Charsets.UTF_8, false),
        Triple("UTF-8 with BOM", Charsets.UTF_8, true),
        Triple("UTF-16 LE", Charsets.UTF_16LE, true),
        Triple("UTF-16 BE", Charsets.UTF_16BE, true),
        Triple("Western (Windows-1252)", WESTERN, false),
    )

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
        // Without a byte order mark, bytes that aren't valid UTF-8 are taken as Windows-1252. Read as UTF-8 they
        // would become replacement marks, and saving would write those marks over the real letters.
        val chosen = if (skip == 0 && !binary && !isUtf8(bytes)) WESTERN else charset
        val raw = String(bytes, skip, bytes.size - skip, chosen)
        val lineEnd = when {
            "\r\n" in raw -> "\r\n"
            '\r' in raw -> "\r"
            else -> "\n"
        }
        val text = if (lineEnd == "\n") raw else raw.replace("\r\n", "\n").replace('\r', '\n')
        return TextDocument(text, chosen, bom = skip > 0, lineEnd = lineEnd, binary = binary)
    }

    /** Encodings a file can be read again in when its letters look wrong, by the name the editor shows. */
    val readings: List<Pair<String, String>> = listOf(
        "UTF-8" to "UTF-8",
        "Western (Windows-1252)" to "windows-1252",
        "Central European (Windows-1250)" to "windows-1250",
        "Cyrillic (Windows-1251)" to "windows-1251",
        "Greek (Windows-1253)" to "windows-1253",
        "Turkish (Windows-1254)" to "windows-1254",
        "Arabic (Windows-1256)" to "windows-1256",
        "Japanese (Shift_JIS)" to "Shift_JIS",
        "Chinese (GBK)" to "GBK",
        "Korean (EUC-KR)" to "EUC-KR",
    ).filter { runCatching { Charset.isSupported(it.second) }.getOrDefault(false) }

    /** [bytes] read in [charset], as the user asked; line ends and a byte order mark are still found. */
    fun decodeAs(bytes: ByteArray, charset: Charset): TextDocument {
        val skip = if (charset == Charsets.UTF_8 && bytes.startsWith(0xEF, 0xBB, 0xBF)) 3 else 0
        val raw = String(bytes, skip, bytes.size - skip, charset)
        val lineEnd = when {
            "\r\n" in raw -> "\r\n"
            '\r' in raw -> "\r"
            else -> "\n"
        }
        val text = if (lineEnd == "\n") raw else raw.replace("\r\n", "\n").replace('\r', '\n')
        return TextDocument(text, charset, bom = skip > 0, lineEnd = lineEnd)
    }

    private fun isUtf8(bytes: ByteArray): Boolean = try {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
            .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
            .decode(java.nio.ByteBuffer.wrap(bytes))
        true
    } catch (_: java.nio.charset.CharacterCodingException) {
        false
    }

    /** The first character in [text] that [charset] can't store, with its line, or null if all fit. */
    fun firstUnencodable(text: String, charset: Charset): Pair<String, Int>? {
        if (charset == Charsets.UTF_8 || charset == Charsets.UTF_16LE || charset == Charsets.UTF_16BE) return null
        val encoder = charset.newEncoder()
        var line = 1
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val ch = String(Character.toChars(cp))
            if (cp == '\n'.code) line++ else if (!encoder.canEncode(ch)) return ch to line
            i += Character.charCount(cp)
        }
        return null
    }

    /** The bytes to store for [text], in the encoding and line ends [like] was read with. */
    fun encode(text: String, like: TextDocument): ByteArray {
        firstUnencodable(text, like.charset)?.let { (ch, line) -> throw UnencodableTextException(ch, line, like.encodingLabel) }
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

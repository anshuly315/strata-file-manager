package app.strata.vfs

import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import java.nio.charset.Charset

/**
 * A text file of any size, read a few lines at a time. Opening it walks the file once to note where every
 * [STEP]th line starts; after that any run of lines is read straight from its place. A 1 GB log costs a
 * few megabytes of memory. For reading only. Lines end at "\n" (with or without "\r" before it).
 */
class TextPager private constructor(
    private val raf: RandomAccessFile,
    /** Where line 0, STEP, 2×STEP… start, in bytes. */
    private val marks: LongArray,
    val lineCount: Int,
    val charset: Charset,
) : Closeable {
    val size: Long get() = raf.length()

    /** Lines [first] until [first]+[count], without their line ends. Lines longer than [MAX_LINE] bytes are cut. */
    @Synchronized
    fun lines(first: Int, count: Int): List<String> {
        if (first >= lineCount || count <= 0) return emptyList()
        val start = first.coerceAtLeast(0)
        raf.seek(marks[start / STEP])
        val reader = LineReader(raf)
        repeat(start % STEP) { reader.next() ?: return emptyList() }
        val out = ArrayList<String>(count)
        while (out.size < count) out += String(reader.next() ?: break, charset)
        return out
    }

    /** The first line at or after [from] that holds [needle] (case ignored), or -1. */
    fun find(needle: String, from: Int = 0, cancelled: () -> Boolean = { false }): Int {
        if (needle.isEmpty()) return -1
        var at = from.coerceAtLeast(0)
        while (at < lineCount) {
            if (cancelled()) return -1
            val block = lines(at, 2000)
            if (block.isEmpty()) return -1
            val hit = block.indexOfFirst { it.contains(needle, ignoreCase = true) }
            if (hit >= 0) return at + hit
            at += block.size
        }
        return -1
    }

    @Synchronized
    override fun close() = raf.close()

    /** Reads lines from where the file stands. A line ends at "\n"; a "\r" before it is dropped. */
    private class LineReader(private val raf: RandomAccessFile) {
        private val buf = ByteArray(64 * 1024)
        private var len = 0
        private var pos = 0

        private fun fill(): Boolean { len = raf.read(buf); pos = 0; return len > 0 }

        fun next(): ByteArray? {
            val line = java.io.ByteArrayOutputStream()
            var any = false
            while (true) {
                if (pos >= len && !fill()) return if (any) trimmed(line) else null
                val b = buf[pos++]
                any = true
                if (b == '\n'.code.toByte()) return trimmed(line)
                if (line.size() < MAX_LINE) line.write(b.toInt())
            }
        }

        private fun trimmed(line: java.io.ByteArrayOutputStream): ByteArray {
            val bytes = line.toByteArray()
            return if (bytes.isNotEmpty() && bytes.last() == '\r'.code.toByte()) bytes.copyOf(bytes.size - 1) else bytes
        }
    }

    companion object {
        const val STEP = 256
        const val MAX_LINE = 16 * 1024

        /** Opens [file], counting its lines. [progress] gets 0..1 now and then; [cancelled] stops the walk. */
        fun open(file: File, progress: (Float) -> Unit = {}, cancelled: () -> Boolean = { false }): TextPager {
            val raf = RandomAccessFile(file, "r")
            try {
                val total = raf.length().coerceAtLeast(1)
                val head = ByteArray(minOf(raf.length(), 64 * 1024L).toInt()).also { raf.readFully(it) }
                val charset = guess(head)
                val bom = when {
                    head.size >= 3 && head[0] == 0xEF.toByte() && head[1] == 0xBB.toByte() && head[2] == 0xBF.toByte() -> 3L
                    else -> 0L
                }
                raf.seek(bom)
                var marks = LongArray(1024)
                var marked = 0
                var lines = 0
                var offset = bom
                var pending = true   // a line starts at `lineStart` that has not been counted yet
                var lineStart = bom
                var sawByte = false
                val buf = ByteArray(256 * 1024)
                while (true) {
                    if (cancelled()) throw java.io.InterruptedIOException("Stopped")
                    val n = raf.read(buf)
                    if (n <= 0) break
                    for (i in 0 until n) {
                        if (pending) {
                            // The first byte of a line: note where every STEPth one starts.
                            if (lines % STEP == 0) {
                                if (marked == marks.size) marks = marks.copyOf(marks.size * 2)
                                marks[marked++] = lineStart
                            }
                            pending = false
                            sawByte = true
                        }
                        if (buf[i] == '\n'.code.toByte()) {
                            lines++
                            lineStart = offset + i + 1
                            pending = true
                            sawByte = false
                        }
                    }
                    offset += n
                    progress((offset.toFloat() / total).coerceIn(0f, 1f))
                }
                // A last line without a line end still counts.
                if (sawByte) lines++
                if (marked == 0) marks[marked++] = bom
                return TextPager(raf, marks.copyOf(marked), lines, charset)
            } catch (e: Throwable) {
                raf.close()
                throw e
            }
        }

        /** UTF-8 if the start of the file reads as UTF-8, else Windows-1252, which can show any byte. */
        private fun guess(head: ByteArray): Charset = try {
            Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(head, 0, (head.size - 4).coerceAtLeast(0)))
            Charsets.UTF_8
        } catch (_: java.nio.charset.CharacterCodingException) {
            TextFiles.WESTERN
        }
    }
}

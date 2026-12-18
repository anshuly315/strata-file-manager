package app.strata.vfs

import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile

/**
 * A file seen as bytes, for the hex editor. Nothing is read ahead: [read] fetches only the part asked for,
 * so a file of any size opens at once. Changed bytes are kept beside the file until [save]; until then the
 * file on disk is untouched and every change can be undone. Bytes are changed in place: the file keeps its length.
 */
class HexDocument(private val file: File, writable: Boolean = true) : Closeable {
    private val raf = RandomAccessFile(file, if (writable && file.canWrite()) "rw" else "r")
    val canWrite: Boolean = writable && file.canWrite()
    val size: Long get() = raf.length()

    /** Changed bytes by where they are, until saved. */
    private val edits = HashMap<Long, Byte>()
    private class Change(val offset: Long, val before: Byte?, val after: Byte)
    private val undone = ArrayDeque<Change>()
    private val done = ArrayDeque<Change>()

    val isModified: Boolean get() = edits.isNotEmpty()
    val canUndo: Boolean get() = done.isNotEmpty()
    val canRedo: Boolean get() = undone.isNotEmpty()
    fun isChanged(offset: Long): Boolean = offset in edits

    /** Up to [count] bytes from [offset], with unsaved changes laid over them. Shorter at the end of the file. */
    @Synchronized
    fun read(offset: Long, count: Int): ByteArray {
        if (offset >= size || count <= 0) return ByteArray(0)
        val n = minOf(count.toLong(), size - offset).toInt()
        val out = ByteArray(n)
        raf.seek(offset)
        raf.readFully(out)
        if (edits.isNotEmpty()) for (i in 0 until n) edits[offset + i]?.let { out[i] = it }
        return out
    }

    /** Changes the byte at [offset]. Returns false if it is past the end or the file can't be written. */
    @Synchronized
    fun write(offset: Long, value: Byte): Boolean {
        if (!canWrite || offset < 0 || offset >= size) return false
        done.addLast(Change(offset, edits[offset], value))
        undone.clear()
        edits[offset] = value
        return true
    }

    /** Takes back the last change; returns where it was, or -1. */
    @Synchronized
    fun undo(): Long {
        val c = done.removeLastOrNull() ?: return -1
        if (c.before == null) edits.remove(c.offset) else edits[c.offset] = c.before
        undone.addLast(c)
        return c.offset
    }

    @Synchronized
    fun redo(): Long {
        val c = undone.removeLastOrNull() ?: return -1
        edits[c.offset] = c.after
        done.addLast(c)
        return c.offset
    }

    /** Writes the changes into the file. After this they can no longer be undone. */
    @Synchronized
    fun save() {
        for ((offset, value) in edits.toSortedMap()) {
            raf.seek(offset)
            raf.write(value.toInt())
        }
        raf.fd.sync()
        edits.clear()
        done.clear()
        undone.clear()
    }

    /**
     * Where [needle] next starts at or after [from], or -1. Unsaved changes count. Read in pieces, so memory
     * stays small however big the file is. [cancelled] is asked between pieces.
     */
    fun find(needle: ByteArray, from: Long = 0, cancelled: () -> Boolean = { false }): Long {
        if (needle.isEmpty()) return -1
        val chunk = 256 * 1024
        var at = from.coerceAtLeast(0)
        while (at < size) {
            if (cancelled()) return -1
            // Each piece overlaps the next by the needle's length, so a match across the join is not missed.
            val block = read(at, chunk + needle.size - 1)
            val hit = indexOf(block, needle)
            if (hit >= 0) return at + hit
            at += chunk
        }
        return -1
    }

    private fun indexOf(hay: ByteArray, needle: ByteArray): Int {
        val last = hay.size - needle.size
        var i = 0
        outer@ while (i <= last) {
            for (j in needle.indices) if (hay[i + j] != needle[j]) { i++; continue@outer }
            return i
        }
        return -1
    }

    @Synchronized
    override fun close() = raf.close()

    companion object {
        /** "4f 6B,0x1a" → bytes; null if it isn't pairs of hex digits. */
        fun parseHex(text: String): ByteArray? {
            val digits = text.replace("0x", "", ignoreCase = true).filter { !it.isWhitespace() && it != ',' && it != ':' }
            if (digits.isEmpty() || digits.length % 2 != 0 || digits.any { it.digitToIntOrNull(16) == null }) return null
            return ByteArray(digits.length / 2) { i -> digits.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
        }

        fun toHex(bytes: ByteArray, separator: String = " "): String =
            bytes.joinToString(separator) { "%02X".format(it.toInt() and 0xFF) }

        /** What [bytes] at the cursor mean as numbers, little-endian first as on most machines. */
        fun inspect(bytes: ByteArray): List<Pair<String, String>> {
            fun le(n: Int): Long { var v = 0L; for (i in n - 1 downTo 0) v = (v shl 8) or (bytes[i].toLong() and 0xFF); return v }
            fun be(n: Int): Long { var v = 0L; for (i in 0 until n) v = (v shl 8) or (bytes[i].toLong() and 0xFF); return v }
            val out = ArrayList<Pair<String, String>>()
            if (bytes.isNotEmpty()) {
                out += "8-bit" to "${bytes[0].toInt() and 0xFF} (signed ${bytes[0].toInt()})"
                out += "Binary" to (bytes[0].toInt() and 0xFF).toString(2).padStart(8, '0')
            }
            if (bytes.size >= 2) out += "16-bit" to "${le(2)} (big-endian ${be(2)})"
            if (bytes.size >= 4) {
                out += "32-bit" to "${le(4)} (big-endian ${be(4)})"
                out += "Float" to java.lang.Float.intBitsToFloat(le(4).toInt()).toString()
            }
            if (bytes.size >= 8) {
                out += "64-bit" to java.lang.Long.toUnsignedString(le(8))
                out += "Double" to java.lang.Double.longBitsToDouble(le(8)).toString()
            }
            return out
        }
    }
}

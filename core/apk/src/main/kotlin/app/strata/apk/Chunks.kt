package app.strata.apk

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Android keeps an app's manifest, layouts and resource table in a compact binary form made of
 * "chunks": a type, the size of its header and its whole size, then its contents. This file holds
 * what the manifest reader and the resource table reader share. Written from the published layout
 * of the format (Android's ResourceTypes.h); no code is taken from another project.
 */
internal class Chunk(val type: Int, val headerSize: Int, val size: Int, val start: Int) {
    val end get() = start + size
    val body get() = start + headerSize
}

internal class Bytes(data: ByteArray) {
    val buffer: ByteBuffer = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
    val size = data.size

    fun u8(at: Int) = buffer.get(at).toInt() and 0xFF
    fun u16(at: Int) = buffer.getShort(at).toInt() and 0xFFFF
    fun i32(at: Int) = buffer.getInt(at)

    /** The chunk starting at [at], or null when what is there cannot be one. */
    fun chunk(at: Int): Chunk? {
        if (at < 0 || at + 8 > size) return null
        val chunk = Chunk(u16(at), u16(at + 2), i32(at + 4), at)
        return chunk.takeIf { it.headerSize >= 8 && it.size >= it.headerSize && it.end <= size }
    }
}

/** A pool of strings that the rest of a file points into by number. */
internal class StringPool(private val bytes: Bytes, chunk: Chunk) {
    private val count = bytes.i32(chunk.start + 8)
    private val utf8 = bytes.i32(chunk.start + 16) and 0x100 != 0
    private val offsets = chunk.body
    private val strings = chunk.start + bytes.i32(chunk.start + 20)
    private val end = chunk.end
    private val cache = arrayOfNulls<String>(count.coerceIn(0, 1_000_000))

    val size get() = cache.size

    /** String number [index]; empty for a number out of range or a string that runs off the end. */
    operator fun get(index: Int): String {
        if (index < 0 || index >= cache.size) return ""
        cache[index]?.let { return it }
        val text = runCatching { read(strings + bytes.i32(offsets + index * 4)) }.getOrDefault("")
        cache[index] = text
        return text
    }

    private fun read(start: Int): String {
        var at = start
        if (utf8) {
            // The length in characters, then the length in bytes; each takes two bytes when it is 128 or more.
            at += if (bytes.u8(at) and 0x80 != 0) 2 else 1
            val a = bytes.u8(at)
            val length = if (a and 0x80 != 0) ((a and 0x7F) shl 8) or bytes.u8(at + 1) else a
            at += if (a and 0x80 != 0) 2 else 1
            if (at + length > end) return ""
            val raw = ByteArray(length)
            for (i in 0 until length) raw[i] = bytes.buffer.get(at + i)
            return String(raw, Charsets.UTF_8)
        }
        val a = bytes.u16(at)
        val length = if (a and 0x8000 != 0) ((a and 0x7FFF) shl 16) or bytes.u16(at + 2) else a
        at += if (a and 0x8000 != 0) 4 else 2
        if (at + length * 2 > end) return ""
        val chars = CharArray(length) { bytes.u16(at + it * 2).toChar() }
        return String(chars)
    }
}

/** A value as the format stores it: what kind it is and its 32 bits. */
class ResValue(val type: Int, val data: Int) {
    companion object {
        const val NULL = 0x00
        const val REFERENCE = 0x01
        const val ATTRIBUTE = 0x02
        const val STRING = 0x03
        const val FLOAT = 0x04
        const val DIMENSION = 0x05
        const val FRACTION = 0x06
        const val DEC = 0x10
        const val HEX = 0x11
        const val BOOLEAN = 0x12
        private val units = listOf("px", "dp", "sp", "pt", "in", "mm")
        private val parts = listOf("%", "%p")

        /** The number inside a dimension or fraction: 24 bits, scaled by one of four steps. */
        private fun complex(data: Int): Float {
            val mantissa = (data and 0xFFFFFF00.toInt()).toFloat()
            val scale = when ((data shr 4) and 0x3) {
                0 -> 1f / (1 shl 8)
                1 -> 1f / (1 shl 15)
                2 -> 1f / (1 shl 23)
                else -> 1f / (1L shl 31)
            }
            return mantissa * scale
        }

        private fun number(value: Float): String = if (value == value.toLong().toFloat()) value.toLong().toString() else value.toString()
    }

    /** The value as it would be written in a source file. [string] turns a string number into its text. */
    fun text(string: (Int) -> String, name: (Int) -> String? = { null }): String = when (type) {
        NULL -> if (data == 1) "@empty" else "@null"
        REFERENCE -> if (data == 0) "@null" else "@" + (name(data) ?: "0x%08x".format(data))
        ATTRIBUTE -> "?" + (name(data) ?: "0x%08x".format(data))
        STRING -> string(data)
        FLOAT -> number(Float.fromBits(data))
        DIMENSION -> number(complex(data)) + units.getOrElse(data and 0xF) { "" }
        FRACTION -> number(complex(data) * 100) + parts.getOrElse(data and 0xF) { "%" }
        DEC -> data.toString()
        HEX -> "0x%x".format(data)
        BOOLEAN -> if (data != 0) "true" else "false"
        0x1C -> "#%08x".format(data)
        0x1D -> "#%06x".format(data and 0xFFFFFF)
        0x1E -> "#%04x".format(((data ushr 28) shl 12) or (((data ushr 20) and 0xF) shl 8) or (((data ushr 12) and 0xF) shl 4) or ((data ushr 4) and 0xF))
        0x1F -> "#%03x".format((((data ushr 20) and 0xF) shl 8) or (((data ushr 12) and 0xF) shl 4) or ((data ushr 4) and 0xF))
        else -> if (type in 0x10..0x1F) data.toString() else "0x%08x".format(data)
    }
}

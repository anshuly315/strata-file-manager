package app.strata.apk

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** A class an app's code defines, read from a DEX file. */
class DexClass(
    /** The full name, such as "com.example.app.MainActivity". */
    val name: String,
    /** The class it extends; null for java.lang.Object itself. */
    val superName: String?,
    /** Java's access flags: public, final, interface, abstract and the rest. */
    val flags: Int,
) {
    val packageName: String get() = name.substringBeforeLast('.', "")
    val simpleName: String get() = name.substringAfterLast('.')
    val isInterface: Boolean get() = flags and 0x200 != 0
    val isAbstract: Boolean get() = flags and 0x400 != 0
    val isEnum: Boolean get() = flags and 0x4000 != 0
}

/**
 * Reads the classes a DEX file defines: only their names and what they extend, from the file's
 * string, type and class tables. Our own reader of the published DEX format; nothing is run.
 */
object Dex {
    private const val NO_INDEX = -1

    fun isDex(bytes: ByteArray): Boolean =
        bytes.size >= 0x70 && bytes[0] == 'd'.code.toByte() && bytes[1] == 'e'.code.toByte() && bytes[2] == 'x'.code.toByte() && bytes[3] == '\n'.code.toByte()

    fun classes(dex: ByteArray): List<DexClass> {
        require(isDex(dex)) { "Not a DEX file" }
        val b = ByteBuffer.wrap(dex).order(ByteOrder.LITTLE_ENDIAN)
        val stringCount = b.getInt(0x38)
        val stringOff = b.getInt(0x3C)
        val typeCount = b.getInt(0x40)
        val typeOff = b.getInt(0x44)
        val classCount = b.getInt(0x60)
        val classOff = b.getInt(0x64)
        fun fits(off: Int, count: Int, each: Int) = off >= 0 && count >= 0 && off.toLong() + count.toLong() * each <= dex.size
        require(fits(stringOff, stringCount, 4) && fits(typeOff, typeCount, 4) && fits(classOff, classCount, 32)) { "The DEX file is cut short" }
        val strings = HashMap<Int, String>()
        fun string(index: Int): String = strings.getOrPut(index) {
            require(index in 0 until stringCount) { "Bad string number $index" }
            var at = b.getInt(stringOff + 4 * index)
            require(at in 0 until dex.size) { "Bad string place" }
            // The length in UTF-16 units comes first as a ULEB128; the bytes end with a zero.
            while (dex[at].toInt() and 0x80 != 0) at++
            at++
            var end = at
            while (end < dex.size && dex[end] != 0.toByte()) end++
            mutf8(dex, at, end)
        }
        fun type(index: Int): String? {
            if (index == NO_INDEX) return null
            require(index in 0 until typeCount) { "Bad type number $index" }
            return string(b.getInt(typeOff + 4 * index))
        }
        return (0 until classCount).map { k ->
            val at = classOff + 32 * k
            DexClass(
                name = javaName(type(b.getInt(at)) ?: "?"),
                superName = type(b.getInt(at + 8))?.let(::javaName),
                flags = b.getInt(at + 4),
            )
        }
    }

    /** "Lcom/example/Main;" becomes "com.example.Main". */
    fun javaName(descriptor: String): String =
        if (descriptor.startsWith("L") && descriptor.endsWith(";")) descriptor.substring(1, descriptor.length - 1).replace('/', '.') else descriptor

    /** Java's modified UTF-8, as DEX files store their text. */
    internal fun mutf8(bytes: ByteArray, from: Int, to: Int): String {
        val out = StringBuilder(to - from)
        var i = from
        while (i < to) {
            val a = bytes[i].toInt() and 0xFF
            when {
                a < 0x80 -> { out.append(a.toChar()); i++ }
                a and 0xE0 == 0xC0 && i + 1 < to -> {
                    out.append((((a and 0x1F) shl 6) or (bytes[i + 1].toInt() and 0x3F)).toChar()); i += 2
                }
                a and 0xF0 == 0xE0 && i + 2 < to -> {
                    out.append((((a and 0x0F) shl 12) or ((bytes[i + 1].toInt() and 0x3F) shl 6) or (bytes[i + 2].toInt() and 0x3F)).toChar()); i += 3
                }
                else -> { out.append('\uFFFD'); i++ }
            }
        }
        return out.toString()
    }
}

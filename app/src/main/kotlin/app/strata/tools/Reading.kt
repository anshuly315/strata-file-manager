package app.strata.tools

import app.strata.vfs.FileSystemException
import java.io.ByteArrayOutputStream
import java.io.InputStream

/** Everything in the stream, for files that must fit in memory. A larger one than [limit] bytes is refused in words instead of filling the memory. */
fun InputStream.readUpTo(limit: Int): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    while (true) {
        val n = read(buffer)
        if (n < 0) return out.toByteArray()
        if (out.size() + n > limit) throw FileSystemException("That file is too large for this (more than ${limit shr 20} MB)")
        out.write(buffer, 0, n)
    }
}

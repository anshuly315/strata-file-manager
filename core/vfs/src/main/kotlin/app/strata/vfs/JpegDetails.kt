package app.strata.vfs

import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.InputStream
import java.io.OutputStream

/** Takes the notes out of a JPEG (camera, place, dates, captions, edits) without touching the picture itself. */
object JpegDetails {
    /**
     * Copies the JPEG [from] to [to] without its Exif, XMP, IPTC and comment parts. The colour profile stays, as the
     * picture would look different without it, and so does which way up it is ([orientation], 1 for upright).
     */
    fun strip(from: InputStream, to: OutputStream, orientation: Int = 1) = copy(from, to, orientation) { marker, body ->
        when (marker) {
            0xE0, 0xE2, 0xEE -> !starts(body, "MPF")
            in 0xE1..0xEF, 0xFE -> false
            else -> true
        }
    }

    /** Copies the JPEG without its XMP and IPTC parts, which can hold the place a second time. Exif stays as it is. */
    fun withoutSidecars(from: InputStream, to: OutputStream) = copy(from, to, 1) { marker, body ->
        !(marker == 0xED || (marker == 0xE1 && !starts(body, "Exif")))
    }

    private fun starts(body: ByteArray, text: String) = body.size >= text.length && text.indices.all { body[it].toInt().toChar() == text[it] }

    private fun copy(from: InputStream, to: OutputStream, orientation: Int, keep: (Int, ByteArray) -> Boolean) {
        val input = DataInputStream(from as? BufferedInputStream ?: from.buffered())
        if (input.readUnsignedShort() != 0xFFD8) throw FileSystemException("That isn't a JPEG picture")
        to.write(byteArrayOf(0xFF.toByte(), 0xD8.toByte()))
        var turned = orientation !in 2..8
        while (true) {
            var b = input.readUnsignedByte()
            if (b != 0xFF) throw FileSystemException("This picture is damaged")
            while (b == 0xFF) b = input.readUnsignedByte()
            val length = input.readUnsignedShort()
            if (length < 2) throw FileSystemException("This picture is damaged")
            val body = ByteArray(length - 2).also(input::readFully)
            // The note on how to turn the picture goes in after the file's own first header.
            if (!turned && b != 0xE0) { to.write(upright(orientation)); turned = true }
            if (b == 0xDA || keep(b, body)) {
                to.write(byteArrayOf(0xFF.toByte(), b.toByte(), (length ushr 8).toByte(), length.toByte()))
                to.write(body)
            }
            // After "start of scan" comes the picture, which is copied as it is up to its end mark.
            if (b == 0xDA) { picture(input, to); return }
        }
    }

    /** The picture data, up to the end mark. What some cameras add after it (a second picture, a short film) stays behind. */
    private fun picture(input: InputStream, to: OutputStream) {
        val buffer = ByteArray(1 shl 16)
        var last = 0
        while (true) {
            val n = input.read(buffer)
            if (n < 0) throw FileSystemException("This picture ends too early")
            for (i in 0 until n) {
                val b = buffer[i].toInt() and 0xFF
                if (last == 0xFF && b == 0xD9) { to.write(buffer, 0, i + 1); return }
                last = b
            }
            to.write(buffer, 0, n)
        }
    }

    /** The smallest Exif part there can be: only which way up the picture is. */
    private fun upright(orientation: Int): ByteArray {
        val tiff = byteArrayOf(0x4D, 0x4D, 0, 0x2A, 0, 0, 0, 8, 0, 1, 1, 0x12, 0, 3, 0, 0, 0, 1, 0, orientation.toByte(), 0, 0, 0, 0, 0, 0)
        val body = "Exif".toByteArray() + byteArrayOf(0, 0) + tiff
        val length = body.size + 2
        return byteArrayOf(0xFF.toByte(), 0xE1.toByte(), (length ushr 8).toByte(), length.toByte()) + body
    }
}

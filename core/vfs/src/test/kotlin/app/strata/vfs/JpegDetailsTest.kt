package app.strata.vfs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

class JpegDetailsTest {
    private val plain = javaClass.getResourceAsStream("/small.jpg")!!.use { it.readBytes() }

    private fun part(marker: Int, text: String) = byteArrayOf(0xFF.toByte(), marker.toByte(), ((text.length + 2) ushr 8).toByte(), (text.length + 2).toByte()) + text.toByteArray(Charsets.ISO_8859_1)

    /** The sample with a place in its Exif, XMP and IPTC parts, a comment, and a second picture after its end. */
    private val told = plain.copyOf(2) + part(0xE1, "Exif\u0000\u0000EXIFPLACE") + part(0xE1, "http://ns.adobe.com/xap/1.0/\u0000XMPPLACE") +
        part(0xED, "Photoshop 3.0\u0000IPTCPLACE") + part(0xFE, "COMMENT") + plain.copyOfRange(2, plain.size) + "TRAILER".toByteArray()

    private fun run(work: (java.io.InputStream, java.io.OutputStream) -> Unit) = ByteArrayOutputStream().also { work(told.inputStream(), it) }.toByteArray()

    private fun pixels(jpeg: ByteArray) = ImageIO.read(jpeg.inputStream()).let { it.getRGB(0, 0, it.width, it.height, null, 0, it.width).toList() }

    @Test
    fun takesEverythingOutAndLeavesThePicture() {
        for (turn in listOf(1, 6)) {
            val out = run { i, o -> JpegDetails.strip(i, o, turn) }
            val text = out.toString(Charsets.ISO_8859_1)
            for (word in listOf("EXIFPLACE", "XMPPLACE", "IPTCPLACE", "COMMENT", "TRAILER")) assertFalse(word, word in text)
            assertEquals(turn != 1, "Exif" in text)
            assertEquals(pixels(plain), pixels(out))
        }
    }

    @Test
    fun keepsExifWhenOnlyTheSidecarsGo() {
        val text = run(JpegDetails::withoutSidecars).toString(Charsets.ISO_8859_1)
        assertTrue("EXIFPLACE" in text)
        assertFalse("XMPPLACE" in text)
        assertFalse("IPTCPLACE" in text)
    }

    @Test
    fun refusesOtherFiles() {
        assertTrue(runCatching { JpegDetails.strip("not a picture".byteInputStream(), ByteArrayOutputStream()) }.exceptionOrNull() is FileSystemException)
    }
}

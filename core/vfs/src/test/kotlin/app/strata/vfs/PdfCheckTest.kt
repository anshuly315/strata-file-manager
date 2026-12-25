package app.strata.vfs

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Android 8 stops opening any PDF, and then crashes, once it was given a damaged one. (Second audit, N15.) */
class PdfCheckTest {
    @get:Rule val tmp = TemporaryFolder()

    private var complete = false
    private fun check(text: String) = PdfCheck.of(tmp.newFile().apply { writeText(text, Charsets.ISO_8859_1) }).also { complete = it.complete }.let { it.whole to it.encrypted }

    private fun pdf(before: String = "", trailer: String = "", shift: Int = 0): String {
        val body = "%PDF-1.4\n" + "1 0 obj\n<<>>\nendobj\n".repeat(500)
        return before + body + "xref\n0 1\n0000000000 65535 f \ntrailer\n<<$trailer>>\nstartxref\n${body.length + shift}\n%%EOF\n"
    }

    @Test
    fun wholeFilesPass() {
        assertEquals(true to false, check(pdf()))
        assertEquals(true to true, check(pdf(trailer = "/Encrypt 5 0 R")))
        // Places count from the mark, or from the start of the file, when something stands before it.
        assertEquals(true to false, check(pdf(before = "junk\n")))
        assertEquals(true to false, check(pdf(before = "junk\n", shift = 5)))
        // Newer files keep the table in an object, and may have lines after the end.
        val body = "%PDF-1.7\n"
        assertEquals(true to true, check(body + "9 0 obj\n<</Type/XRef/Encrypt 3 0 R>>\nendobj\nstartxref\r\n${body.length}\r\n%%EOF\r\n\r\n"))
    }

    @Test
    fun damagedFilesDoNot() {
        assertEquals(false to false, check(""))
        assertEquals(false to false, check("not a pdf at all"))
        assertEquals(false to false, check(pdf().dropLast(60)))
        assertEquals(false, complete)
        assertEquals(false to false, check(pdf().take(300)))
        assertEquals(false, complete)
        // All there, only the place of its table is wrong: worth a closer look, since readers can mend that.
        assertEquals(false to false, check(pdf(shift = 7)))
        assertEquals(true, complete)
        assertEquals(false to false, check(pdf(shift = 90_000)))
        assertEquals(true, complete)
        assertEquals(false to false, check(pdf().replace("%PDF-", "%XXX-")))
        assertEquals(false, PdfCheck.of(java.io.File(tmp.root, "gone.pdf")).whole)
    }
}

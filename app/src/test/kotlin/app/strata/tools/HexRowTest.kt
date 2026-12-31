package app.strata.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HexRowTest {
    @Test
    fun `a row holds as many bytes as fit beside their letters`() {
        assertEquals(8, bytesPerRow(320f, byte = 23f, letter = 7.2f))
        assertEquals(16, bytesPerRow(520f, byte = 23f, letter = 7.2f))
    }

    @Test
    fun `larger letters make shorter rows, never overlapping ones`() {
        val n = bytesPerRow(265f, byte = 40f, letter = 14.4f)
        assertEquals(4, n)
        assertTrue(n * (40f + 14.4f) <= 265f)
        assertEquals(2, bytesPerRow(100f, byte = 40f, letter = 14.4f))
    }
}

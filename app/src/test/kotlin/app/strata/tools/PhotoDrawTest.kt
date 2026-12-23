package app.strata.tools

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoDrawTest {
    private val words = Mark(MarkKind.TEXT, listOf(Offset(0.25f, 0.125f)), 0, 0.1f, "Hello")

    @Test fun `marks follow the picture as it turns`() {
        val right = words.turned(1)
        assertEquals(Offset(0.875f, 0.25f), right.points[0])
        assertEquals(1, right.turns)
        assertEquals(words, right.turned(-1))
        assertEquals(words.turned(2), right.turned(1))
        assertEquals(words, right.turned(3))
    }

    @Test fun `flipping twice changes nothing`() {
        assertEquals(Offset(0.75f, 0.125f), words.flipped().points[0])
        assertEquals(words.turned(1), words.turned(1).flipped().flipped())
    }

    @Test fun `a slip of the finger leaves no box`() {
        val at = Offset(0.5f, 0.5f)
        assertFalse(Mark(MarkKind.BOX, listOf(at, at), 0, 0.01f).meant)
        assertTrue(Mark(MarkKind.BOX, listOf(at, Offset(0.7f, 0.6f)), 0, 0.01f).meant)
        assertTrue(Mark(MarkKind.PEN, listOf(at), 0, 0.01f).meant)
        assertFalse(words.copy(text = " ").meant)
    }
}

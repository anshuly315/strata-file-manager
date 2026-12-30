package app.strata.skin

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CornersTest {
    @Test
    fun `nothing is rounder than the skin's cards`() {
        for (skin in BuiltInSkins.all) for (corner in Corner.entries) {
            assertTrue("${skin.id} $corner", corner.within(skin.shape.card) <= skin.shape.card)
        }
        for (corner in Corner.entries) assertEquals("$corner in a square skin", 0, corner.within(0))
    }

    @Test
    fun `a round skin gets each part's own corner`() {
        assertEquals(listOf(4, 8, 12, 16, 24), Corner.entries.map { it.within(30) })
    }

    @Test
    fun `an imported skin with a corner below nothing is square, not a crash`() {
        assertEquals(0, Corner.ROW.within(-4))
    }

    @Test
    fun `pills are square only in the sharp-cornered skins`() {
        val sharp = BuiltInSkins.all.filter { sharpCorners(it.shape.button) }.map { it.id }
        assertTrue(sharp.containsAll(listOf("terminal", "classic", "drafting", "paper")))
        assertFalse("midnight" in sharp)
        assertFalse("high-contrast" in sharp)
    }

    @Test
    fun `joined rows are square in a square skin and never rounder than its cards`() {
        assertEquals(RoundedCornerShape(0.dp), Joined.shape(0, 1, card = 0))
        assertEquals(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 6.dp, bottomEnd = 6.dp), Joined.shape(0, 3, card = 6))
        assertEquals(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = 6.dp, bottomEnd = 6.dp), Joined.shape(0, 3, card = 22))
    }
}

package app.strata.skin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SeedSkinsTest {
    private fun c(hex: String) = Colors.parse(hex)!!

    @Test
    fun oklchGoesThereAndBack() {
        for (hex in listOf("#2196F3", "#FFEB3B", "#E91E63", "#4CAF50", "#808080")) {
            val (l, ch, h) = SeedSkins.toOklch(c(hex))
            assertEquals(hex, hex.uppercase(), Colors.toHex(SeedSkins.fromOklch(l, ch, h)).uppercase())
        }
    }

    @Test
    fun everySeedAndStyleIsReadable() {
        for (seed in listOf("#2196F3", "#FFEB3B", "#E91E63", "#00BCD4", "#000000", "#FFFFFF")) {
            for (style in SeedStyle.entries) for (contrast in SeedContrast.entries) {
                val skin = SeedSkins.make(seed, style, contrast)
                for (p in listOfNotNull(skin.light, skin.dark)) {
                    assertTrue("$seed $style $contrast text", Colors.contrast(c(p.text), c(p.background)) >= 7.0)
                    assertTrue("$seed $style $contrast secondary", Colors.contrast(c(p.textSecondary), c(p.background)) >= 4.5)
                    assertTrue("$seed $style $contrast card", Colors.contrast(c(p.text), c(p.card)) >= 4.5)
                    assertTrue("$seed $style $contrast on accent", Colors.contrast(c(p.onAccent), c(p.accent)) >= 3.0)
                    assertTrue("$seed $style $contrast accent", Colors.contrast(c(p.accent), c(p.background)) >= 2.5)
                }
            }
        }
    }

    @Test
    fun trueStyleKeepsTheColour() {
        val skin = SeedSkins.make("#3F51B5", SeedStyle.FIDELITY, SeedContrast.STANDARD)
        assertEquals("#3F51B5", skin.light!!.accent.uppercase())
    }

    @Test
    fun greyHasNoColour() {
        val p = SeedSkins.make("#E91E63", SeedStyle.MONOCHROME, SeedContrast.STANDARD).light!!
        for (hex in listOf(p.background, p.card, p.accent, p.kindImage)) {
            val v = c(hex)
            assertTrue(hex, (v shr 16 and 0xFF) == (v and 0xFF) && (v shr 8 and 0xFF) == (v and 0xFF))
        }
    }
}

package app.strata.skin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FoldTest {
    private val all = BuiltInSkins.all

    @Test fun `every folded id is a real skin, with a tile and a choice`() {
        for ((id, fold) in BuiltInSkins.folds) {
            val skin = all.single { it.id == id }
            assertEquals(fold, skin.family to skin.variant)
        }
    }

    @Test fun `the plain colour themes share one tile`() {
        val plain = all.filter { it.family == MixThemes.PLAIN }
        assertEquals(16, plain.size)
        assertEquals("each choice has a name of its own", plain.size, plain.map { it.variant }.toSet().size)
    }

    @Test fun `the list is about twenty tiles`() {
        val tiles = all.map { it.family ?: it.id }.toSet().size
        assertTrue("$tiles tiles", tiles <= 20)
    }

    @Test fun `Midnight stays on its own`() = assertNull(all.single { it.id == "midnight" }.family)

    @Test fun `an old favourite finds its new tile`() {
        assertEquals("Glass", BuiltInSkins.movedTo("frost"))
        assertEquals(MixThemes.PLAIN, BuiltInSkins.movedTo("Night"))
        assertNull(BuiltInSkins.movedTo("midnight"))
    }
}

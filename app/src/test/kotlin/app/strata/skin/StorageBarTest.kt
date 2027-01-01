package app.strata.skin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StorageBarTest {
    @Test fun `blocks follow the parts in order`() {
        assertEquals(listOf(0, 0, 0, 1, 1), blockParts(10, listOf(0.3f, 0.2f)))
        assertEquals(List(10) { 0 }, blockParts(10, listOf(1f)))
    }

    @Test fun `a little in use fills one block and a little room leaves one empty`() {
        assertEquals(listOf(0), blockParts(24, listOf(0.001f)))
        assertEquals(23, blockParts(24, listOf(0.5f, 0.49f)).size)
        assertTrue(blockParts(24, listOf(0f, 0f)).isEmpty())
        assertTrue(blockParts(24, emptyList()).isEmpty())
    }

    @Test fun `more than all is all`() = assertEquals(8, blockParts(8, listOf(0.9f, 0.4f)).size)

    @Test fun `each skin has its bars, a copy of it too`() {
        fun skin(name: String) = BuiltInSkins.all.single { it.name == name }
        for (name in listOf("Windows Fluent", "Win Explorer", "Classic", "Terminal", "Dot Matrix")) assertEquals(name, ProgressBars.BLOCKS, skin(name).progressBars)
        assertEquals(ProgressBars.WAVY, skin("Expressive").progressBars)
        for (name in listOf("Slate", "Paper", "Cream", "Midnight")) assertEquals(name, ProgressBars.SOLID, skin(name).progressBars)
        // A skin saved before there were bars to choose from says nothing about them.
        val now = SkinJson.encode(skin("Windows Fluent").copy(id = "user-mine", style = SkinStyle.GLASS))
        val old = now.replace(Regex(",\\s*\"progress\": \"BLOCKS\""), "")
        assertTrue(old != now && "progress\": \"" !in old)
        assertEquals(ProgressBars.BLOCKS, SkinJson.decode(old).progressBars)
        assertEquals(ProgressBars.SOLID, Tweaks(progress = ProgressBars.SOLID).applyTo(skin("Terminal")).progressBars)
    }
}

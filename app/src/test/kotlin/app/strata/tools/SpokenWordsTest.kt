package app.strata.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpokenWordsTest {
    @Test fun aPageIsItsNumberAndItsWords() {
        assertEquals("Page 3", spokenPage(3, " \n "))
        assertEquals("Page 1. A title And a line.", spokenPage(1, "A title\n  And a line.\n"))
    }

    @Test fun aVeryLongPageIsCutBetweenWords() {
        val said = spokenPage(2, "word ".repeat(5000))
        assertTrue(said.length < 8100 && said.endsWith("word…"))
    }

    @Test fun aDialSaysWhichWayItIsTurned() {
        assertEquals(listOf("unchanged", "plus 25", "minus 100"), listOf(0f, 0.25f, -1f).map(::dialWords))
    }
}

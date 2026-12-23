package app.strata.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SongOrderTest {
    private val songs = listOf("a", "b", "c")
    private val plain: (List<String>) -> String? = { null }

    @Test fun `next and previous go round when asked to`() {
        assertEquals("b", SongOrder.step(songs, "a", 1, wrap = true))
        assertEquals("a", SongOrder.step(songs, "c", 1, wrap = true))
        assertEquals("c", SongOrder.step(songs, "a", -1, wrap = true))
        assertNull(SongOrder.step(songs, "c", 1, wrap = false))
        assertNull(SongOrder.step(emptyList(), "a", 1, wrap = true))
    }

    @Test fun `the end of a song follows the repeat choice`() {
        assertEquals("b", SongOrder.after(songs, "a", Again.OFF, plain))
        assertNull(SongOrder.after(songs, "c", Again.OFF, plain))
        assertEquals("a", SongOrder.after(songs, "c", Again.ALL, plain))
        assertEquals("c", SongOrder.after(songs, "c", Again.ONE, plain))
    }

    @Test fun `shuffle picks the next song but repeat-one still wins`() {
        assertEquals("c", SongOrder.after(songs, "a", Again.OFF) { "c" })
        assertEquals("a", SongOrder.after(songs, "a", Again.ONE) { "c" })
    }

    @Test fun `a song no longer in the list goes on from the start`() {
        assertEquals("a", SongOrder.step(songs, "gone", 1, wrap = false))
    }
}

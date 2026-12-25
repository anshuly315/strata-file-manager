package app.strata.home

import org.junit.Assert.assertEquals
import org.junit.Test

/** Where a dragged card lands on Home, and where clouds stand now that each is a card of its own. */
class HomePlacesTest {
    private val lane = 100
    private val gap = 10
    private fun half(id: String, height: Int = 100) = HomeSlot(id, height, full = false)
    private fun full(id: String, height: Int = 100) = HomeSlot(id, height, full = true)
    private fun best(slots: List<HomeSlot>, id: String, x: Int, y: Int) = HomePlaces.best(slots, id, x.toFloat(), y.toFloat(), lane, gap, gap, slack = 15f)

    @Test fun `half cards stand side by side, a full one goes under both`() {
        val at = HomePlaces.lay(listOf(half("a", 100), half("b", 150), half("c"), full("d")), lane, gap, gap)
        assertEquals(mapOf("a" to (0 to 0), "b" to (110 to 0), "c" to (0 to 110), "d" to (0 to 220)), at)
    }

    /** The owner's report: his clouds could only stand one above another. */
    @Test fun `a half card can be put beside another`() {
        val slots = listOf(half("drive"), full("recent"), half("dropbox"))
        // Dropbox starts under Recent files, and is held at the empty place right of Drive.
        assertEquals(1, best(slots, "dropbox", 112, 4))
    }

    @Test fun `two half cards change places sideways`() {
        val slots = listOf(half("a"), half("b"))
        assertEquals(1, best(slots, "a", 95, 0))
        assertEquals(0, best(slots, "b", 10, 3))
    }

    @Test fun `a full card moves up and down past others`() {
        val slots = listOf(full("a", 200), full("b", 100), full("c", 100))
        assertEquals(0, best(slots, "a", 0, 40))
        assertEquals(1, best(slots, "a", 0, 100))
        assertEquals(2, best(slots, "a", 0, 230))
    }

    /** Tried again from the place it chose, a card held still stays: it must not jump to and fro under the finger. */
    @Test fun `a card held still does not flicker`() {
        val start = listOf(half("a", 90), half("b", 200), full("c", 120), half("d", 60), half("e", 140), full("f", 80))
        for (id in start.map { it.id }) for (x in 0..110 step 11) for (y in 0..700 step 23) {
            var slots = start
            repeat(3) { turn ->
                val now = slots.indexOfFirst { it.id == id }
                val to = best(slots, id, x, y)
                if (turn > 0) assertEquals("$id at $x,$y", now, to)
                slots = slots.toMutableList().apply { add(to, removeAt(now)) }
            }
        }
    }

    @Test fun `every cloud is a part of its own before the card that adds more`() {
        val ids = HomeArrange.parts(listOf("1" to "Drive", "2" to "NAS")).map { it.id }
        assertEquals(listOf("storage", "recent", "categories", "sources", "cloud:1", "cloud:2", "cloud", "bookmarks"), ids)
        assertEquals(HomeArrange.SECTIONS.map { it.id }, HomeArrange.parts(emptyList()).map { it.id })
    }

    /** Someone who had moved the clouds to the top finds them there after the update. */
    @Test fun `clouds stay where their old block was put`() {
        val order = listOf("cloud", "storage", "recent")
        assertEquals(listOf("cloud:1", "cloud:2", "cloud", "storage", "recent"), HomeArrange.withClouds(order, listOf("1", "2")))
        val own = listOf("cloud:1", "storage", "cloud")
        assertEquals("a place already chosen is kept", own, HomeArrange.withClouds(own, listOf("1")))
        assertEquals(emptyList<String>(), HomeArrange.withClouds(emptyList(), listOf("1")))
    }
}

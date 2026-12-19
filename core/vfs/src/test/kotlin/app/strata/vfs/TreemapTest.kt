package app.strata.vfs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TreemapTest {
    @Test
    fun areasMatchSizesAndFillTheSpace() {
        val sizes = listOf(6.0, 6.0, 4.0, 3.0, 2.0, 2.0, 1.0)
        val area = Treemap.Box(0f, 0f, 600f, 400f)
        val boxes = Treemap.layout(sizes, area)
        val total = sizes.sum()
        boxes.forEachIndexed { i, b ->
            assertEquals("box $i", sizes[i] / total * 240_000, (b.w * b.h).toDouble(), 1.0)
            assertTrue(b.x >= -0.01f && b.y >= -0.01f && b.x + b.w <= 600.01f && b.y + b.h <= 400.01f)
        }
        // No two boxes overlap.
        for (a in boxes.indices) for (b in a + 1 until boxes.size) {
            val p = boxes[a]; val q = boxes[b]
            val overlap = minOf(p.x + p.w, q.x + q.w) - maxOf(p.x, q.x) > 0.5f && minOf(p.y + p.h, q.y + q.h) - maxOf(p.y, q.y) > 0.5f
            assertTrue("$a and $b overlap", !overlap)
        }
        // Squarified: no box is thinner than 1 to 4 here.
        assertTrue(boxes.all { maxOf(it.w / it.h, it.h / it.w) < 4f })
    }

    @Test
    fun emptyAndZeroSizes() {
        val boxes = Treemap.layout(listOf(0.0, 5.0), Treemap.Box(0f, 0f, 10f, 10f))
        assertEquals(0f, boxes[0].w * boxes[0].h, 0f)
        assertEquals(100f, boxes[1].w * boxes[1].h, 0.01f)
        assertTrue(Treemap.layout(emptyList(), Treemap.Box(0f, 0f, 10f, 10f)).isEmpty())
    }
}

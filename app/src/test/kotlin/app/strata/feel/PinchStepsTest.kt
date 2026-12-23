package app.strata.feel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PinchStepsTest {
    private class Sizes(var at: Int, val last: Int) {
        var asked = 0
        val step: (Int, Boolean) -> Boolean = { dir, _ ->
            asked++
            val next = (at + dir).coerceIn(0, last)
            (next != at).also { at = next }
        }
    }

    private fun sweep(p: PinchSteps, s: Sizes, from: Float, to: Float) {
        var r = from
        val by = if (to > from) 0.01f else -0.01f
        while ((to - r) * by > 0f) { p.move(r, s.step); r += by }
        p.move(to, s.step)
    }

    @Test fun `fingers twice as far apart are four steps`() {
        val p = PinchSteps().apply { start(false) }
        val s = Sizes(0, 9)
        sweep(p, s, 1f, 2f)
        assertEquals(4, s.at)
    }

    @Test fun `out and back ends where it began`() {
        val p = PinchSteps().apply { start(false) }
        val s = Sizes(3, 9)
        sweep(p, s, 1f, 2f)
        sweep(p, s, 2f, 1f)
        assertEquals(3, s.at)
    }

    @Test fun `closing at the smallest size and opening again changes nothing`() {
        val p = PinchSteps().apply { start(false) }
        val s = Sizes(0, 5)
        sweep(p, s, 1f, 0.4f)
        sweep(p, s, 0.4f, 1f)
        assertEquals(0, s.at)
        // Asked once at the end, not at every movement of the fingers.
        assertEquals(1, s.asked)
    }

    @Test fun `the end is asked for once and the way back still works`() {
        val p = PinchSteps().apply { start(false) }
        val s = Sizes(0, 2)
        sweep(p, s, 1f, 3f)
        assertEquals(2, s.at)
        assertEquals(3, s.asked)
        sweep(p, s, 3f, 1f)
        assertTrue(s.at < 2)
    }
}

package app.strata.motion

import androidx.compose.animation.core.SnapSpec
import app.strata.skin.MotionStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionTest {
    @Test
    fun `a finger never takes a page all the way`() {
        assertEquals(0f, peekFraction(0f), 0.001f)
        assertTrue(peekFraction(1f) in 0.5f..0.7f)
        assertEquals(peekFraction(1f), peekFraction(3f), 0.001f)
        assertEquals(0f, peekFraction(-1f), 0.001f)
    }

    @Test
    fun `the page keeps following the finger`() {
        val way = (0..20).map { peekFraction(it / 20f) }
        assertEquals(way.sorted(), way)
        assertTrue(way[5] > 0f)
    }

    @Test
    fun `with motion off every timing is a jump`() {
        val off = SkinMotion(MotionStyle.NONE, 1f)
        assertTrue(off.effect<Float>(600) is SnapSpec)
        assertTrue(off.spatial<Float>() is SnapSpec)
        assertTrue(off.press<Float>() is SnapSpec)
    }

    @Test
    fun `a faster skin takes less time`() {
        assertEquals(140, SkinMotion(MotionStyle.SMOOTH, 2f).millis(280))
        assertEquals(560, SkinMotion(MotionStyle.SMOOTH, 0.5f).millis(280))
    }
}

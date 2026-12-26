package app.strata.skin

import android.content.ContextWrapper
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every skin that comes with Strata, by day and by night, in the colours the app ends up with. */
class SkinInUseTest {
    private val looks = BuiltInSkins.all.flatMap { skin -> listOf(false, true).map { "${skin.name}, ${if (it) "night" else "day"}" to skin.still(ContextWrapper(null), it) } }

    private fun contrast(a: Color, b: Color) = Colors.contrast(a.toArgbInt(), b.toArgbInt())

    private fun weak(least: Double, pairs: (ActiveSkin) -> List<Pair<Color, Color>>) = looks.mapNotNull { (name, look) ->
        val worst = pairs(look).minOf { (ink, ground) -> contrast(ink, ground) }
        if (worst < least) "$name: %.2f".format(worst) else null
    }

    @Test fun `Home's tabs show on the bar they sit on`() {
        // Windows Fluent had a blue tab on its blue bar: the colour was made for its grey tab strip.
        val bad = weak(2.8) { look ->
            if (look.skin.style == SkinStyle.GLASS) return@weak listOf(Color.Black to Color.White)
            val bar = look.colors.bar.copy(alpha = 1f)
            listOf(look.colors.barMark.copy(alpha = 1f) to bar, Color(Colors.mix(bar.toArgbInt(), look.colors.barQuiet.copy(alpha = 1f).toArgbInt(), look.colors.barQuiet.alpha)) to bar)
        }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
        // The colours used before, to be sure this test can tell the difference.
        val fluent = looks.first { it.first.startsWith("Windows Fluent") }.second
        assertTrue(contrast(fluent.colors.barAccent, fluent.colors.bar.copy(alpha = 1f)) < 1.6)
        val row = Color(Colors.mix(fluent.colors.card.copy(alpha = 1f).toArgbInt(), fluent.colors.parts.getValue(Part.SELECTED_ROW).copy(alpha = 1f).toArgbInt(), PALE))
        assertTrue(contrast(fluent.pickedText.first, row) < 2.5)
    }

    @Test fun `a picked file's name reads on the light wash behind it`() {
        val bad = weak(4.4) { look ->
            val tint = (look.colors.parts[Part.SELECTED_ROW] ?: look.colors.accent).copy(alpha = 1f).toArgbInt()
            (look.pages + look.colors.card.copy(alpha = 1f).toArgbInt()).map { ground ->
                look.pickedPale.first to Color(Colors.mix(ground or 0xFF000000.toInt(), tint, PALE))
            }
        }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }
}

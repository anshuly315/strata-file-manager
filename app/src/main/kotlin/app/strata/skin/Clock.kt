package app.strata.skin

import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember

/** What the phone's clock and battery lie on. */
enum class UnderClock { TITLE_BAR, GLASS, PAGE, BLACK }

/** The ground named last by a screen on show, or the title bar, which nearly every screen has at its top. */
object Clock {
    private val named = mutableStateListOf<Pair<Any, UnderClock>>()
    val under: UnderClock get() = named.lastOrNull()?.second ?: UnderClock.TITLE_BAR

    internal fun name(by: Any, ground: UnderClock) { named += by to ground }
    internal fun forget(by: Any) { named.removeAll { it.first === by } }
}

/** For a screen whose top is not a solid title bar: says what the clock lies on while the screen is shown. */
@Composable
fun ClockOver(ground: UnderClock) {
    val me = remember { Any() }
    DisposableEffect(ground) {
        Clock.name(me, ground)
        onDispose { Clock.forget(me) }
    }
}

/**
 * Whether the clock is white. Over the title bar it goes with the buttons beside it, which already read there: a light skin
 * can have a dark blue bar. The bar counts as it looks, not by its colour alone, which may be nearly see-through.
 */
fun ActiveSkin.whiteClock(under: UnderClock): Boolean = when (under) {
    UnderClock.TITLE_BAR -> colors.barIcons.lighterThan(bars)
    UnderClock.GLASS -> onGlass.colors.barIcons.lighterThan(glassBars)
    UnderClock.PAGE -> colors.isDark
    UnderClock.BLACK -> true
}

private fun androidx.compose.ui.graphics.Color.lighterThan(grounds: List<Int>) =
    Colors.luminance(toArgbInt()) > grounds.map { Colors.luminance(it) }.average()

/** Gives the phone's own bars black or white signs, whichever can be read on this skin. */
@Composable
fun ClockColour(activity: ComponentActivity) {
    val active = LocalSkin.current
    val white = active.whiteClock(Clock.under)
    val dark = active.colors.isDark
    DisposableEffect(white, dark) {
        val clear = android.graphics.Color.TRANSPARENT
        fun style(light: Boolean) = if (light) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, clear)
        activity.enableEdgeToEdge(statusBarStyle = style(white), navigationBarStyle = style(dark))
        onDispose {}
    }
}

package app.strata.motion

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import app.strata.skin.Motion
import app.strata.skin.MotionStyle
import kotlin.math.roundToInt

/** How things move right now: the skin's motion, or the choice made on the Skins screen. */
@Immutable
class SkinMotion(val style: MotionStyle, speed: Float) {
    val speed: Float = speed.coerceIn(0.25f, 4f)

    val enabled: Boolean get() = style != MotionStyle.NONE
    val springy: Boolean get() = style == MotionStyle.SPRINGY

    /** Whether to draw the flourishes that only suit lively motion: the wavy progress line, overshoot. */
    val expressive: Boolean get() = springy

    /** [base] milliseconds at this motion's speed. */
    fun millis(base: Int): Int = (base / speed).roundToInt().coerceAtLeast(1)

    /** For things that move or change size. */
    fun <T> spatial(): FiniteAnimationSpec<T> = when (style) {
        MotionStyle.NONE -> snap<T>()
        MotionStyle.SMOOTH -> spring<T>(dampingRatio = 1f, stiffness = 420f * speed * speed)
        MotionStyle.SPRINGY -> spring<T>(dampingRatio = 0.62f, stiffness = 340f * speed * speed)
    }

    /** For colours and fades. */
    fun <T> effect(base: Int = 220): FiniteAnimationSpec<T> =
        if (enabled) tween<T>(millis(base), easing = FastOutSlowInEasing) else snap<T>()

    /** For the squeeze under a finger: Lede's press bounce when springy, a firm settle when smooth. */
    fun <T> press(): FiniteAnimationSpec<T> = when (style) {
        MotionStyle.NONE -> snap<T>()
        MotionStyle.SMOOTH -> spring<T>(dampingRatio = 0.8f, stiffness = Spring.StiffnessMedium)
        MotionStyle.SPRINGY -> spring<T>(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow)
    }

    override fun equals(other: Any?): Boolean = other is SkinMotion && other.style == style && other.speed == speed
    override fun hashCode(): Int = style.hashCode() * 31 + speed.hashCode()
}

val LocalMotion = staticCompositionLocalOf { SkinMotion(MotionStyle.SMOOTH, 1f) }

/** The motion setting on the Skins screen; [SKIN] follows whatever the skin says. */
enum class MotionChoice(val label: String) {
    SKIN("From the skin"),
    OFF("Off"),
    // Stored by these names since before they were called Subtle and Expressive.
    CALM("Subtle"),
    LIVELY("Expressive");

    fun resolve(skin: Motion): SkinMotion = when (this) {
        SKIN -> SkinMotion(skin.style, skin.speed)
        OFF -> SkinMotion(MotionStyle.NONE, 1f)
        CALM -> SkinMotion(MotionStyle.SMOOTH, 1f)
        LIVELY -> SkinMotion(MotionStyle.SPRINGY, 1f)
    }
}

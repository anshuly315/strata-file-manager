package app.strata.motion

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.graphics.TransformOrigin

/*
 * The switch between whole screens and between folders. From Lede (https://github.com/anshuly315/Lede,
 * GPL-3.0), brief/reading/PaneTransitions.kt, which grew out of Brief You and Read You.
 *
 * Material's "shared axis" fades the old screen out completely before the new one fades in, so for
 * a moment only the empty background shows: a dark flash (a white one in a light skin). Here the
 * new screen fades in first while the old one stays, and only then does the old one fade out, so
 * one of them always covers the screen. Both still slide a little.
 *
 * Changed for Strata: the timing follows the skin's motion speed, nothing moves when motion is
 * off, and there are a vertical switch (for the bars) and a pop (for small things) on the same idea.
 */

private const val DURATION = 300
private const val OFFSET_FACTOR = 0.10f
private val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)

private val Still: ContentTransform = EnterTransition.None togetherWith ExitTransition.None

/** [forward] slides the new screen in from the right; going back, from the left. */
fun screenSwitch(motion: SkinMotion, forward: Boolean): ContentTransform {
    if (!motion.enabled) return Still
    val sign = if (forward) 1 else -1
    val duration = motion.millis(DURATION)
    return enter(duration) { sign * (it * OFFSET_FACTOR).toInt() } togetherWith
        exit(duration) { -sign * (it * OFFSET_FACTOR).toInt() }
}

/** The same overlap with no slide: for jumping somewhere that is neither deeper nor back. */
fun fadeSwitch(motion: SkinMotion): ContentTransform {
    if (!motion.enabled) return Still
    val duration = motion.millis(DURATION)
    return enter(duration) { 0 } togetherWith exit(duration) { 0 }
}

/** One bar taking another's place: the new one drops in from above while the old one sinks away. */
fun barSwitch(motion: SkinMotion, down: Boolean): ContentTransform {
    if (!motion.enabled) return Still
    val sign = if (down) -1 else 1
    val duration = motion.millis(DURATION - 80)
    val half = duration / 2
    return (
        slideInVertically(tween(duration, easing = Emphasized)) { sign * it / 3 } +
            fadeIn(tween(half, easing = LinearEasing))
        ) togetherWith (
        slideOutVertically(tween(duration, easing = Emphasized)) { -sign * it / 3 } +
            fadeOut(tween(half, easing = LinearEasing))
        )
}

/** A small thing swapped for another (an icon for a tick): the new one grows in as the old one shrinks. */
fun popSwitch(motion: SkinMotion): ContentTransform {
    if (!motion.enabled) return Still
    return (scaleIn(motion.spatial(), initialScale = 0.5f) + fadeIn(motion.effect(120))) togetherWith
        (scaleOut(motion.effect(120), targetScale = 0.5f) + fadeOut(motion.effect(120)))
}

/** Slides in, and is fully there halfway through. */
private fun enter(duration: Int, offset: (Int) -> Int): EnterTransition =
    slideInHorizontally(tween(duration, easing = Emphasized), offset) +
        fadeIn(tween(duration / 2, easing = LinearEasing))

/** Slides out, and fades only in the second half, once the new screen is fully there. */
private fun exit(duration: Int, offset: (Int) -> Int): ExitTransition =
    slideOutHorizontally(tween(duration, easing = Emphasized), offset) +
        fadeOut(tween(duration / 2, delayMillis = duration / 2, easing = LinearEasing))

/*
 * Into a folder and back out, Strata's own: the opened folder's files grow out of the spot that was
 * tapped while the folder they were in swells a little and fades behind them, the way a phone opens
 * an app from its icon. Going back plays it the other way, shrinking into the same spot. The same
 * overlap as above keeps one of the two on screen the whole time, so there is no flash.
 */

private const val ZOOM_DURATION = 340
private const val ZOOM_SMALL = 0.82f
private const val ZOOM_LARGE = 1.07f

/** [origin] is where the folder was, as a fraction of the pane; [forward] goes in, else back out. */
fun zoomSwitch(motion: SkinMotion, forward: Boolean, origin: TransformOrigin): ContentTransform {
    if (!motion.enabled) return Still
    val duration = motion.millis(ZOOM_DURATION)
    val grow = tween<Float>(duration, easing = Emphasized)
    val appear = fadeIn(tween(duration / 2, easing = LinearEasing))
    val leave = fadeOut(tween(duration / 2, delayMillis = duration / 3, easing = LinearEasing))
    return if (forward) {
        (scaleIn(grow, initialScale = ZOOM_SMALL, transformOrigin = origin) + appear) togetherWith
            (scaleOut(grow, targetScale = ZOOM_LARGE, transformOrigin = origin) + leave)
    } else {
        // Going out, the folder being left shrinks into its spot on top of the one coming back.
        (scaleIn(grow, initialScale = ZOOM_LARGE, transformOrigin = origin) + fadeIn(tween(duration / 3, easing = LinearEasing))) togetherWith
            (scaleOut(grow, targetScale = ZOOM_SMALL, transformOrigin = origin) + fadeOut(tween(duration * 2 / 3, easing = LinearEasing)))
    }.apply { targetContentZIndex = if (forward) 1f else -1f }
}

private const val CARD_SMALL = 0.72f
private const val CARD_BEHIND = 1.04f

/**
 * Back out of a page under the finger (see BackPeek): the page being left is a card that shrinks towards [origin] and fades
 * only at the end, after letting go; the page behind it is there from the start. Even all the way, as the finger sets the pace.
 */
fun cardSwitch(motion: SkinMotion, origin: TransformOrigin = TransformOrigin.Center): ContentTransform {
    if (!motion.enabled) return Still
    val duration = motion.millis(ZOOM_DURATION)
    val even = tween<Float>(duration, easing = LinearEasing)
    val late = duration * 2 / 3
    return (scaleIn(even, initialScale = CARD_BEHIND) togetherWith
        (scaleOut(even, targetScale = CARD_SMALL, transformOrigin = origin) + fadeOut(tween(duration - late, delayMillis = late, easing = LinearEasing))))
        .apply { targetContentZIndex = -1f }
}

/** Something that unfolds in a page: a section, a card's details, a bar. */
fun foldIn(motion: SkinMotion): EnterTransition = expandVertically(motion.spatial()) + fadeIn(motion.effect())

/** The same thing folding away. */
fun foldOut(motion: SkinMotion): ExitTransition = shrinkVertically(motion.effect()) + fadeOut(motion.effect())

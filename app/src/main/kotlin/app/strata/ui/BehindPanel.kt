package app.strata.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material3.DrawerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.strata.motion.LocalMotion

/** How wide the side panel is: narrow, so much of the folder stays in view beside it. Very large text needs more room. */
val panelWidth: Dp
    @Composable get() = if (LocalDensity.current.fontScale >= 1.5f) 316.dp else 264.dp

/** How far the page goes for each step of the panel. */
private const val PARALLAX = 0.3f

/** The blur of the page while the panel is fully open. */
private val BLUR = 14.dp

/**
 * How much of a panel [width] wide is in view, 0 to 1, where it stands [at]: 0 when open, its width to the left when closed,
 * and no number before it was first laid out.
 */
internal fun panelInView(at: Float, width: Float): Float = if (at.isNaN() || width <= 0f) 0f else ((at + width) / width).coerceIn(0f, 1f)

/**
 * Takes no touch while the side panel is on its way. A second quick tap on the menu button otherwise lands on whatever slides
 * past under the finger: it switched the app from Automatic to Light.
 */
fun Modifier.deafWhileMoving(drawer: DrawerState): Modifier = pointerInput(drawer) {
    awaitEachGesture {
        // Before the panel's own buttons see it; they leave a touch alone that was taken already.
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (drawer.isAnimationRunning) down.consume()
    }
}

/**
 * The page behind the side panel: it moves aside with the panel, but slower, as if it lay deeper, and blurs as the panel
 * comes in. Both follow the finger and the panel exactly. With motion off the page stays where it is and only blurs.
 * Phones older than Android 12 can't blur; the usual dimming remains there.
 */
@Composable
fun Modifier.behindPanel(drawer: DrawerState): Modifier {
    val moves = LocalMotion.current.enabled
    val way = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    val width = panelWidth
    return graphicsLayer {
        // Read while drawing, so a step of the panel redraws the page and doesn't build it again.
        val seen = panelInView(drawer.currentOffset, width.toPx())
        translationX = if (moves) seen * width.toPx() * PARALLAX * way else 0f
        val radius = seen * BLUR.toPx()
        renderEffect = if (radius >= 0.5f) BlurEffect(radius, radius, TileMode.Decal) else null
    }
}

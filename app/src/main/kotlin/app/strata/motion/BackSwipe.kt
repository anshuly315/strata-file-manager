package app.strata.motion

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * The back gesture shows what it is about to do: while the finger pulls in from the edge, the screen
 * shrinks to 90%, rounds its corners and leans towards the other edge, the way Android's own back
 * animation between screens does. Let go and it goes back; pull the finger back and it settles.
 * The numbers (90%, an 8 dp margin, the gesture curve) follow Lede's BackPreview.kt
 * (https://github.com/anshuly315/Lede, GPL-3.0), which matches the system animation. Lede also
 * draws the screen behind; here the skin's backdrop shows there, and the usual screen change runs
 * on letting go.
 */

/** The system's back gesture curve: most of the movement comes early in the swipe. */
private val BackGestureEasing = CubicBezierEasing(0.1f, 0.1f, 0f, 1f)
/** Milliseconds by which the page Back goes to is the one on screen. */
private const val ARRIVES = 300L
private val Settle = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/** How far the back swipe in progress has gone, for the screen to follow. */
@Stable
class BackPull {
    var dragging by mutableStateOf(false)
        internal set
    var progress by mutableFloatStateOf(0f)
        internal set
    /** True when the finger came in from the right edge. */
    var fromRight by mutableStateOf(false)
        internal set
}

val LocalBackPull = staticCompositionLocalOf { BackPull() }

/**
 * Handles Back like BackHandler, and lets the screen follow the gesture first on phones that report
 * it (Android 14 and newer; older ones just go back).
 */
@Composable
fun BackSwipe(enabled: Boolean = true, onBack: () -> Unit) = BackSwipe<Any>(null, { null }, enabled, onBack)

/**
 * The same where the page Back goes to can lie behind the swipe: [leadsTo] says which that is, or null when it can't be
 * shown at once (it would have to be read first), and then the whole screen shrinks as usual. [peek] belongs to the place
 * that changes pages, see rememberPages.
 */
@Composable
fun <K : Any> BackSwipe(peek: BackPeek<K>?, leadsTo: () -> K?, enabled: Boolean = true, onBack: () -> Unit) {
    val pull = LocalBackPull.current
    val moves = LocalMotion.current.enabled
    val back by rememberUpdatedState(onBack)
    val ahead by rememberUpdatedState(leadsTo)
    val scope = rememberCoroutineScope()
    PredictiveBackHandler(enabled) { events ->
        var asked = false
        var shown: K? = null
        try {
            events.collect { event ->
                if (moves && !asked) {
                    asked = true
                    shown = if (peek == null) null else ahead()?.also(peek::start)
                }
                if (shown != null) {
                    peek?.progress = event.progress
                } else if (moves) {
                    pull.fromRight = event.swipeEdge == BackEventCompat.EDGE_RIGHT
                    pull.progress = event.progress
                    pull.dragging = true
                }
            }
            pull.dragging = false
            back()
            // Back may have led somewhere else after all, or nowhere: then the page behind goes again.
            shown?.let { page -> scope.launch { delay(ARRIVES); if (peek?.to == page) peek.drop() } }
        } catch (e: CancellationException) {
            pull.dragging = false
            peek?.drop()
            throw e
        }
    }
}

/** Makes this (the whole screen area) follow the back swipe in [LocalBackPull]. */
@Composable
fun Modifier.followsBackSwipe(): Modifier {
    val pull = LocalBackPull.current
    val motion = LocalMotion.current
    val shown by animateFloatAsState(
        if (pull.dragging) pull.progress else 0f,
        if (pull.dragging || !motion.enabled) snap() else tween(motion.millis(280), easing = Settle),
        label = "back swipe",
    )
    if (shown <= 0f) return this
    return graphicsLayer {
        val p = BackGestureEasing.transform(shown.coerceIn(0f, 1f))
        val scale = 1f - 0.1f * p
        scaleX = scale
        scaleY = scale
        // Leans away from the finger until its far edge is 8 dp from the screen's.
        val reach = (size.width * (1f - scale) / 2f - 8.dp.toPx()).coerceAtLeast(0f)
        translationX = (if (pull.fromRight) -reach else reach) * p
        shape = RoundedCornerShape((28f * p).dp)
        clip = true
    }
}

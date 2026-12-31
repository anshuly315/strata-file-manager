package app.strata.motion

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import app.strata.skin.BackdropKind
import app.strata.skin.Corner
import app.strata.skin.LocalSkin
import app.strata.skin.Scene
import app.strata.skin.Skin
import app.strata.skin.SkinBackdrop
import kotlin.math.roundToInt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch

/*
 * A back swipe that shows where it leads: the page being left shrinks under the finger as a card, with the page Back goes
 * to lying behind it. Let go and the rest of the same movement plays; pull back and the card settles where it was. Only for
 * a page that can be drawn at once from what is already in memory. For anything else the whole screen shrinks over the
 * skin's background (see BackSwipe).
 */

/** How much of the way the finger itself can take the page. The rest, where it fades, plays on letting go. */
private const val REACH = 0.6f

/** How dark the page behind the card is at first. */
private const val SHADE = 0.35f

/** Milliseconds for the card to settle again from as far as a finger can take it. */
private const val SETTLE = 240f
private val GestureCurve = CubicBezierEasing(0.1f, 0.1f, 0f, 1f)

/** How far along the change of pages is where the finger has come [progress] (0 to 1) of its way. */
internal fun peekFraction(progress: Float): Float = REACH * GestureCurve.transform(progress.coerceIn(0f, 1f))

/** The page a back swipe in progress leads to, and how far it has come. One for each place that changes pages. */
@Stable
class BackPeek<K : Any> {
    /** Where Back leads, while a swipe shows it and until the page is there. */
    var to by mutableStateOf<K?>(null)
        internal set
    /** The page that is a card just now: the one the swipe is leaving. */
    var card by mutableStateOf<K?>(null)
        internal set
    internal var progress by mutableFloatStateOf(0f)
    /** How far the change of pages is, 0 to 1; read while drawing. */
    internal var along: () -> Float = { 1f }

    internal fun start(to: K) {
        progress = 0f
        this.to = to
    }

    /** The swipe was taken back, or Back turned out to lead nowhere. */
    internal fun drop() {
        to = null
    }
}

/**
 * The change of pages to [here], driven by the finger while [peek] shows where Back leads. A page is [here] itself, so only
 * a change of it moves anything, not a change of what is on it.
 */
@Composable
fun <K : Any> rememberPages(here: K, peek: BackPeek<K>, label: String): Transition<K> {
    val motion = LocalMotion.current
    val pages = remember { SeekableTransitionState(here) }
    val transition = rememberTransition(pages, label)
    SideEffect { peek.along = { if (pages.currentState == pages.targetState) 1f else pages.fraction } }
    val to = peek.to?.takeIf { it != here }
    LaunchedEffect(here, to, motion.enabled) {
        when {
            to != null -> {
                // Still opening when the swipe began: it is there now.
                if (pages.currentState != here) pages.snapTo(here)
                peek.card = here
                snapshotFlow { peek.progress }.conflate().collect { pages.seekTo(peekFraction(it), to) }
            }
            pages.currentState != here -> {
                if (motion.enabled) pages.animateTo(here) else pages.snapTo(here)
                peek.card = null
                peek.to = null
            }
            pages.targetState != here -> {
                val from = pages.fraction
                coroutineScope {
                    animate(from, 0f, animationSpec = tween(motion.millis((SETTLE * from / REACH).toInt()))) { value, _ ->
                        launch { if (value > 0f) pages.seekTo(value) }
                    }
                }
                pages.snapTo(here)
                peek.card = null
            }
            else -> {
                peek.card = null
                peek.to = null
            }
        }
    }
    return transition
}

/**
 * Makes [page] the card a back swipe holds, with an edge and a ground of its own so that what lies behind doesn't show through
 * its gaps. The page behind it is a shade darker, and clears as it comes forward.
 */
@Composable
fun <K : Any> Modifier.asCard(page: K, peek: BackPeek<K>): Modifier {
    val card = peek.card ?: return this
    val colors = LocalSkin.current.colors
    val shape = Corner.PANEL.shape
    if (card == page) return clip(shape).background(colors.background).border(1.dp, colors.line, shape)
    return drawWithContent {
        drawContent()
        drawRect(Color.Black, alpha = SHADE * (1f - peek.along().coerceIn(0f, 1f))) // look: a shadow is black in every skin
    }
}

/**
 * The skin's own backdrop under [page] while it is a card: the same piece of the gradient, photo or scene it lay on, so the page
 * doesn't turn plain when a swipe begins. The first thing in the box that has [asCard].
 */
@Composable
fun <K : Any> BoxScope.CardGround(page: K, peek: BackPeek<K>) {
    if (peek.card != page || !LocalSkin.current.skin.hasBackdrop) return
    val window = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    // Where the page lies in the window, taken once, before the swipe has made it smaller.
    var at by remember { mutableStateOf<Offset?>(null) }
    Box(Modifier.matchParentSize().onPlaced { if (at == null) at = it.positionInRoot() }) {
        val from = at ?: return@Box
        Box(
            Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).offset { IntOffset(-from.x.roundToInt(), -from.y.roundToInt()) }
                .size(with(density) { DpSize(window.width.toDp(), window.height.toDp()) }),
        ) { SkinBackdrop(Modifier.fillMaxSize()) {} }
    }
}

private val Skin.hasBackdrop: Boolean get() = backdrop.kind != BackdropKind.NONE || backdrop.scene != Scene.NONE

/** Leaves a screen by Back: with the screen it leads to behind the swipe, where that can be shown. For a screen's own last step back. */
@Composable
fun LeaveSwipe(enabled: Boolean = true, onBack: () -> Unit) = LocalWayOut.current(enabled, onBack)

/** How the screens of the app are left; given by whatever changes them. */
val LocalWayOut = staticCompositionLocalOf<@Composable (Boolean, () -> Unit) -> Unit> { { enabled, onBack -> BackSwipe(enabled, onBack) } }

/** Lets what is in [content] handle Back only while [on]; until then its handlers are kept from the phone's. */
@Composable
fun BackOnlyWhen(on: Boolean, content: @Composable () -> Unit) {
    val real = LocalOnBackPressedDispatcherOwner.current
    val none = remember(real) {
        real?.let { owner ->
            object : OnBackPressedDispatcherOwner {
                override val lifecycle: Lifecycle get() = owner.lifecycle
                override val onBackPressedDispatcher = OnBackPressedDispatcher()
            }
        }
    }
    if (real == null || none == null) content()
    else CompositionLocalProvider(LocalOnBackPressedDispatcherOwner provides if (on) real else none, content = content)
}

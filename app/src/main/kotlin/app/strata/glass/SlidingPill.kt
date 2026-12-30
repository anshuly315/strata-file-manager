package app.strata.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import kotlinx.coroutines.launch
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * The sliding tab pill. From Lede (https://github.com/anshuly315/Lede, GPL-3.0),
 * brief/ui/glass/SlidingPill.kt, after SimpMusic's liquid-glass tab bar (LiquidGlassTabBar.android.kt,
 * GPL-3.0, itself a port of Kyant's LiquidBottomTabs). The selected tab's pill slides to the tab picked,
 * stretching in the direction it moves and squashing a little, then settles on a spring; it can also be
 * dragged with a finger and lands on the nearest tab. On glass it is a small lens that bends the page
 * behind it (more while it moves); without glass it is the ordinary coloured pill, still sliding.
 *
 * Use: put [tabPillOrigin] (and [tabPillDrag]) on the box that holds the tabs, [tabPillSlot] on each
 * tab's highlight, and draw [SlidingTabPill] first inside that box, under the tabs.
 *
 * Changed for Strata: the pill's resting blur is passed in ([restBlur]) instead of read from Lede's
 * glass settings, and tabs that have been closed can be forgotten ([TabPillState.keep]).
 */

@Stable
class TabPillState {
    /** Each tab's highlight, in root coordinates. */
    val bounds = mutableStateMapOf<Int, Rect>()
    var origin by mutableStateOf(Offset.Zero)
    /** While a finger drags the pill: the pill's centre, in the holding box's coordinates. */
    var dragCenter by mutableStateOf<Float?>(null)
    /** Lede: the tab the pill is over right now (so a tab can light up as the pill reaches it). */
    var over by mutableStateOf(-1)

    fun local(i: Int): Rect? = bounds[i]?.translate(-origin)

    /** Forgets tabs past [count], after some were closed. */
    fun keep(count: Int) {
        bounds.keys.filter { it >= count }.forEach { bounds.remove(it) }
    }

    fun nearest(x: Float): Int? = bounds.keys.minByOrNull { i -> local(i)?.let { abs(it.center.x - x) } ?: Float.MAX_VALUE }
}

@Composable
fun rememberTabPillState() = remember { TabPillState() }

fun Modifier.tabPillOrigin(state: TabPillState): Modifier = onGloballyPositioned { state.origin = it.positionInRoot() }

fun Modifier.tabPillSlot(state: TabPillState, index: Int, insetX: Float = 0f, insetY: Float = 0f): Modifier =
    onGloballyPositioned {
        val r = Rect(it.positionInRoot(), it.size.toSize())
        state.bounds[index] = Rect(r.left + insetX, r.top + insetY, r.right - insetX, r.bottom - insetY)
    }

/** Drag the pill sideways; on release it lands on the nearest tab, which is then picked. */
fun Modifier.tabPillDrag(state: TabPillState, onPick: (Int) -> Unit): Modifier = pointerInput(state) {
    detectHorizontalDragGestures(
        onDragStart = { o -> state.dragCenter = o.x },
        onHorizontalDrag = { change, dx ->
            change.consume()
            val first = state.local(state.bounds.keys.minOrNull() ?: return@detectHorizontalDragGestures)?.center?.x ?: 0f
            val last = state.local(state.bounds.keys.maxOrNull() ?: return@detectHorizontalDragGestures)?.center?.x ?: 0f
            state.dragCenter = ((state.dragCenter ?: 0f) + dx).coerceIn(minOf(first, last), maxOf(first, last))
        },
        onDragEnd = {
            val c = state.dragCenter
            state.dragCenter = null
            c?.let { state.nearest(it) }?.let(onPick)
        },
        onDragCancel = { state.dragCenter = null },
    )
}

@Composable
fun SlidingTabPill(
    state: TabPillState,
    selected: Int,
    backdrop: LayerBackdrop?,
    shape: Shape,
    color: Color,
    /** Blur of the pill at rest, in dp: the glass's own blur. */
    restBlur: Float = 14f,
) {
    val target = state.local(selected) ?: return
    val drag = state.dragCenter
    val targetLeft = if (drag != null) drag - target.width / 2f else target.left
    // Lede: both edges move on ONE spring with no bounce, so the pill arrives at its full size in one glide
    // (two springs let the width land before the position and left a blob between tabs). Once it has arrived,
    // it follows its tab exactly: a compact tab keeps resizing while its label opens.
    val x = remember { Animatable(Float.NaN) }
    val w = remember { Animatable(Float.NaN) }
    var arrivedAt by remember { mutableStateOf(-1) }
    // Lede: the old tab highlight's wiggle, on the pill: a small turn and swell when it lands, settling like a spring.
    val wiggle = remember { Animatable(0f) }
    val wiggleScope = androidx.compose.runtime.rememberCoroutineScope() // so a tab still resizing cannot cut it off
    val glide = spring<Float>(dampingRatio = 1f, stiffness = 1400f) // look: as Lede has it, ~0.2 s, so a tap is as quick as a swipe; with Motion off nothing glides
    LaunchedEffect(targetLeft, target.width, drag != null) {
        if (x.value.isNaN() || drag != null || arrivedAt == selected) {
            x.snapTo(targetLeft); w.snapTo(target.width)
            if (drag == null) arrivedAt = selected
        } else {
            kotlinx.coroutines.coroutineScope {
                launch { x.animateTo(targetLeft, glide) }
                launch { w.animateTo(target.width, glide) }
            }
            arrivedAt = selected
            wiggleScope.launch {
                wiggle.snapTo(1f)
                wiggle.animateTo(0f, spring(dampingRatio = 0.28f, stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow)) // look: the wiggle on landing, as Lede has it
            }
        }
    }
    if (x.value.isNaN() || w.value.isNaN()) return
    val overNow = state.nearest(x.value + w.value / 2f) ?: selected
    androidx.compose.runtime.SideEffect { state.over = overNow }
    val speed = abs(x.velocity)
    val moving = (speed / 1500f).coerceIn(0f, 1f) // 0 at rest, 1 when flying across
    val dragging = drag != null
    val widthPx = w.value.roundToInt().coerceAtLeast(1)
    val heightPx = target.height.roundToInt().coerceAtLeast(1)
    Box(
        Modifier
            .offset { IntOffset(x.value.roundToInt(), target.top.roundToInt()) }
            .layout { m, _ ->
                val p = m.measure(Constraints.fixed(widthPx, heightPx))
                layout(widthPx, heightPx) { p.place(0, 0) }
            }
            .graphicsLayer {
                // Stretch along the way it moves, squash a little across (SimpMusic's damped drag); a held pill swells.
                val swell = if (dragging) 1.08f else 1f
                // Lede: kept small (it was up to 35%) so the pill glides instead of wobbling.
                scaleX = swell * (1f + (speed / 6000f).coerceIn(0f, 0.10f)) * (1f + 0.08f * wiggle.value)
                scaleY = swell * (1f - (speed / 12000f).coerceIn(0f, 0.05f)) * (1f + 0.08f * wiggle.value)
                // A wide pill (one wrapping icon and name) turns less, so its ends do not swing far.
                rotationZ = wiggle.value * (if (size.width > 90.dp.toPx()) 2.5f else 5f)
            }
            .then(
                if (backdrop != null) {
                    Modifier.drawBackdrop(
                        backdrop = backdrop,
                        shape = { shape },
                        highlight = { Highlight(width = 1.dp, alpha = 0.55f + 0.45f * moving) },
                        effects = {
                            vibrancy()
                            // Lede: at rest the pill is frosted like the bar's own glass (so the text under
                            // it reads as blur, not as a clear window); it turns into a clear lens only
                            // while it slides or is dragged, then frosts again.
                            val live = if (dragging) 1f else moving
                            val restBlurDp = maxOf(restBlur, 8f)
                            blur((restBlurDp * (1f - 0.75f * live)).coerceAtLeast(2f).dp.toPx())
                            val p = 0.2f + 0.8f * live
                            lens(8.dp.toPx() * p, 14.dp.toPx() * p, chromaticAberration = true)
                        },
                        onDrawSurface = { drawRect(color) },
                    )
                } else {
                    Modifier.clip(shape).background(color)
                }
            )
    )
}

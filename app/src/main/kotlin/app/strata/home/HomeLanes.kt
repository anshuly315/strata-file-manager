package app.strata.home

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Home's cards in two lanes, or one. A full card takes both lanes and a half one goes to the shorter lane, exactly as
 * [HomePlaces.lay] says, so a card is always where a drag expects it.
 *
 * Android's own staggered grid did this before. It only lays out what is on screen and has to remember the lane of
 * every card above; at the end of a short page it forgets, and pairs of small cards swapped sides or left a gap when
 * scrolling back up. Home has a dozen cards or so, so all of them are laid out, each time from the first.
 */
class HomeLanesState(val scroll: ScrollState) {
    /** Where each card is, by its key, from the top left corner of the first card's place. */
    var places by mutableStateOf<Map<String, IntRect>>(emptyMap())
        internal set

    /** How tall the part of the page is that shows. */
    var viewport = 0
        internal set
    var lane = 0
        internal set
    var gap = 0
        internal set

    /** The space above the first card, which scrolls with the page. */
    var above = 0
        internal set

    internal var sections: Map<String, String> = emptyMap()
    internal val slides = HashMap<String, Slide>()
    internal class Kept(val section: String, val y: Int, val until: Long)

    internal var kept: Kept? = null
    internal var begun = false

    /** Keeps the section in the middle of the page where it is while the view around it changes. */
    fun keepPlace() {
        val middle = scroll.value + viewport / 2 - above
        val key = places.entries.filter { it.key in sections }
            .minByOrNull { (_, at) -> if (middle in at.top..at.bottom) 0 else minOf(abs(at.top - middle), abs(at.bottom - middle)) }?.key ?: return
        kept = Kept(sections.getValue(key), places.getValue(key).top - scroll.value, android.os.SystemClock.uptimeMillis() + KEEP_MS)
    }

    /** Nothing changed after all. */
    fun forgetPlace() {
        kept = null
    }

    internal fun backToKept() {
        val want = kept ?: return
        // The sizes glide to their new values, so the place is kept for a while; a finger on the page ends it.
        if (scroll.isScrollInProgress || android.os.SystemClock.uptimeMillis() > want.until) {
            kept = null
            return
        }
        val key = sections.entries.firstOrNull { it.value == want.section }?.key ?: return
        val at = places[key] ?: return
        // At the very top it stays at the top, rather than sliding what is above out of sight.
        if (scroll.value > 0) scroll.dispatchRawDelta((at.top - want.y - scroll.value).toFloat())
    }

    /** Lets go of a card that was held [by] away from its place; it glides there. */
    fun release(key: String, by: IntOffset) {
        slides[key]?.start(by)
    }

    suspend fun scrollBy(by: Float) {
        scroll.scrollBy(by)
    }
}

@Composable
fun rememberHomeLanesState(): HomeLanesState {
    val scroll = rememberScrollState()
    return remember(scroll) { HomeLanesState(scroll) }
}

/** What is left of a card's way to its place. */
internal class Slide(private val scope: CoroutineScope) {
    var spec: FiniteAnimationSpec<IntOffset>? = null
    var target: IntOffset? = null
    var left by mutableStateOf(IntOffset.Zero)
    private var job: Job? = null

    /** Moves its place. A short way, as while the sizes glide after a pinch, needs no slide of its own. */
    fun goTo(place: IntOffset, still: Boolean, short: Int) {
        val before = target
        target = place
        if (before == null || still || abs(before.x - place.x) + abs(before.y - place.y) < short) return
        start(Snapshot.withoutReadObservation { left } + before - place)
    }

    fun start(from: IntOffset) {
        val how = spec ?: return
        job?.cancel()
        left = from
        job = scope.launch { animate(IntOffset.VectorConverter, from, IntOffset.Zero, animationSpec = how) { now, _ -> left = now } }
    }
}

class HomeLanesScope {
    internal class Card(val key: String, val section: String?, val full: Boolean, val held: Boolean, val content: @Composable () -> Unit)

    internal val cards = ArrayList<Card>()

    /** [section] is the part of Home it belongs to; [held] says a finger is carrying it, so it doesn't slide by itself. */
    fun item(key: String, section: String? = null, full: Boolean = true, held: Boolean = false, content: @Composable () -> Unit) {
        cards += Card(key, section, full, held, content)
    }
}

@Composable
fun HomeLanes(
    state: HomeLanesState,
    lanes: Int,
    modifier: Modifier,
    slide: FiniteAnimationSpec<IntOffset>,
    fade: FiniteAnimationSpec<Float>,
    content: HomeLanesScope.() -> Unit,
) {
    val cards = HomeLanesScope().apply(content).cards
    Layout(
        modifier = modifier
            .onSizeChanged { state.viewport = it.height }
            .verticalScroll(state.scroll)
            .onGloballyPositioned { state.backToKept() }
            .padding(MARGIN)
            .fillMaxWidth(),
        content = {
            for (card in cards) key(card.key) {
                val scope = rememberCoroutineScope()
                val mine = remember { Slide(scope) }
                mine.spec = slide
                state.slides[card.key] = mine
                androidx.compose.runtime.DisposableEffect(card.key) {
                    onDispose { if (state.slides[card.key] === mine) state.slides.remove(card.key) }
                }
                // The first cards have Home's own entrance; one that comes later fades in.
                var seen by remember { mutableFloatStateOf(if (state.begun) 0f else 1f) }
                LaunchedEffect(Unit) { if (seen < 1f) animate(0f, 1f, animationSpec = fade) { now, _ -> seen = now } }
                Box(Modifier.graphicsLayer { alpha = seen }) { card.content() }
            }
        },
    ) { measurables, constraints ->
        val gap = GAP.roundToPx()
        val width = constraints.maxWidth
        val lane = if (lanes == 1) width else (width - gap) / 2
        val placed = measurables.mapIndexed { i, each ->
            each.measure(Constraints.fixedWidth(if (lanes == 1 || cards[i].full) width else lane))
        }
        val at = HomePlaces.lay(cards.mapIndexed { i, card -> HomeSlot(card.key, placed[i].height, lanes == 1 || card.full) }, lane, gap, gap)
        val height = cards.indices.maxOfOrNull { at.getValue(cards[it].key).second + placed[it].height } ?: 0
        val now = cards.indices.associate { i ->
            val (x, y) = at.getValue(cards[i].key)
            cards[i].key to IntRect(IntOffset(x, y), IntSize(placed[i].width, placed[i].height))
        }
        state.gap = gap
        state.lane = lane
        state.above = MARGIN.roundToPx()
        state.sections = cards.filter { it.section != null }.associate { it.key to it.section!! }
        if (Snapshot.withoutReadObservation { state.places } != now) state.places = now
        state.begun = true
        val short = SHORT.roundToPx()
        // A page shorter than the screen still starts at the top.
        layout(width, maxOf(height, constraints.minHeight)) {
            cards.forEachIndexed { i, card ->
                val place = now.getValue(card.key).topLeft
                val way = state.slides[card.key]
                way?.goTo(place, card.held, short)
                placed[i].placeWithLayer(place, zIndex = if (card.held) 1f else 0f) {
                    val left = if (card.held) IntOffset.Zero else way?.left ?: IntOffset.Zero
                    translationX = left.x.toFloat()
                    translationY = left.y.toFloat()
                }
            }
        }
    }
}

private val MARGIN = 16.dp
private val GAP = 12.dp
private val SHORT = 24.dp
private const val KEEP_MS = 700L

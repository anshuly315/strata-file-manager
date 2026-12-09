package app.strata.feel

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.delay

/** What one drag-to-select gesture remembers between its events. */
private class DragRun {
    var anchor = -1
    var last = -1
    var base: Set<String> = emptySet()
    var point = Offset.Zero
}

/**
 * Long-press a file, keep the finger down and drag: every file passed is picked too, and the list
 * scrolls by itself near the top and bottom. The rows keep their own long press, which picks the
 * first file; this only adds the dragging.
 *
 * [paths] are the shown files in order, [itemAt] gives the index under a point of the list,
 * [topRoom] and [bottomRoom] are the parts of the list hidden under bars.
 */
@Composable
fun Modifier.dragSelect(
    enabled: Boolean,
    paths: List<String>,
    selection: Set<String>,
    topRoom: Dp,
    bottomRoom: Dp,
    itemAt: (Offset) -> Int?,
    scrollBy: suspend (Float) -> Unit,
    onSelect: (Set<String>) -> Unit,
): Modifier {
    if (!enabled) return this
    val haptics by rememberUpdatedState(LocalHaptics.current)
    val pathsNow by rememberUpdatedState(paths)
    val selectionNow by rememberUpdatedState(selection)
    val itemAtNow by rememberUpdatedState(itemAt)
    val scrollNow by rememberUpdatedState(scrollBy)
    val onSelectNow by rememberUpdatedState(onSelect)
    val density = LocalDensity.current
    val topNow by rememberUpdatedState(with(density) { topRoom.toPx() })
    val bottomNow by rememberUpdatedState(with(density) { bottomRoom.toPx() })
    val run = remember { DragRun() }
    // Pixels to scroll each frame while the finger rests near an edge. 0 when it doesn't.
    var speed by remember { mutableFloatStateOf(0f) }

    val reach: (Int) -> Unit = remember {
        { index ->
            val list = pathsNow
            if (index != run.last && run.anchor in list.indices && index in list.indices) {
                run.last = index
                onSelectNow(run.base + list.subList(min(run.anchor, index), max(run.anchor, index) + 1))
                haptics.tick()
            }
        }
    }

    val scrolling = speed != 0f
    LaunchedEffect(scrolling) {
        while (scrolling) {
            scrollNow(speed)
            itemAtNow(run.point)?.let(reach)
            delay(16)
        }
    }

    return pointerInput(Unit) {
        val edge = 64.dp.toPx()
        val fastest = 20.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val start = itemAtNow(down.position) ?: return@awaitEachGesture
            val before = selectionNow
            if (!heldStill(down)) return@awaitEachGesture
            run.anchor = start
            run.last = start
            run.base = before
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break
                    // Nothing is picked until the row's own long press has picked the first file. Until then
                    // the touch is left alone, so that long press is never taken away from the row.
                    if (selectionNow.isEmpty()) continue
                    if (change.positionChanged()) change.consume()
                    run.point = change.position
                    val y = change.position.y
                    val top = topNow + edge
                    val bottom = size.height - bottomNow - edge
                    speed = when {
                        y < top -> -fastest * ((top - y) / edge).coerceIn(0f, 1f)
                        y > bottom -> fastest * ((y - bottom) / edge).coerceIn(0f, 1f)
                        else -> 0f
                    }
                    itemAtNow(change.position)?.let(reach)
                }
            } finally {
                speed = 0f
                run.anchor = -1
            }
        }
    }
}

/** True when the finger stayed down and in place for as long as a long press takes. */
private suspend fun AwaitPointerEventScope.heldStill(down: PointerInputChange): Boolean {
    val slop = viewConfiguration.touchSlop
    val gaveUp = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
        var still = true
        while (still) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull { it.id == down.id }
            still = change != null && change.pressed && event.changes.size == 1 &&
                (change.position - down.position).getDistance() <= slop
        }
        true
    }
    return gaveUp == null
}

/**
 * Two fingers moving apart or together. [onStep] gets +1 each time they have spread by a third,
 * and -1 each time they have closed by as much. [onStretch] follows the fingers in between: 1 at
 * rest, above 1 while spreading towards the next step, below 1 while closing, and 1 again when
 * the fingers lift.
 */
fun Modifier.pinchSteps(enabled: Boolean, onStretch: (Float) -> Unit = {}, onStep: (Int) -> Unit): Modifier =
    if (!enabled) {
        this
    } else {
        pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                var base = 0f
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val fingers = event.changes.filter { it.pressed }
                    if (fingers.size >= 2) {
                        val span = (fingers[0].position - fingers[1].position).getDistance()
                        when {
                            base == 0f -> base = span
                            span > base * 1.3f -> {
                                onStep(1)
                                base = span
                            }
                            span < base / 1.3f -> {
                                onStep(-1)
                                base = span
                            }
                        }
                        onStretch(if (base > 0f) span / base else 1f)
                        // Two fingers never scroll the list or press a row.
                        event.changes.forEach { it.consume() }
                    } else {
                        base = 0f
                        onStretch(1f)
                    }
                } while (event.changes.any { it.pressed })
                onStretch(1f)
            }
        }
    }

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
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.delay

/** Where a carry of picked files is: just picked up, moving, or let go. */
enum class CarryStep { START, MOVE, END }

/** What one drag-to-select gesture remembers between its events. */
private class DragRun {
    var anchor = -1
    var last = -1
    var base: Set<String> = emptySet()
    var point = Offset.Zero
    var carrying = false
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
    /**
     * Picking up: a long press on a file that is already selected, then moving the finger, carries the whole
     * selection instead of picking more. [onCarry] follows the finger, in the window root's coordinates, with
     * the files carried.
     */
    canCarry: Boolean = false,
    onCarry: (CarryStep, Offset, Set<String>) -> Unit = { _, _, _ -> },
): Modifier {
    if (!enabled && !canCarry) return this
    val selectOn by rememberUpdatedState(enabled)
    val carryOn by rememberUpdatedState(canCarry)
    val onCarryNow by rememberUpdatedState(onCarry)
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val toRoot: (Offset) -> Offset = remember { { p -> place[0]?.takeIf { it.isAttached }?.localToRoot(p) ?: p } }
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
            // Carried files: the rows slide under a resting finger, so where they would land changes too.
            if (run.carrying) onCarryNow(CarryStep.MOVE, toRoot(run.point), run.base)
            delay(16)
        }
    }

    return onGloballyPositioned { place[0] = it }.pointerInput(Unit) {
        val edge = 64.dp.toPx()
        val fastest = 20.dp.toPx()
        fun edgeSpeed(y: Float): Float {
            val top = topNow + edge
            val bottom = size.height - bottomNow - edge
            return when {
                y < top -> -fastest * ((top - y) / edge).coerceIn(0f, 1f)
                y > bottom -> fastest * ((y - bottom) / edge).coerceIn(0f, 1f)
                else -> 0f
            }
        }
        fun inRoot(point: Offset): Offset = toRoot(point)
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val start = itemAtNow(down.position) ?: return@awaitEachGesture
            val before = selectionNow
            val pickUp = carryOn && before.isNotEmpty() && pathsNow.getOrNull(start)?.let { it in before } == true
            if (!pickUp && !selectOn) return@awaitEachGesture
            if (!heldStill(down)) return@awaitEachGesture
            if (pickUp) {
                // The row's own long press has just let go of this file. Only a move after it means "carry":
                // lifting the finger in place keeps that, so a long press still unpicks a file.
                var carrying = false
                var last = down.position
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        last = change.position
                        if (!carrying) {
                            if ((change.position - down.position).getDistance() < viewConfiguration.touchSlop) continue
                            carrying = true
                            run.carrying = true
                            onSelectNow(before)
                            haptics.longPress()
                            run.anchor = -1
                            run.base = before
                            onCarryNow(CarryStep.START, inRoot(change.position), before)
                        }
                        if (change.positionChanged()) change.consume()
                        run.point = change.position
                        // Only a finger over this list scrolls it; over the other pane it is aiming there.
                        val over = change.position.x >= 0f && change.position.x < size.width
                        speed = if (over) edgeSpeed(change.position.y) else 0f
                        onCarryNow(CarryStep.MOVE, inRoot(change.position), before)
                    }
                } finally {
                    speed = 0f
                    run.carrying = false
                    if (carrying) onCarryNow(CarryStep.END, inRoot(last), before)
                }
                return@awaitEachGesture
            }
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
                    speed = edgeSpeed(change.position.y)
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
 * Two fingers moving apart or together. [onStart] says whether they are one above the other, read when the
 * second lands and kept for the whole pinch. [onMove] gets how far apart they are over how far they were
 * then, and [onEnd] comes when fewer than two are left. From the second finger on, nothing under them
 * scrolls or is pressed.
 */
fun Modifier.pinchTrack(
    enabled: Boolean,
    onStart: (vertical: Boolean) -> Unit,
    onMove: (ratio: Float) -> Unit,
    onEnd: () -> Unit,
): Modifier =
    if (!enabled) {
        this
    } else {
        pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                var base = 0f
                try {
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val fingers = event.changes.filter { it.pressed }
                        if (fingers.size >= 2) {
                            val between = fingers[0].position - fingers[1].position
                            val span = between.getDistance()
                            if (base == 0f) {
                                if (span > 0f) {
                                    base = span
                                    onStart(kotlin.math.abs(between.y) > kotlin.math.abs(between.x))
                                }
                            } else {
                                onMove(span / base)
                            }
                            event.changes.forEach { it.consume() }
                        } else if (base != 0f) {
                            base = 0f
                            onEnd()
                        }
                    } while (event.changes.any { it.pressed })
                } finally {
                    if (base != 0f) onEnd()
                }
            }
        }
    }

/**
 * A pinch counted in steps ([PinchSteps]): [onStep] gets +1 or -1 and says whether the size changed.
 * [onStretch] follows the fingers in between: 1 at rest, above 1 while spreading towards the next step,
 * below 1 while closing, and 1 again when they lift.
 */
fun Modifier.pinchSteps(enabled: Boolean, onStretch: (Float) -> Unit = {}, onStep: (step: Int, vertical: Boolean) -> Boolean): Modifier {
    if (!enabled) return this
    val steps = PinchSteps()
    return pinchTrack(
        true,
        onStart = { steps.start(it) },
        onMove = { ratio -> onStretch(steps.move(ratio, onStep)) },
        onEnd = { onStretch(1f) },
    )
}

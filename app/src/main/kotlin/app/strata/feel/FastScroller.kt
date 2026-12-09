package app.strata.feel

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.strata.motion.LocalMotion
import app.strata.skin.LocalSkin
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/** Lists shorter than this don't get a handle: they are quick to scroll by hand. */
private const val LONG_LIST = 40

/**
 * A handle at the right edge of a long list. It shows while the list moves; drag it to race through
 * the list, with a bubble that says where you are ([label] of the top row) and a tick each time
 * that changes. An idea every long list on a phone needs; this one is Strata's own.
 *
 * [first] and [visible] read the list's first visible index and how many rows are on screen.
 */
@Composable
fun BoxScope.FastScroller(
    count: Int,
    first: () -> Int,
    visible: () -> Int,
    moving: Boolean,
    topRoom: Dp,
    bottomRoom: Dp,
    label: (Int) -> String,
    scrollTo: suspend (Int) -> Unit,
) {
    if (count < LONG_LIST) return
    val colors = LocalSkin.current.colors
    val motion = LocalMotion.current
    val haptics by rememberUpdatedState(LocalHaptics.current)
    val countNow by rememberUpdatedState(count)
    val visibleNow by rememberUpdatedState(visible)
    val labelNow by rememberUpdatedState(label)
    val scrollNow by rememberUpdatedState(scrollTo)
    val density = LocalDensity.current
    val thumbHeight = 52.dp
    val thumbPx = with(density) { thumbHeight.toPx() }
    var trackPx by remember { mutableIntStateOf(0) }
    var dragging by remember { mutableStateOf(false) }
    // Where the handle's top is while a finger holds it, in pixels down the track.
    var held by remember { mutableFloatStateOf(0f) }
    // The row asked for by the drag; -1 when none.
    var wanted by remember { mutableIntStateOf(-1) }
    var bubble by remember { mutableStateOf("") }

    // Shown while the list moves or the handle is held, and for a moment after.
    var awake by remember { mutableStateOf(false) }
    LaunchedEffect(moving, dragging) {
        if (moving || dragging) {
            awake = true
        } else {
            delay(1400)
            awake = false
        }
    }
    val show by animateFloatAsState(if (awake) 1f else 0f, motion.effect(), label = "scroll handle")

    LaunchedEffect(Unit) {
        snapshotFlow { wanted }.collectLatest { row -> if (row >= 0) scrollNow(row) }
    }

    val range = (trackPx - thumbPx).coerceAtLeast(1f)
    val rangeNow by rememberUpdatedState(range)
    val top = if (dragging) {
        held
    } else {
        val beyond = (count - visible()).coerceAtLeast(1)
        (first().toFloat() / beyond).coerceIn(0f, 1f) * range
    }
    val topNow by rememberUpdatedState(top)

    Box(
        Modifier
            .align(Alignment.TopEnd)
            .fillMaxHeight()
            .padding(top = topRoom + 4.dp, bottom = bottomRoom + 4.dp)
            .width(1.dp)
            .onSizeChanged { trackPx = it.height },
    )
    if (show < 0.01f || trackPx <= thumbPx) return

    // The part under the finger is wider than the part that is drawn, so it is easy to catch.
    Box(
        Modifier
            .align(Alignment.TopEnd)
            .padding(top = topRoom + 4.dp)
            .offset { IntOffset(0, top.roundToInt()) }
            .width(32.dp)
            .height(thumbHeight)
            .graphicsLayer { alpha = show }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    val grip = down.position.y
                    held = topNow
                    dragging = true
                    haptics.tap()
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            change.consume()
                            // The handle moves with the finger, so the finger's place on it is added to the handle's own.
                            held = (held + change.position.y - grip).coerceIn(0f, rangeNow)
                            val beyond = (countNow - visibleNow()).coerceAtLeast(1)
                            val row = (held / rangeNow * beyond).roundToInt().coerceIn(0, countNow - 1)
                            wanted = row
                            val text = labelNow(row)
                            if (text != bubble) {
                                if (bubble.isNotEmpty()) haptics.tick()
                                bubble = text
                            }
                        }
                    } finally {
                        dragging = false
                        wanted = -1
                        bubble = ""
                    }
                }
            },
        contentAlignment = Alignment.CenterEnd,
    ) {
        val wide by animateFloatAsState(if (dragging) 8f else 5f, motion.press(), label = "handle width")
        Box(
            Modifier
                .padding(end = 4.dp)
                .width(wide.dp)
                .fillMaxHeight()
                .clip(CircleShape)
                .background(if (dragging) colors.accent else colors.textSecondary.copy(alpha = 0.6f)),
        )
    }

    if (dragging && bubble.isNotEmpty()) {
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(top = topRoom + 4.dp, end = 44.dp)
                .offset { IntOffset(0, top.roundToInt()) }
                .height(thumbHeight)
                .clip(RoundedCornerShape(26.dp))
                .background(colors.accent)
                .padding(horizontal = 18.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(bubble, color = colors.onAccent, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

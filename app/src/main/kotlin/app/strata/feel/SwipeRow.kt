package app.strata.feel

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.strata.motion.LocalMotion
import app.strata.skin.LocalSkin
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/*
 * Swipe a row sideways to act on it. The idea and the feel (the action's colour and icon wait behind
 * the row, a tap in the hand when the swipe has gone far enough, the row springs back) follow the
 * swipe rows in Lede, which uses Saket Narayan's swipe library. This is Strata's own small version.
 */

/** What waits behind a row on one side. */
class SwipeAct(val icon: ImageVector, val label: String, val color: Color, val onColor: Color, val action: () -> Unit)

val SwipeChoice.icon: ImageVector
    get() = when (this) {
        SwipeChoice.NONE, SwipeChoice.SELECT -> Icons.Filled.CheckCircle
        SwipeChoice.DELETE -> Icons.Filled.Delete
        SwipeChoice.SHARE -> Icons.Filled.Share
        SwipeChoice.COPY -> Icons.Filled.ContentCopy
        SwipeChoice.CUT -> Icons.Filled.ContentCut
        SwipeChoice.PROPERTIES -> Icons.Filled.Info
        SwipeChoice.OPEN_WITH -> Icons.AutoMirrored.Filled.OpenInNew
        SwipeChoice.RENAME -> Icons.Filled.DriveFileRenameOutline
        SwipeChoice.TAGS -> Icons.AutoMirrored.Filled.Label
        SwipeChoice.FAVOURITE -> Icons.Filled.Star
        SwipeChoice.PIN -> Icons.Filled.PushPin
    }

/** The action for a choice in the skin's colours, or null for "nothing". */
@Composable
fun SwipeChoice.toAct(run: () -> Unit): SwipeAct? {
    if (this == SwipeChoice.NONE) return null
    val colors = LocalSkin.current.colors
    return if (this == SwipeChoice.DELETE) {
        SwipeAct(icon, label, colors.error, MaterialTheme.colorScheme.onError, run)
    } else {
        SwipeAct(icon, label, colors.accent, colors.onAccent, run)
    }
}

/**
 * [content] can be pulled sideways: to the right for [right], to the left for [left]. Let go past the
 * mark and the action runs; short of it, nothing happens. Either way the row slides back.
 */
@Composable
fun SwipeRow(
    right: SwipeAct?,
    left: SwipeAct?,
    modifier: Modifier = Modifier,
    shape: Shape = RectangleShape,
    content: @Composable () -> Unit,
) {
    if (right == null && left == null) {
        Box(modifier) { content() }
        return
    }
    val haptics = LocalHaptics.current
    val motion = LocalMotion.current
    val scope = rememberCoroutineScope()
    val rightNow by rememberUpdatedState(right)
    val leftNow by rememberUpdatedState(left)
    // How far the finger has pulled the row, in pixels.
    var pulled by remember { mutableFloatStateOf(0f) }
    var width by remember { mutableIntStateOf(0) }
    var settle by remember { mutableStateOf<Job?>(null) }
    val most = with(LocalDensity.current) { 88.dp.toPx() }
    val mark = if (width > 0) min(most, width * 0.3f) else most
    val drag = rememberDraggableState { delta ->
        val before = abs(pulled) >= mark
        val next = pulled + delta
        pulled = if ((next > 0f && rightNow == null) || (next < 0f && leftNow == null)) 0f else next
        val after = abs(pulled) >= mark
        if (after && !before) haptics.threshold() else if (before && !after) haptics.tick()
    }
    // Past the mark the row follows the finger more slowly, so it feels held.
    val shown = if (abs(pulled) <= mark) pulled else (mark + (abs(pulled) - mark) * 0.3f) * (if (pulled < 0f) -1f else 1f)
    val armed = abs(pulled) >= mark
    Box(
        modifier
            .onSizeChanged { width = it.width }
            .draggable(
                state = drag,
                orientation = Orientation.Horizontal,
                onDragStarted = { settle?.cancel() },
                onDragStopped = {
                    val from = pulled
                    val act = if (from >= mark) rightNow else if (from <= -mark) leftNow else null
                    settle = scope.launch {
                        animate(from, 0f, animationSpec = motion.effect(240)) { value, _ -> pulled = value }
                    }
                    act?.action?.invoke()
                },
            ),
    ) {
        val act = if (shown > 0f) right else if (shown < 0f) left else null
        if (act != null) {
            val reach = (abs(pulled) / mark).coerceIn(0f, 1f)
            val pop by animateFloatAsState(if (armed) 1.2f else 0.7f + 0.3f * reach, motion.press(), label = "swipe icon")
            Box(
                Modifier
                    .matchParentSize()
                    .clip(shape)
                    // Only the strip the row has left bare is painted, since many rows are see-through.
                    .drawWithContent {
                        val strip = abs(shown)
                        val from = if (shown > 0f) 0f else size.width - strip
                        clipRect(left = from, right = from + strip) {
                            drawRect(act.color.copy(alpha = if (armed) 1f else 0.25f + 0.45f * reach))
                            this@drawWithContent.drawContent()
                        }
                    },
            ) {
                Icon(
                    act.icon,
                    contentDescription = act.label,
                    tint = act.onColor,
                    modifier = Modifier
                        .align(if (shown > 0f) Alignment.CenterStart else Alignment.CenterEnd)
                        .padding(horizontal = 22.dp)
                        .size(24.dp)
                        .graphicsLayer {
                            scaleX = pop
                            scaleY = pop
                            alpha = 0.4f + 0.6f * reach
                        },
                )
            }
        }
        Box(Modifier.offset { IntOffset(shown.roundToInt(), 0) }) { content() }
    }
}

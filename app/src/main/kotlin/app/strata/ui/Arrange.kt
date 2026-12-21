package app.strata.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.strata.feel.LocalHaptics
import app.strata.skin.LocalSkin

/**
 * The one way Strata arranges a list, wherever it does (Home, menus, bars, the side panel, joined PDFs):
 * - drag a row by its handle (or hold the row anywhere first) to move it; it lifts and the others make room;
 * - tap the eye to show or hide it, when hiding applies; a hidden row stays, dimmed, so it can come back;
 * - TalkBack offers "Move up" and "Move down" on each row instead of dragging.
 *
 * [canMove] says whether the row at one index may take the place of its neighbour (a bar's unused buttons
 * stay below its used ones). [below] adds a line under a row, such as where a menu item goes.
 */
@Composable
fun <T> ArrangeList(
    items: List<T>,
    idOf: (T) -> String,
    label: (T) -> String,
    onMove: (from: Int, to: Int) -> Unit,
    modifier: Modifier = Modifier,
    canMove: (from: Int, to: Int) -> Boolean = { _, _ -> true },
    shown: ((T) -> Boolean)? = null,
    onShow: ((T, Boolean) -> Unit)? = null,
    dim: (T) -> Boolean = { shown?.invoke(it) == false },
    note: (T) -> String? = { if (shown?.invoke(it) == false) "Hidden" else null },
    leading: (@Composable (T) -> Unit)? = null,
    below: (@Composable (T) -> Unit)? = null,
    /** Something at the row's end in place of the eye (a small pill that cycles a choice). */
    trailing: (@Composable (T) -> Unit)? = null,
    /** Tighter rows, for long lists. */
    compact: Boolean = false,
) {
    val colors = LocalSkin.current.colors
    val haptics = LocalHaptics.current
    val itemsNow by rememberUpdatedState(items)
    val onMoveNow by rememberUpdatedState(onMove)
    val canMoveNow by rememberUpdatedState(canMove)
    var held by remember { mutableStateOf<String?>(null) }
    var shift by remember { mutableFloatStateOf(0f) }
    val heights = remember { mutableStateMapOf<String, Int>() }
    val gap = with(LocalDensity.current) { 6.dp.toPx() }
    val shape = RoundedCornerShape(14.dp)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEachIndexed { i, item ->
            val id = idOf(item)
            key(id) {
                val lifted = held == id
                // One drag, from the handle at once or from a long press anywhere on the row.
                var at = -1
                val start: (Offset) -> Unit = {
                    at = itemsNow.indexOfFirst { idOf(it) == id }
                    held = id
                    shift = 0f
                    haptics.longPress()
                }
                val drag: (PointerInputChange, Offset) -> Unit = { change, amount ->
                    change.consume()
                    shift += amount.y
                    // A neighbour's own height decides when to swap, so rows of different heights move right.
                    val down = itemsNow.getOrNull(at + 1)?.let { (heights[idOf(it)] ?: 0) + gap } ?: Float.MAX_VALUE
                    val up = itemsNow.getOrNull(at - 1)?.let { (heights[idOf(it)] ?: 0) + gap } ?: Float.MAX_VALUE
                    if (shift > down / 2 && at < itemsNow.lastIndex && canMoveNow(at, at + 1)) {
                        onMoveNow(at, at + 1); at++; shift -= down; haptics.tick()
                    } else if (shift < -up / 2 && at > 0 && canMoveNow(at, at - 1)) {
                        onMoveNow(at, at - 1); at--; shift += up; haptics.tick()
                    }
                }
                val end: () -> Unit = { held = null; shift = 0f }
                val movable = (i > 0 && canMove(i, i - 1)) || (i < items.lastIndex && canMove(i, i + 1))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .onSizeChanged { heights[id] = it.height }
                        .zIndex(if (lifted) 1f else 0f)
                        .graphicsLayer {
                            translationY = if (lifted) shift else 0f
                            val grow = if (lifted) 1.03f else 1f
                            scaleX = grow
                            scaleY = grow
                            shadowElevation = if (lifted) 12f else 0f
                            this.shape = shape
                        }
                        .clip(shape)
                        .background(if (lifted) colors.card else colors.text.copy(alpha = 0.05f))
                        .semantics {
                            customActions = listOfNotNull(
                                if (i > 0 && canMove(i, i - 1)) CustomAccessibilityAction("Move up") { onMoveNow(i, i - 1); true } else null,
                                if (i < items.lastIndex && canMove(i, i + 1)) CustomAccessibilityAction("Move down") { onMoveNow(i, i + 1); true } else null,
                            )
                        }
                        .then(if (movable) Modifier.pointerInput(id) { detectDragGesturesAfterLongPress(onDragStart = start, onDragEnd = end, onDragCancel = end, onDrag = drag) } else Modifier),
                ) {
                    Row(Modifier.fillMaxWidth().heightIn(min = if (compact) 44.dp else 56.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Filled.DragIndicator, contentDescription = null,
                            tint = colors.textSecondary.copy(alpha = if (movable) 1f else 0.25f),
                            modifier = Modifier
                                .then(if (movable) Modifier.pointerInput(id) { detectDragGestures(onDragStart = start, onDragEnd = end, onDragCancel = end, onDrag = drag) } else Modifier)
                                .padding(start = 10.dp, end = 8.dp, top = if (compact) 11.dp else 16.dp, bottom = if (compact) 11.dp else 16.dp)
                                .size(22.dp),
                        )
                        // A hidden row reads in the softer text colour, which still passes 4.5:1, beside its
                        // crossed-out eye and note: see-through text fell to about 2:1.
                        val dimmed = dim(item)
                        if (leading != null) Row(Modifier.alpha(if (dimmed) 0.7f else 1f).padding(end = 10.dp)) { leading(item) }
                        Column(Modifier.weight(1f).padding(end = 4.dp)) {
                            Text(label(item), style = MaterialTheme.typography.bodyLarge, maxLines = 2, color = if (dimmed) colors.textSecondary else colors.text)
                            note(item)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 1) }
                        }
                        if (trailing != null) {
                            Box(Modifier.padding(end = 10.dp)) { trailing(item) }
                        } else if (shown != null && onShow != null) {
                            val on = shown(item)
                            IconButton(onClick = { onShow(item, !on) }) {
                                Icon(
                                    if (on) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                                    contentDescription = if (on) "Hide ${label(item)}" else "Show ${label(item)}",
                                    tint = if (on) colors.accent else colors.textSecondary,
                                )
                            }
                        } else {
                            androidx.compose.foundation.layout.Spacer(Modifier.size(12.dp))
                        }
                    }
                    if (below != null) Row(Modifier.padding(start = 42.dp, end = 12.dp, bottom = 10.dp)) { below(item) }
                }
            }
        }
    }
}

/** The line that says how an [ArrangeList] works, above it. */
@Composable
fun ArrangeHint(showHide: Boolean, modifier: Modifier = Modifier) {
    val soft = LocalSkin.current.colors.textSecondary
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.DragIndicator, contentDescription = null, tint = soft, modifier = Modifier.size(18.dp))
        Text(" Drag to move.", style = MaterialTheme.typography.bodyMedium, color = soft)
        if (showHide) {
            Text("  ", style = MaterialTheme.typography.bodyMedium)
            Icon(Icons.Filled.Visibility, contentDescription = null, tint = soft, modifier = Modifier.size(18.dp))
            Text(" Show or hide.", style = MaterialTheme.typography.bodyMedium, color = soft)
        }
    }
}

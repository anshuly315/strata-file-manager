package app.strata.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.strata.skin.LocalSkin
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

/** Text picked on one page: from the character [anchor] to [end], in either order. */
data class PdfSelection(val page: Int, val anchor: Int, val end: Int) {
    val range: IntRange get() = minOf(anchor, end)..maxOf(anchor, end)
}

/**
 * Hold a finger on a page to pick the word under it, and keep it down and move to pick more, as in
 * any Android text. A quick tap or a scroll is left alone, so the list scrolls and double tap zooms.
 * Points are handed over as fractions of the page.
 */
fun Modifier.holdToSelect(onHold: (Float, Float) -> Unit, onDrag: (Float, Float) -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val slop = viewConfiguration.touchSlop
        var moved = false
        // Wait out the hold; any movement or lift before then means this was a scroll or a tap.
        val early = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            var over = false
            while (!over) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id }
                if (change == null || !change.pressed) over = true
                else if (event.changes.size > 1 || (change.position - down.position).getDistance() > slop) { moved = true; over = true }
            }
            true
        }
        if (early != null || moved) return@awaitEachGesture
        onHold(down.position.x / size.width, down.position.y / size.height)
        // Still held: moving the finger stretches the selection, and the list doesn't scroll.
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) { change.consume(); break }
            change.consume()
            onDrag(change.position.x / size.width, change.position.y / size.height)
        }
    }
}

/** The selected text shaded on its page, with a handle at each end to drag. */
@Composable
fun PdfSelectionLayer(glyphs: PageGlyphs, selection: PdfSelection, onMove: (start: Boolean, Int) -> Unit) {
    val accent = LocalSkin.current.colors.accent
    val range = selection.range
    val lines = remember(glyphs, range) { glyphs.linesOf(range) }
    val first = glyphs.boxes.getOrNull(range.first)
    val last = glyphs.boxes.getOrNull(range.last)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        Canvas(Modifier.fillMaxSize()) {
            for (b in lines) {
                // A character's box ends at the baseline; reach down for the tails of g, p and q.
                val tail = (b.bottom - b.top) * h * 0.28f
                drawRect(accent.copy(alpha = 0.32f), topLeft = Offset(b.left * w - 1f, b.top * h - 1f), size = Size((b.right - b.left) * w + 2f, (b.bottom - b.top) * h + tail + 2f))
            }
        }
        // The handles hang just under the letters' tails, so they don't hide the line below more than they must.
        if (first != null) Handle(first.left * w, (first.bottom + (first.bottom - first.top) * 0.28f) * h, w, h, glyphs) { onMove(true, it) }
        if (last != null) Handle(last.right * w, (last.bottom + (last.bottom - last.top) * 0.28f) * h, w, h, glyphs) { onMove(false, it) }
    }
}

/** A round handle hanging below one end of the selection; dragging it moves that end. */
@Composable
private fun Handle(x: Float, y: Float, w: Float, h: Float, glyphs: PageGlyphs, onMove: (Int) -> Unit) {
    val accent = LocalSkin.current.colors.accent
    val half = with(LocalDensity.current) { 7.dp.toPx() }
    val move by rememberUpdatedState(onMove)
    // Where the finger is, followed from the start of a drag so the handle tracks it smoothly.
    var at by remember { mutableStateOf(Offset.Zero) }
    Box(
        Modifier
            .offset { IntOffset((x - half).roundToInt(), y.roundToInt()) }
            .size(14.dp)
            .clip(CircleShape)
            .background(accent)
            .pointerInput(glyphs) {
                detectDragGestures(
                    onDragStart = { at = Offset(x, y - half * 3) },
                    onDrag = { change, drag ->
                        change.consume()
                        at += drag
                        glyphs.nearest(at.x / w, at.y / h)?.let(move)
                    },
                )
            },
    )
}

/** What can be done with the selected text. */
@Composable
fun PdfSelectionBar(chars: Int, onCopy: () -> Unit, onShare: () -> Unit, onFind: () -> Unit, onWholePage: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalSkin.current.colors
    Surface(modifier.padding(12.dp), shape = RoundedCornerShape(24.dp), color = colors.card.compositeOver(colors.background), contentColor = colors.text, shadowElevation = 6.dp) {
        Row(Modifier.padding(start = 4.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = "Clear the selection") }
            Text("%,d".format(chars), color = colors.textSecondary, modifier = Modifier.padding(end = 4.dp))
            TextButton(onClick = onCopy) { Text("Copy") }
            TextButton(onClick = onShare) { Text("Share") }
            TextButton(onClick = onFind) { Text("Find") }
            TextButton(onClick = onWholePage) { Text("Page") }
        }
    }
}

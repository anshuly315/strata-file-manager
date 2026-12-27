package app.strata.tools

import app.strata.feel.unspoken
import app.strata.feel.slides
import app.strata.feel.ChoiceChip
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.strata.motion.MovingDialog
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

internal enum class MarkKind(val label: String) { PEN("Pen"), MARKER("Marker"), ARROW("Arrow"), BOX("Box"), TEXT("Text"), BLUR("Blur"), COVER("Cover") }

/**
 * Something drawn on a photo. Points are shares of the turned picture and [size] a share of its longer side, so the
 * same mark fits the small picture on the screen and the full one that is saved.
 */
internal data class Mark(val kind: MarkKind, val points: List<Offset>, val colour: Int, val size: Float, val text: String = "", /** Quarter turns of the text. */ val turns: Int = 0) {
    fun turned(by: Int): Mark = when (((by % 4) + 4) % 4) {
        1 -> copy(points = points.map { Offset(1f - it.y, it.x) }, turns = (turns + 1) % 4)
        2 -> turned(1).turned(1)
        3 -> turned(2).turned(1)
        else -> this
    }

    /** Mirrored left to right. Text moves along but stays readable. */
    fun flipped(): Mark = copy(points = points.map { Offset(1f - it.x, it.y) }, turns = (4 - turns) % 4)

    /** Whether it is large enough to have been meant. */
    val meant: Boolean get() = when (kind) {
        MarkKind.PEN, MarkKind.MARKER -> points.isNotEmpty()
        MarkKind.TEXT -> text.isNotBlank()
        MarkKind.ARROW -> hypot(points.last().x - points.first().x, points.last().y - points.first().y) > 0.015f
        else -> abs(points.last().x - points.first().x) > 0.008f && abs(points.last().y - points.first().y) > 0.008f
    }
}

/** [dial] is 0 to 1; thickness as a share of the picture's longer side. */
internal fun markSize(kind: MarkKind, dial: Float): Float = when (kind) {
    MarkKind.MARKER -> 0.012f + 0.05f * dial
    MarkKind.TEXT -> 0.025f + 0.11f * dial
    else -> 0.002f + 0.018f * dial
}

/** Average colours of the squares [area] of [source] is cut into: what a blurred part is painted with. */
private fun squares(source: Bitmap, area: RectF): Bitmap? {
    val left = area.left.toInt().coerceIn(0, source.width - 1)
    val top = area.top.toInt().coerceIn(0, source.height - 1)
    val w = ceil(area.right).toInt().coerceIn(left + 1, source.width) - left
    val h = ceil(area.bottom).toInt().coerceIn(top + 1, source.height) - top
    // Large squares, and never many across a small part, so that writing can't be read back out of them.
    val edge = maxOf(maxOf(source.width, source.height) / 24f, minOf(w, h) / 2.5f, 1f)
    val across = ceil(w / edge).toInt().coerceAtLeast(1)
    val down = ceil(h / edge).toInt().coerceAtLeast(1)
    val out = IntArray(across * down)
    for (y in 0 until down) for (x in 0 until across) {
        var a = 0; var r = 0; var g = 0; var b = 0
        for (i in 0 until SAMPLES) for (j in 0 until SAMPLES) {
            val c = source.getPixel(
                (left + (x + (i + 0.5f) / SAMPLES) * w / across).toInt().coerceIn(0, source.width - 1),
                (top + (y + (j + 0.5f) / SAMPLES) * h / down).toInt().coerceIn(0, source.height - 1),
            )
            a += c ushr 24; r += c shr 16 and 0xFF; g += c shr 8 and 0xFF; b += c and 0xFF
        }
        val n = SAMPLES * SAMPLES
        out[y * across + x] = (a / n shl 24) or (r / n shl 16) or (g / n shl 8) or (b / n)
    }
    return Bitmap.createBitmap(out, across, down, Bitmap.Config.ARGB_8888)
}

private const val SAMPLES = 6

/** Keeps the squares of finished blurs, which are costly to work out for every frame. */
internal class BlurStore(val source: Bitmap) {
    private val made = HashMap<List<Offset>, Bitmap?>()
    fun of(mark: Mark, area: RectF, keep: Boolean): Bitmap? = if (keep) made.getOrPut(mark.points) { squares(source, area) } else squares(source, area)
}

/** Draws [marks] on a picture [width] by [height] large. The screen and the saved photo both come from here. */
internal fun drawMarks(canvas: Canvas, marks: List<Mark>, width: Float, height: Float, blurs: BlurStore, recolour: ColorFilter?, unfinished: Mark? = null) {
    val long = maxOf(width, height)
    // Blurs lie under everything else, or they would seem to wipe out what is drawn on them.
    for (mark in (marks + listOfNotNull(unfinished)).sortedBy { it.kind != MarkKind.BLUR }) {
        val at = mark.points.map { Offset(it.x * width, it.y * height) }
        val first = at.first()
        val last = at.last()
        val area = RectF(minOf(first.x, last.x), minOf(first.y, last.y), maxOf(first.x, last.x), maxOf(first.y, last.y))
        val thick = mark.size * long
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mark.colour
            style = Paint.Style.STROKE
            strokeWidth = thick
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        when (mark.kind) {
            MarkKind.PEN, MarkKind.MARKER -> {
                if (mark.kind == MarkKind.MARKER) paint.alpha = 110
                val path = Path().apply {
                    moveTo(first.x, first.y)
                    // Curves through the middles between points, so quick strokes have no corners.
                    for (i in 1 until at.size) quadTo(at[i - 1].x, at[i - 1].y, (at[i - 1].x + at[i].x) / 2, (at[i - 1].y + at[i].y) / 2)
                    lineTo(last.x + if (at.size == 1) 0.01f else 0f, last.y)
                }
                canvas.drawPath(path, paint)
            }
            MarkKind.ARROW -> {
                val angle = atan2(last.y - first.y, last.x - first.x)
                val head = minOf(thick * 3 + long * 0.015f, hypot(last.x - first.x, last.y - first.y) * 0.6f)
                canvas.drawPath(Path().apply {
                    moveTo(first.x, first.y); lineTo(last.x, last.y)
                    for (side in listOf(-0.5f, 0.5f)) { moveTo(last.x, last.y); lineTo(last.x - head * cos(angle + side), last.y - head * sin(angle + side)) }
                }, paint)
            }
            MarkKind.BOX -> canvas.drawRect(area, paint)
            MarkKind.COVER -> canvas.drawRect(area, paint.apply { style = Paint.Style.FILL })
            MarkKind.BLUR -> if (area.width() >= 1f && area.height() >= 1f) {
                val s = blurs.source
                val onSource = RectF(area.left * s.width / width, area.top * s.height / height, area.right * s.width / width, area.bottom * s.height / height)
                blurs.of(mark, onSource, keep = mark !== unfinished)?.let { canvas.drawBitmap(it, null, area, Paint().apply { isFilterBitmap = false; colorFilter = recolour }) }
            }
            MarkKind.TEXT -> {
                paint.style = Paint.Style.FILL
                paint.textSize = thick
                paint.textAlign = Paint.Align.CENTER
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                // A soft edge of the opposite lightness keeps words readable on any photo.
                val dark = (mark.colour shr 16 and 0xFF) * 3 + (mark.colour shr 8 and 0xFF) * 6 + (mark.colour and 0xFF) < 1000
                paint.setShadowLayer(thick * 0.12f, 0f, 0f, if (dark) 0xCCFFFFFF.toInt() else 0xCC000000.toInt())
                val lines = mark.text.trim().lines()
                canvas.save()
                canvas.rotate(90f * mark.turns, first.x, first.y)
                val middle = (paint.ascent() + paint.descent()) / 2
                lines.forEachIndexed { i, line -> canvas.drawText(line, first.x, first.y - middle + (i - (lines.size - 1) / 2f) * thick * 1.2f, paint) }
                canvas.restore()
            }
        }
    }
}

private val INKS = listOf(
    "Red" to 0xFFE53935, "Orange" to 0xFFFB8C00, "Yellow" to 0xFFFDD835, "Green" to 0xFF43A047,
    "Blue" to 0xFF1E88E5, "Purple" to 0xFF8E24AA, "White" to 0xFFFFFFFF, "Black" to 0xFF000000,
)

/** What the next mark will be made with. */
internal data class Pencil(val kind: MarkKind = MarkKind.PEN, val colour: Int = INKS[0].second.toInt(), val dial: Float = 0.3f)

/** Shows the marks and, with a [pencil], takes new ones from the finger. */
@Composable
internal fun DrawLayer(marks: List<Mark>, crop: Rect, blurs: BlurStore, recolour: ColorFilter?, pencil: Pencil?, onChange: (List<Mark>) -> Unit) {
    val now by rememberUpdatedState(marks)
    val change by rememberUpdatedState(onChange)
    val held by rememberUpdatedState(pencil)
    var draft by remember { mutableStateOf<Mark?>(null) }
    /** The place for new words, or the number of the words to change. */
    var asking by remember { mutableStateOf<Pair<Offset, Int?>?>(null) }
    val touch = if (pencil == null) Modifier else Modifier.pointerInput(Unit) {
        fun share(p: Offset) = Offset((p.x / size.width).coerceIn(0f, 1f), (p.y / size.height).coerceIn(0f, 1f))
        awaitEachGesture {
            val down = awaitFirstDown()
            down.consume()
            val tool = held ?: return@awaitEachGesture
            val start = share(down.position)
            val words = if (tool.kind != MarkKind.TEXT) null else now.indices.filter { now[it].kind == MarkKind.TEXT }
                .minByOrNull { (now[it].points[0] - start).getDistance() }?.takeIf { (now[it].points[0] - start).getDistance() < 0.12f }
            val from = words?.let { now[it].points[0] }
            var moved = false
            if (tool.kind != MarkKind.TEXT) draft = Mark(tool.kind, if (tool.kind == MarkKind.PEN || tool.kind == MarkKind.MARKER) listOf(start) else listOf(start, start), tool.colour, markSize(tool.kind, tool.dial))
            try {
                while (true) {
                    val touch = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    if (!touch.pressed) { touch.consume(); break }
                    touch.consume()
                    if ((touch.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
                    val at = share(touch.position)
                    val d = draft
                    if (d != null) {
                        draft = if (d.kind == MarkKind.PEN || d.kind == MarkKind.MARKER) { if ((at - d.points.last()).getDistance() > 0.002f) d.copy(points = d.points + at) else d } else d.copy(points = listOf(d.points[0], at))
                    } else if (words != null && from != null && moved && words in now.indices) {
                        change(now.toMutableList().also { it[words] = it[words].copy(points = listOf(share(Offset((from.x + at.x - start.x) * size.width, (from.y + at.y - start.y) * size.height)))) })
                    }
                }
                draft?.let { if (it.meant) change(now + it) }
                if (tool.kind == MarkKind.TEXT && !moved) asking = start to words
            } finally {
                draft = null
            }
        }
    }
    Box(
        Modifier.fillMaxSize().clipToBounds().then(touch).drawBehind {
            drawIntoCanvas { drawMarks(it.nativeCanvas, marks, size.width, size.height, blurs, recolour, draft) }
            // What the crop leaves out is dimmed here; its frame is on the other page.
            if (pencil != null && crop != Rect(0f, 0f, 1f, 1f)) {
                val shade = Color.Black.copy(alpha = 0.55f)
                val r = Rect(crop.left * size.width, crop.top * size.height, crop.right * size.width, crop.bottom * size.height)
                drawRect(shade, Offset.Zero, Size(size.width, r.top))
                drawRect(shade, Offset(0f, r.bottom), Size(size.width, size.height - r.bottom))
                drawRect(shade, Offset(0f, r.top), Size(r.left, r.height))
                drawRect(shade, Offset(r.right, r.top), Size(size.width - r.right, r.height))
            }
        },
    )
    asking?.let { (place, number) ->
        val old = number?.let { marks.getOrNull(it) }
        var words by remember(place) { mutableStateOf(old?.text.orEmpty()) }
        MovingDialog(
            onDismissRequest = { asking = null },
            title = { Text(if (old == null) "Add text" else "Change text") },
            text = { OutlinedTextField(words, { words = it }, label = { Text("Text") }, maxLines = 4, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                TextButton(enabled = words.isNotBlank(), onClick = {
                    val p = pencil ?: Pencil(MarkKind.TEXT)
                    change(if (old != null) marks.map { if (it === old) it.copy(text = words) else it } else marks + Mark(MarkKind.TEXT, listOf(place), p.colour, markSize(MarkKind.TEXT, p.dial), words))
                    asking = null
                }) { Text(if (old == null) "Add" else "Change") }
            },
            dismissButton = {
                if (old != null) TextButton(onClick = { change(marks.filter { it !== old }); asking = null }) { Text("Remove") }
                else TextButton(onClick = { asking = null }) { Text("Cancel") }
            },
        )
    }
}

/** Tools, colours and size for drawing, with undo and redo. */
@Composable
internal fun DrawControls(pencil: Pencil, onPencil: (Pencil) -> Unit, canUndo: Boolean, canRedo: Boolean, onUndo: () -> Unit, onRedo: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (kind in MarkKind.entries) ChoiceChip(
                selected = pencil.kind == kind, onClick = { onPencil(pencil.copy(kind = kind)) }, label = { Text(kind.label) },
                colors = FilterChipDefaults.filterChipColors(labelColor = Color.White),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                for ((name, ink) in INKS) {
                    val chosen = pencil.colour == ink.toInt()
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).clickable(enabled = pencil.kind != MarkKind.BLUR) { onPencil(pencil.copy(colour = ink.toInt())) }
                            .semantics { contentDescription = name; selected = chosen },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier.size(if (chosen) 32.dp else 24.dp).background(Color(ink).copy(alpha = if (pencil.kind == MarkKind.BLUR) 0.3f else 1f), CircleShape)
                                .border(if (chosen) 3.dp else 1.dp, if (chosen) Color.White else Color.White.copy(alpha = 0.5f), CircleShape),
                        )
                    }
                }
            }
            IconButton(enabled = canUndo, onClick = onUndo) { Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo", tint = Color.White.copy(alpha = if (canUndo) 1f else 0.35f)) }
            IconButton(enabled = canRedo, onClick = onRedo) { Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo", tint = Color.White.copy(alpha = if (canRedo) 1f else 0.35f)) }
        }
        // Stays in its place for every tool, or the photo would jump as the tool changes.
        val sized = pencil.kind != MarkKind.BLUR && pencil.kind != MarkKind.COVER
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Size", color = Color.White.copy(alpha = if (sized) 1f else 0.35f), style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(80.dp).unspoken())
            Slider(pencil.dial, { onPencil(pencil.copy(dial = it)) }, enabled = sized, modifier = Modifier.weight(1f).slides("Size"))
        }
        Text(
            when (pencil.kind) {
                MarkKind.TEXT -> "Tap the photo to add text. Drag text to move it, tap it to change it."
                MarkKind.BLUR -> "Drag over what should be blurred. For passwords and numbers, Cover is safer."
                MarkKind.COVER -> "Drag over what should be hidden completely."
                else -> "Draw with one finger."
            },
            color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 12.dp),
        )
    }
}

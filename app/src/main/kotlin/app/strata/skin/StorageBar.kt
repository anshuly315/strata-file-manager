package app.strata.skin

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * How full something is, drawn the way the skin draws its bars ([ProgressBars]): the phone, a cloud, a job under way.
 * [parts] are the filled pieces from the left, each a share of the whole (0..1) and its colour. [grow] (0..1) fills the bar
 * as it appears. A wave is one line, so it takes [wave] and doesn't tell the pieces apart. [fill] is laid over a solid bar of
 * one piece, for a skin with gradients.
 */
@Composable
fun StorageBar(
    parts: List<Pair<Float, Color>>, track: Color, wave: Color, modifier: Modifier = Modifier,
    height: Dp = 12.dp, grow: () -> Float = { 1f }, fill: Brush? = null, style: ProgressBars = LocalSkin.current.skin.progressBars,
) {
    val square = sharpCorners(LocalSkin.current.skin.shape.button)
    Canvas(modifier.fillMaxWidth().height(height)) {
        val g = grow().coerceIn(0f, 1f)
        when (style) {
            ProgressBars.SOLID -> solid(parts, track, g, fill)
            ProgressBars.BLOCKS -> blocks(parts, track, g, if (square) 0f else 2.dp.toPx())
            ProgressBars.WAVY -> wave(parts.sumOf { it.first.toDouble() }.toFloat().coerceIn(0f, 1f) * g, track, wave)
        }
    }
}

private fun DrawScope.solid(parts: List<Pair<Float, Color>>, track: Color, grow: Float, fill: Brush?) {
    val round = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, size.width, size.height, CornerRadius(size.height / 2))) }
    clipPath(round) {
        drawRect(track)
        var x = 0f
        for ((share, colour) in parts) {
            val width = size.width * share * grow
            drawRect(fill ?: SolidColor(colour), topLeft = Offset(x, 0f), size = Size(width, size.height))
            x += width
        }
    }
}

private fun DrawScope.blocks(parts: List<Pair<Float, Color>>, track: Color, grow: Float, corner: Float) {
    val gap = 3.dp.toPx()
    val count = (size.width / 13.dp.toPx()).roundToInt().coerceAtLeast(5)
    val width = (size.width - gap * (count - 1)) / count
    val filled = blockParts(count, parts.map { it.first })
    // The blocks light up one after the other while the bar fills.
    val lit = (filled.size * grow).roundToInt()
    for (i in 0 until count) {
        val colour = if (i < lit) parts[filled[i]].second else track
        drawRoundRect(colour, Offset(i * (width + gap), 0f), Size(width, size.height), CornerRadius(corner))
    }
}

private fun DrawScope.wave(share: Float, track: Color, colour: Color) {
    val line = (size.height / 3).coerceAtMost(4.dp.toPx())
    val mid = size.height / 2
    val end = line / 2 + (size.width - line) * share
    val rest = if (share > 0f) end + line * 2 else line / 2
    if (rest < size.width - line / 2) drawLine(track, Offset(rest, mid), Offset(size.width - line / 2, mid), line, StrokeCap.Round)
    if (share <= 0f) return
    val high = (size.height - line) / 2
    val long = 32.dp.toPx()
    val path = Path().apply {
        moveTo(line / 2, mid)
        var x = line / 2
        while (x < end) {
            x = (x + 2f).coerceAtMost(end)
            lineTo(x, mid - high * sin((x - line / 2) / long * 2 * PI).toFloat())
        }
    }
    drawPath(path, colour, style = Stroke(line, cap = StrokeCap.Round))
}

/**
 * Which part each filled block shows, of [count] blocks: the one that lies under the block's middle. Something in use always
 * fills a block, and a block stays empty while there is any room worth showing.
 */
internal fun blockParts(count: Int, shares: List<Float>): List<Int> {
    val used = shares.sum().coerceIn(0f, 1f)
    if (used <= 0f || count <= 0) return emptyList()
    var filled = (used * count).roundToInt().coerceIn(1, count)
    if (filled == count && used < 0.995f && count > 1) filled = count - 1
    return List(filled) { i ->
        // Spread over what is filled, so rounding the end never drops the last part.
        val at = (i + 0.5f) / filled * used
        var sum = 0f
        shares.indices.firstOrNull { k -> sum += shares[k]; at < sum } ?: shares.indices.last { shares[it] > 0f }
    }
}

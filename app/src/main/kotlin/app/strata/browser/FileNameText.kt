package app.strata.browser

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints

/*
 * A file's name the way a file manager should show it.
 *
 * Breaks: a name with no spaces ("OwnerManual_2026.pdf") would otherwise wrap wherever the line
 * runs out ("OwnerMa / nual"). An invisible break is offered after _ - . and between a small
 * letter and a capital, so it wraps at those instead.
 *
 * Too long: the end of a name is what tells files apart ("Report part 1.pdf", "Report part 2.pdf"),
 * so the middle is cut, not the end: "Autobiography…part 2.pdf".
 */

private const val SOFT_BREAK = '​'
private const val CUT = "…"

/** The name with invisible places to wrap added after separators and at camelCase humps. */
internal fun breakableName(name: String): String {
    if (name.length < 6) return name
    val out = StringBuilder(name.length + 8)
    for (i in name.indices) {
        val c = name[i]
        out.append(c)
        val next = name.getOrNull(i + 1) ?: continue
        val separator = c == '_' || c == '-' || c == '.' || c == '+' || c == ','
        val hump = c.isLowerCase() && next.isUpperCase()
        if ((separator || hump) && next != ' ') out.append(SOFT_BREAK)
    }
    return out.toString()
}

/**
 * How much of the end to keep when the middle is cut, longest first: the extension with a few
 * characters before it, then fewer, then the extension alone, so the start never disappears.
 */
private fun tailLengths(name: String): List<Int> {
    val dot = name.lastIndexOf('.')
    val ext = if (dot > 0 && name.length - dot <= 8) name.length - dot else 0
    return listOf(ext + 6, ext + 3, ext).map { it.coerceAtMost(name.length / 2) }.distinct()
}

/** At least this many characters of the start should show, or a shorter end is tried. */
private const val MIN_HEAD = 4

@Composable
internal fun FileNameText(
    name: String,
    style: TextStyle,
    color: Color,
    maxLines: Int,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight? = null,
    textAlign: TextAlign? = null,
    minLines: Int = 1,
) {
    val measurer = rememberTextMeasurer(cacheSize = 32)
    // The text size chosen in View options applies to every file name.
    val scale = ViewTuning.textScale
    @Suppress("NAME_SHADOWING")
    val style = remember(style, scale) { if (scale == 1f) style else style.copy(fontSize = style.fontSize * scale, lineHeight = style.lineHeight * scale) }
    BoxWithConstraints(modifier) {
        val width = constraints.maxWidth
        // A word wider than the whole line ("Documents" in a narrow grid cell) would be split inside
        // the word ("Document / s"). The text is made a little smaller first, down to 72%, so it fits whole.
        val sized = remember(name, width, style, fontWeight) {
            if (width == Constraints.Infinity || width <= 0) return@remember style
            val look = style.copy(fontWeight = fontWeight ?: style.fontWeight)
            val widest = breakableName(name).split(' ', SOFT_BREAK).filter { it.isNotEmpty() }
                .maxOfOrNull { measurer.measure(it, look, maxLines = 1).size.width } ?: 0
            if (widest <= width) style else {
                val step = listOf(0.92f, 0.85f, 0.78f, 0.72f).firstOrNull { widest * it <= width } ?: 0.72f
                style.copy(fontSize = style.fontSize * step, lineHeight = style.lineHeight * step)
            }
        }
        val shown = remember(name, width, sized, fontWeight, maxLines) {
            if (width == Constraints.Infinity || width <= 0) return@remember breakableName(name)
            val look = sized.copy(fontWeight = fontWeight ?: sized.fontWeight)
            fun fits(text: String) = !measurer.measure(
                text, look, maxLines = maxLines, constraints = Constraints(maxWidth = width),
            ).hasVisualOverflow
            val whole = breakableName(name)
            if (fits(whole)) return@remember whole
            var best = ""
            var bestHead = -1
            for (tailLength in tailLengths(name)) {
                val tail = name.takeLast(tailLength)
                val head = name.dropLast(tail.length)
                fun cut(n: Int) = breakableName(head.take(n).trimEnd()) + CUT + SOFT_BREAK + breakableName(tail)
                // The longest start that still fits with the cut and the end after it.
                var low = 0
                var high = head.length
                while (low < high) {
                    val mid = (low + high + 1) / 2
                    if (fits(cut(mid))) low = mid else high = mid - 1
                }
                if (low > bestHead) {
                    best = cut(low)
                    bestHead = low
                }
                if (low >= MIN_HEAD) break
            }
            best
        }
        Text(
            shown,
            style = sized,
            color = color,
            fontWeight = fontWeight,
            maxLines = maxLines,
            minLines = minLines,
            textAlign = textAlign,
            modifier = if (textAlign != null) Modifier.fillMaxWidth() else Modifier,
            // Only reached if even the shortest cut doesn't fit, as in a very narrow cell.
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
    }
}

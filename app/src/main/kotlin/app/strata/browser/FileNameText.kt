package app.strata.browser

import android.util.LruCache
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection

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

/**
 * The most of 0..[most] for which [fits] says yes, taking it that less always fits when more does; 0 is not asked about.
 * Looks around [guess] first, since every question lays out a text and a good guess needs only two.
 */
internal fun longestFit(most: Int, guess: Int, fits: (Int) -> Boolean): Int {
    var low = 0
    var high = most
    var at = guess.coerceIn(0, most)
    var step = 1
    // Outwards from the guess with growing steps until the answer lies between two asked places, then halving.
    if (at == 0 || fits(at)) {
        low = at
        while (low < high) {
            at = (low + step).coerceAtMost(high)
            if (fits(at)) low = at else { high = at - 1; break }
            step *= 2
        }
    } else {
        high = at - 1
        while (low < high) {
            at = (high + 1 - step).coerceAtLeast(1)
            if (fits(at)) { low = at; break } else high = at - 1
            step *= 2
        }
    }
    while (low < high) {
        val mid = (low + high + 1) / 2
        if (fits(mid)) low = mid else high = mid - 1
    }
    return low
}

/** How a name is shown in a given room: the text with its breaks and cut, and how much smaller than usual it is set. */
private class Fitted(val text: String, val shrink: Float)

/**
 * Fits names set in one [look]. Laying out text is the dearest part of building a cell of the grid, and a fast scroll builds
 * hundreds a second, so what was found out is kept: whole answers, and the widths of the pieces names are made of, which
 * photos ("IMG_", "20261226_", ".jpg") share by the hundred.
 */
private class NameFitter(private val look: TextStyle, resolver: FontFamily.Resolver, density: Density, direction: LayoutDirection) {
    private val measurer = TextMeasurer(resolver, density, direction, cacheSize = 4)
    private val pieces = LruCache<String, Int>(1000)
    private val answers = LruCache<Triple<String, Int, Int>, Fitted>(1500)

    fun fit(name: String, width: Int, maxLines: Int): Fitted {
        val key = Triple(name, width, maxLines)
        return answers.get(key) ?: work(name, width, maxLines).also { answers.put(key, it) }
    }

    private fun widthOf(piece: String): Int = pieces.get(piece) ?: measurer.measure(piece, look, maxLines = 1).size.width.also { pieces.put(piece, it) }

    private fun work(name: String, width: Int, maxLines: Int): Fitted {
        val whole = breakableName(name)
        // A word wider than the whole line ("Documents" in a narrow grid cell) would be split inside
        // the word ("Document / s"). The text is made a little smaller first, down to 72%, so it fits whole.
        val widest = whole.split(' ', SOFT_BREAK).filter { it.isNotEmpty() }.maxOfOrNull(::widthOf) ?: 0
        val shrink = if (widest <= width) 1f else listOf(0.92f, 0.85f, 0.78f, 0.72f).firstOrNull { widest * it <= width } ?: 0.72f
        val sized = look.shrunk(shrink)
        fun lay(text: String) = measurer.measure(text, sized, maxLines = maxLines, constraints = Constraints(maxWidth = width))
        val all = lay(whole)
        if (!all.hasVisualOverflow) return Fitted(whole, shrink)
        // How many characters of the name found room before it was cut off, invisible breaks not counted.
        val seen = whole.substring(0, all.getLineEnd(all.lineCount - 1).coerceIn(0, whole.length)).count { it != SOFT_BREAK }
        var best = ""
        var bestHead = -1
        for (tailLength in tailLengths(name)) {
            val tail = name.takeLast(tailLength)
            val head = name.dropLast(tail.length)
            fun cut(n: Int) = breakableName(head.take(n).trimEnd()) + CUT + SOFT_BREAK + breakableName(tail)
            // The longest start that still fits with the cut and the end after it.
            val low = longestFit(head.length, seen - tail.length - 1) { !lay(cut(it)).hasVisualOverflow }
            if (low > bestHead) {
                best = cut(low)
                bestHead = low
            }
            if (low >= MIN_HEAD) break
        }
        return Fitted(best, shrink)
    }
}

private fun TextStyle.shrunk(by: Float) = if (by == 1f) this else copy(fontSize = fontSize * by, lineHeight = lineHeight * by)

/** One fitter for each look of text in use; a change of font, text size or display size makes new ones. Main thread only. */
private object NameFitters {
    private data class Key(val look: TextStyle, val resolver: FontFamily.Resolver, val density: Density, val direction: LayoutDirection)
    private val kept = LruCache<Key, NameFitter>(8)
    fun of(look: TextStyle, resolver: FontFamily.Resolver, density: Density, direction: LayoutDirection): NameFitter {
        val key = Key(look, resolver, Density(density.density, density.fontScale), direction)
        return kept.get(key) ?: NameFitter(look, resolver, density, direction).also { kept.put(key, it) }
    }
}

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
    /** The room for the name in pixels where the caller knows it, which saves asking the layout; else null. */
    width: Int? = null,
) {
    // The text size chosen in View options applies to every file name.
    val scale = ViewTuning.textScale
    val look = remember(style, scale, fontWeight) { style.shrunk(scale).let { if (fontWeight == null) it else it.copy(fontWeight = fontWeight) } }
    if (width != null) {
        NameIn(width, name, look, color, maxLines, minLines, textAlign, modifier)
    } else {
        BoxWithConstraints(modifier) {
            NameIn(constraints.maxWidth, name, look, color, maxLines, minLines, textAlign, Modifier)
        }
    }
}

@Composable
private fun NameIn(width: Int, name: String, look: TextStyle, color: Color, maxLines: Int, minLines: Int, textAlign: TextAlign?, modifier: Modifier) {
    val resolver = LocalFontFamilyResolver.current
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val fitted = remember(name, width, look, maxLines, resolver, density, direction) {
        if (width == Constraints.Infinity || width <= 0) Fitted(breakableName(name), 1f)
        else NameFitters.of(look, resolver, density, direction).fit(name, width, maxLines)
    }
    Text(
        fitted.text,
        style = look.shrunk(fitted.shrink),
        color = color,
        maxLines = maxLines,
        minLines = minLines,
        textAlign = textAlign,
        modifier = if (textAlign != null) modifier.fillMaxWidth() else modifier,
        // Only reached if even the shortest cut doesn't fit, as in a very narrow cell.
        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
    )
}

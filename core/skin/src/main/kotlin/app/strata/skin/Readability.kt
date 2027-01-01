package app.strata.skin

/**
 * Keeps text readable whatever a skin does: see-through cards over a gradient, glass bars, colours a
 * theme file sets for single parts. It works out every colour text can end up sitting on (its
 * "grounds") and moves a text colour toward black or white, keeping its hue, until it reads on all of them.
 */
object Readability {
    /** Ordinary text: names, details, titles (WCAG AA). */
    const val TEXT = 4.5
    /** Icons and other marks that aren't words. */
    const val MARK = 3.0
    /** What names, titles and running text get wherever black or white can reach it (WCAG AAA). */
    const val COMFORT = 7.0
    /** What sizes, dates and notes get where that can be reached: easy to read, yet quieter than the names. */
    const val QUIET = 5.5
    /** How much of the accent lies behind words on a tinted button or a picked row. */
    const val TINT = 0.18f

    /**
     * Every colour that text can sit on, for one mode of a skin. [bar] is the solid title bar, [glass] a bar of glass: the same
     * as [bar] unless the skin is a glass one. They are kept apart because the two can be as different as a dark blue bar and
     * clear glass over a white page, and no single colour reads on both.
     */
    data class Grounds(val page: List<Int>, val card: List<Int>, val bar: List<Int>, val glass: List<Int> = bar)

    fun grounds(skin: Skin, background: Int, card: Int, bar: Int, isDark: Boolean): Grounds {
        val back = skin.backdrop
        // The page: the plain background, or each colour of the gradient (the light one in light mode) faded toward it.
        val stops = if (back.kind == BackdropKind.GRADIENT) back.stops(isDark).mapNotNull { Colors.parse(it) } else emptyList()
        val page = (if (stops.isEmpty()) listOf(background) else gradientFade(skin, background, card, isDark).let { fade -> stops.map { Colors.mix(it, background, fade) } }).distinct()
        val cardOpacity = skin.surface.cardOpacity.coerceIn(0f, 1f)
        // See-through over the page, and solid in the side panel, dialogs and menus.
        val cards = (page.map { Colors.mix(it, card, cardOpacity) } + (card or BLACK)).distinct()
        // A glass skin has the solid bar too: on Home and most other screens, on older phones and while saving power.
        val bars = page.map { Colors.mix(it, bar, skin.surface.barOpacity.coerceIn(0f, 1f)) }.distinct()
        val glass = if (skin.style == SkinStyle.GLASS) throughGlass(page + cards, skin.glass, isDark).distinct() else bars
        return Grounds(page, cards, bars, glass)
    }

    /** How strongly glass that lies over file names is frosted, at least: the skin's own frost, or enough for its words. */
    fun frostOverText(glass: Glass, isDark: Boolean): Float = maxOf(glass.frost, if (isDark) 0.45f else 0.35f)

    /**
     * What [behind] looks like through a glass bar, step by step as the app's Glass.kt draws it: colours made livelier, then
     * frosted with white (black when dark), then the shine, which is strongest along the top edge and faint behind the words.
     * The skin's trace of tint (6% at most) and the grain are left out.
     */
    fun throughGlass(behind: List<Int>, glass: Glass, isDark: Boolean): List<Int> {
        val scrim = if (isDark) BLACK else WHITE
        val frost = frostOverText(glass, isDark)
        return behind.map { Colors.mix(livelier(livelier(it, VIBRANCY, 0f), glass.saturation, BRIGHTER), scrim, frost) }
            .flatMap { listOf(it, Colors.mix(it, WHITE, glass.shine * 0.4f)) }
    }

    private const val VIBRANCY = 1.5f
    private const val BRIGHTER = 0.05f

    /** [colour] with its colours [strength] times as strong and [lift] (0 to 1) brighter. */
    private fun livelier(colour: Int, strength: Float, lift: Float): Int {
        val r = colour shr 16 and 0xFF
        val g = colour shr 8 and 0xFF
        val b = colour and 0xFF
        val grey = 0.213f * r + 0.715f * g + 0.072f * b
        fun out(v: Int) = (grey + (v - grey) * strength + lift * 255 + 0.5f).toInt().coerceIn(0, 255)
        return BLACK or (out(r) shl 16) or (out(g) shl 8) or out(b)
    }

    /**
     * How far the skin's gradient fades toward [background]: as far as the skin asks, or on to where white (black on a
     * light page) reads comfortably on it and on the see-through cards over it. No text colour can make up for a
     * gradient that is too bright behind the glass.
     */
    fun gradientFade(skin: Skin, background: Int, card: Int, isDark: Boolean): Float {
        val back = skin.backdrop
        val stops = back.stops(isDark).mapNotNull { Colors.parse(it) }
        if (back.kind != BackdropKind.GRADIENT || stops.isEmpty()) return back.dim
        val opacity = skin.surface.cardOpacity.coerceIn(0f, 1f)
        val best = Colors.onColor(background)
        fun reads(fade: Float): Boolean {
            val page = stops.map { Colors.mix(it, background, fade) }
            return weakest(best, page + page.map { Colors.mix(it, card, opacity) }) >= COMFORT + 0.1
        }
        if (reads(back.dim) || !reads(1f)) return back.dim
        var lo = back.dim
        var hi = 1f
        repeat(10) {
            val mid = (lo + hi) / 2
            if (reads(mid)) hi = mid else lo = mid
        }
        return hi
    }

    /** [colour] moved toward black or white, hue kept, until it reaches [target] on every ground. */
    fun fit(colour: Int, grounds: List<Int>, target: Double): Int {
        if (grounds.isEmpty() || weakest(colour, grounds) >= target) return colour
        val alpha = colour and 0xFF000000.toInt()
        val solid = colour or 0xFF000000.toInt()
        // Darker text gets darker and lighter text lighter, the way it already leans against its grounds;
        // only if that can't reach the target is the other way tried.
        val darker = grounds.count { Colors.luminance(solid) <= Colors.luminance(it) } * 2 >= grounds.size
        val ways = if (darker) listOf(BLACK, WHITE) else listOf(WHITE, BLACK)
        var best = solid
        for (toward in ways) {
            if (weakest(Colors.mix(solid, toward, 1f), grounds) < target) {
                if (weakest(Colors.mix(solid, toward, 1f), grounds) > weakest(best, grounds)) best = Colors.mix(solid, toward, 1f)
                continue
            }
            var lo = 0f
            var hi = 1f
            repeat(14) {
                val mid = (lo + hi) / 2
                if (weakest(Colors.mix(solid, toward, mid), grounds) >= target) hi = mid else lo = mid
            }
            return alpha or (Colors.mix(solid, toward, hi) and 0xFFFFFF)
        }
        return alpha or (best and 0xFFFFFF)
    }

    /**
     * Whether [colour] can be made out on every ground already and can reach [least] by growing darker or lighter, whichever way
     * it leans. White on a white page can't: it would only ever become a grey.
     */
    private fun canRead(colour: Int, grounds: List<Int>, least: Double): Boolean =
        weakest(colour, grounds) >= 2.0 && weakest(if (leansDark(colour, grounds)) BLACK else WHITE, grounds) >= least

    private fun leansDark(colour: Int, grounds: List<Int>): Boolean =
        grounds.count { Colors.luminance(colour) <= Colors.luminance(it) } * 2 >= grounds.size

    /**
     * [colour] made to read at [want] on every ground, or as near to it as black or white comes, but never below [least].
     * It keeps to the side it already leans to, so light text on a middling gradient grows lighter instead of turning
     * dark for the sake of a number.
     */
    fun settle(colour: Int, grounds: List<Int>, want: Double, least: Double): Int {
        if (grounds.isEmpty()) return colour
        val solid = colour or BLACK
        val darker = grounds.count { Colors.luminance(solid) <= Colors.luminance(it) } * 2 >= grounds.size
        val reach = weakest(if (darker) BLACK else WHITE, grounds) - 0.01
        return fit(colour, grounds, if (reach >= least) minOf(want, reach) else least)
    }

    /**
     * The accent, dark or light enough for words written in it on the page and on cards, and on its own tint too
     * unless that would wash the colour out of it: a skin's blue has to stay blue.
     */
    private fun accentFor(accent: Int, reading: List<Int>): Int {
        val plain = settle(accent, reading, TEXT + 0.02, MARK)
        var now = plain
        // The tint is the accent's own, so it moves along with it: a few rounds settle it.
        repeat(8) {
            val tints = reading.map { Colors.mix(it, now, TINT) }
            now = settle(now, reading + tints, TEXT + 0.02, MARK)
        }
        return if (colourful(now) >= colourful(plain) * 0.8) now else plain
    }

    /**
     * The far end of a banner that starts in [accent] and carries words in [ink]. Under light words it deepens freely;
     * under dark words only as far as they still read, since every step toward black takes the ground away from them.
     */
    fun bannerEnd(accent: Int, ink: Int, wanted: Float = 0.35f): Int {
        fun end(depth: Float) = Colors.mix(accent, BLACK, depth)
        if (Colors.luminance(ink) > Colors.luminance(accent)) return end(wanted)
        var lo = 0f
        var hi = wanted
        repeat(10) {
            val mid = (lo + hi) / 2
            if (Colors.contrast(ink, end(mid)) >= QUIET) lo = mid else hi = mid
        }
        return end(lo)
    }

    /**
     * The fill of a solid tile in [colour] and the symbol on it. The symbol is white where white can be made out. A colour
     * that is only a little too light for that deepens until it can, a strong one also from further off; a pale one keeps its
     * colour and takes a black symbol.
     */
    fun tile(colour: Int): Pair<Int, Int> {
        val solid = colour or BLACK
        val white = Colors.contrast(WHITE, solid)
        if (white >= MARK) return solid to WHITE
        val rgb = listOf(solid shr 16 and 0xFF, solid shr 8 and 0xFF, solid and 0xFF)
        val pale = (rgb.max() + rgb.min()) / 510f > 0.6f
        if (white < if (pale) 2.6 else 2.0) return solid to BLACK
        var depth = 0f
        while (Colors.contrast(WHITE, Colors.mix(solid, BLACK, depth)) < MARK) depth += 0.01f
        return Colors.mix(solid, BLACK, depth) to WHITE
    }

    /** [colour], hue kept, for a symbol drawn in it on every one of [grounds], each under a [wash] (0 to 1) of that colour. */
    fun symbol(colour: Int, grounds: List<Int>, wash: Float = 0f): Int =
        fit(colour or BLACK, grounds.map { Colors.mix(it, colour or BLACK, wash) }, MARK)

    /** How far a colour is from grey, 0 to 255. */
    private fun colourful(c: Int): Int {
        val rgb = listOf(c shr 16 and 0xFF, c shr 8 and 0xFF, c and 0xFF)
        return rgb.max() - rgb.min()
    }

    /**
     * [colour] for words on a picked row, whose ground is [tint] laid over each of [grounds] at [amount]. A strong
     * row colour may turn the words from light to dark or back: that is what makes them read on it.
     */
    fun onPicked(colour: Int, grounds: List<Int>, tint: Int, amount: Float): Int =
        fit(colour, grounds.map { Colors.mix(it, tint or BLACK, amount) }, TEXT)

    /**
     * How strongly (up to [wanted], 0 to 1) a drawing in [mark] may show behind [text] on every one of [grounds], so
     * that words crossing it still read.
     */
    fun calm(mark: Int, grounds: List<Int>, text: Int, wanted: Float, least: Double = TEXT): Float {
        fun reads(a: Float) = weakest(text, grounds.map { Colors.mix(it, mark or BLACK, a) }) >= least
        if (reads(wanted)) return wanted
        var lo = 0f
        var hi = wanted
        repeat(10) {
            val mid = (lo + hi) / 2
            if (reads(mid)) lo = mid else hi = mid
        }
        return lo
    }

    /**
     * The darkest and the lightest tone of a photo, given its [pixels] at thumbnail size. The last twentieth at either
     * end is left out: a street lamp or a black twig is no ground for words.
     */
    fun tones(pixels: IntArray): List<Int> {
        if (pixels.isEmpty()) return emptyList()
        val byLight = pixels.sortedBy { Colors.luminance(it) }
        val edge = byLight.size / 20
        return listOf(byLight[edge] or BLACK, byLight[byLight.size - 1 - edge] or BLACK).distinct()
    }

    /**
     * How far a photo with these [tones] must fade toward [background] so that [text] reads on it and [quiet] words
     * can still be made out: [chosen], or more where that isn't enough.
     */
    fun fade(tones: List<Int>, background: Int, text: Int, quiet: Int, chosen: Float): Float {
        fun reads(f: Float): Boolean {
            val grounds = tones.map { Colors.mix(it, background or BLACK, f) }
            return weakest(text, grounds) >= TEXT && weakest(quiet, grounds) >= MARK
        }
        if (tones.isEmpty() || reads(chosen)) return chosen
        var lo = chosen
        var hi = 1f
        repeat(10) {
            val mid = (lo + hi) / 2
            if (reads(mid)) hi = mid else lo = mid
        }
        return hi
    }

    private const val BLACK = 0xFF000000.toInt()
    private const val WHITE = 0xFFFFFFFF.toInt()

    /** A screen's colours as plain ARGB numbers, before and after [repair]. */
    data class Set(
        val background: Int, val card: Int, val bar: Int,
        val text: Int, val textSecondary: Int, val accent: Int, val onAccent: Int,
        val parts: Map<Part, Int>,
        /** Words that say something is wrong; null when the caller has no use for them. */
        val error: Int? = null,
        /** What stands out on the title bar itself, and quieter words there: worked out by [repair]. */
        val barMark: Int? = null,
        val barQuiet: Int? = null,
    )

    /**
     * The same colours with every one that text or a mark is drawn in made readable where it sits.
     * Surfaces are never changed, only what is drawn on them. [onGlass]: for what a glass skin draws on its glass, rather
     * than on its solid bars.
     */
    fun repair(skin: Skin, c: Set, isDark: Boolean, onGlass: Boolean = false): Set {
        val g = grounds(skin, c.background, c.card, c.bar, isDark).let { if (onGlass) it.copy(bar = it.glass) else it }
        val reading = g.page + g.card
        val parts = HashMap(c.parts)
        // A see-through colour is judged as it looks over the first ground, then made solid.
        fun solid(colour: Int, on: List<Int>): Int {
            val alpha = (colour ushr 24) / 255f
            return if (alpha >= 0.99f || on.isEmpty()) colour or 0xFF000000.toInt() else Colors.mix(on.first(), colour or 0xFF000000.toInt(), alpha)
        }
        fun part(key: Part, on: List<Int>, target: Double, least: Double = target) {
            parts[key]?.let { parts[key] = settle(solid(it, on), on, target, least) }
        }
        val textGrounds = reading + listOfNotNull(parts[Part.DIALOG], parts[Part.MENU]).filter { (it ushr 24) > 0x99 }
        part(Part.FILE_NAME, reading, COMFORT, TEXT)
        part(Part.FILE_DETAILS, reading, QUIET, TEXT)
        // On glass the path has a strip of its own; without it the path lies on the page.
        val pathGrounds = if (onGlass) g.bar else reading
        if (onGlass) {
            parts.putIfAbsent(Part.PATH_TEXT, c.textSecondary)
            parts.putIfAbsent(Part.PATH_CURRENT, c.accent)
        }
        part(Part.PATH_TEXT, pathGrounds, QUIET, TEXT)
        part(Part.PATH_CURRENT, pathGrounds, TEXT)
        val ownTabs = parts[Part.TAB_BAR]?.takeIf { (it ushr 24) > 0x99 }
        if (skin.style == SkinStyle.GLASS) {
            // The skin gives its bars one set of colours, made for either the solid bar or the glass. Where they vanish on the
            // other, the page's own text, background and accent serve, rather than a grey that only just reads.
            fun first(least: Double, vararg from: Int?): Int? = from.firstOrNull { it != null && canRead(solid(it, g.bar), g.bar, least) }
            val own = parts[Part.BAR_TEXT] ?: c.text
            val title = first(TEXT, own, c.text, c.background) ?: own
            parts[Part.BAR_TEXT] = title
            // The buttons go with the title beside them: never white ones next to a black title.
            parts[Part.BAR_ICONS] = (if (title == own) first(MARK, parts[Part.BAR_ICONS]) else null) ?: title
            parts[Part.SEARCH_TEXT] = first(TEXT, parts[Part.SEARCH_TEXT]) ?: title
            if (ownTabs == null) {
                parts[Part.TAB_SELECTED] = first(TEXT, parts[Part.TAB_SELECTED]) ?: title
                parts[Part.TAB_TEXT] = first(MARK, parts[Part.TAB_TEXT], c.textSecondary) ?: title
                parts[Part.TAB_MARKER] = first(MARK, parts[Part.TAB_MARKER], c.accent) ?: title
            }
        }
        // The title bar always gets its own text colour, so plain text never has to suit the bar too.
        parts[Part.BAR_TEXT] = settle(solid(parts[Part.BAR_TEXT] ?: c.text, g.bar), g.bar, COMFORT, TEXT)
        parts[Part.BAR_ICONS] = fit(solid(parts[Part.BAR_ICONS] ?: parts.getValue(Part.BAR_TEXT), g.bar), g.bar, MARK)
        part(Part.SEARCH_TEXT, g.bar, TEXT)
        val tabGround = ownTabs?.let { listOf(it or 0xFF000000.toInt()) } ?: g.bar
        part(Part.TAB_TEXT, tabGround, TEXT)
        part(Part.TAB_SELECTED, tabGround, TEXT)
        // Also the colour of buttons made of words on the bar ("Import").
        part(Part.TAB_MARKER, tabGround, TEXT, MARK)
        parts[Part.SNACKBAR]?.let { part(Part.SNACKBAR_TEXT, listOf(it or 0xFF000000.toInt()), TEXT) }
        parts[Part.BUTTON]?.let { part(Part.BUTTON_CONTENT, listOf(it or 0xFF000000.toInt()), MARK) }
        // Also written in dialogs and menus ("Cancel"), which may have a ground of their own.
        val accent = accentFor(c.accent, textGrounds)
        // Where the tab strip has a colour of its own, the tab colours are made for that strip and may vanish on the bar
        // (the Soft skins at night), so what sits on the bar itself starts from the bar's own.
        val ownStrip = Part.TAB_BAR in parts
        val barText = parts.getValue(Part.BAR_TEXT)
        val mark = if (ownStrip) parts.getValue(Part.BAR_ICONS) else parts[Part.TAB_MARKER] ?: accent
        val quiet = if (ownStrip) Colors.mix(g.bar.first(), barText, 0.8f) else parts[Part.TAB_TEXT] ?: c.textSecondary
        return c.copy(
            text = settle(c.text, textGrounds, COMFORT, TEXT),
            textSecondary = settle(c.textSecondary, textGrounds, QUIET, TEXT),
            accent = accent,
            onAccent = fit(c.onAccent, listOf(accent), TEXT),
            parts = parts,
            error = c.error?.let { settle(it, textGrounds, TEXT, MARK) },
            barMark = settle(mark, g.bar, TEXT, TEXT),
            barQuiet = settle(quiet, g.bar, TEXT, TEXT),
        )
    }

    /** [p] with the text colours the app will really draw, for pictures of the skin. */
    fun shown(skin: Skin, p: Palette, isDark: Boolean): Palette {
        fun c(s: String) = Colors.parse(s) ?: 0
        val s = repair(
            skin,
            Set(
                c(p.background), c(p.card), c(p.bar), c(p.text), c(p.textSecondary), c(p.accent), c(p.onAccent),
                p.parts.mapValues { c(it.value) }, c(p.error),
            ),
            isDark,
        )
        return p.copy(
            text = Colors.toHex(s.text), textSecondary = Colors.toHex(s.textSecondary),
            accent = Colors.toHex(s.accent), onAccent = Colors.toHex(s.onAccent), error = Colors.toHex(s.error ?: c(p.error)),
            parts = p.parts.mapValues { (part, was) -> s.parts[part]?.let { Colors.toHex(it) } ?: was },
        )
    }

    /** The weakest contrast of [colour] across [grounds]. */
    fun weakest(colour: Int, grounds: List<Int>): Double = grounds.minOfOrNull { Colors.contrast(colour, it) } ?: 21.0

    /**
     * What reads poorly in one mode of a skin as it is drawn, before any repair: each item says what,
     * how strong it is and what it needs. [onGlass] as in [repair].
     */
    fun issues(skin: Skin, p: Palette, isDark: Boolean, onGlass: Boolean = false): List<ContrastIssue> {
        fun c(s: String) = Colors.parse(s) ?: 0
        val parts = p.parts.mapValues { c(it.value) }
        val accentBar = skin.bars.accentTitle && skin.style != SkinStyle.GLASS
        val g = grounds(skin, c(p.background), c(p.card), if (accentBar) c(p.accent) else c(p.bar), isDark)
            .let { if (onGlass) it.copy(bar = it.glass) else it }
        val reading = g.page + g.card
        val path = if (onGlass) g.bar else reading
        val checks = buildList {
            add(Triple("Text", c(p.text), reading) to TEXT)
            add(Triple("Secondary text", c(p.textSecondary), reading) to TEXT)
            add(Triple("Accent", c(p.accent), reading) to MARK)
            val title = parts[Part.BAR_TEXT] ?: if (accentBar) c(p.onAccent) else c(p.text)
            add(Triple("Title on bar", title, g.bar) to TEXT)
            add(Triple("Bar buttons", parts[Part.BAR_ICONS] ?: title, g.bar) to MARK)
            parts[Part.FILE_NAME]?.let { add(Triple("File names", it, reading) to TEXT) }
            parts[Part.FILE_DETAILS]?.let { add(Triple("Size and date", it, reading) to TEXT) }
            parts[Part.PATH_TEXT]?.let { add(Triple("Path", it, path) to TEXT) }
            parts[Part.PATH_CURRENT]?.let { add(Triple("Current folder in the path", it, path) to TEXT) }
            parts[Part.DIALOG]?.let { add(Triple("Text in dialogs", c(p.text), listOf(it)) to TEXT) }
            parts[Part.MENU]?.let { add(Triple("Text in menus", c(p.text), listOf(it)) to TEXT) }
            parts[Part.SNACKBAR]?.let { s -> parts[Part.SNACKBAR_TEXT]?.let { add(Triple("Message text", it, listOf(s)) to TEXT) } }
            parts[Part.BUTTON]?.let { b -> parts[Part.BUTTON_CONTENT]?.let { add(Triple("Round button's label", it, listOf(b)) to MARK) } }
            parts[Part.TAB_BAR]?.takeIf { (it ushr 24) > 0x99 }?.let { t ->
                parts[Part.TAB_TEXT]?.let { add(Triple("Tab names", it, listOf(t)) to TEXT) }
                parts[Part.TAB_SELECTED]?.let { add(Triple("Open tab's name", it, listOf(t)) to TEXT) }
            }
        }
        return checks.mapNotNull { (t, need) ->
            val ratio = weakest(t.second, t.third)
            if (ratio < need) ContrastIssue(t.first, ratio, need) else null
        }
    }
}

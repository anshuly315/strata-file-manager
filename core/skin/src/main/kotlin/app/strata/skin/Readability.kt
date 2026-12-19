package app.strata.skin

/**
 * Keeps text readable whatever a skin does: see-through cards over a gradient, glass bars, colours a
 * theme file sets for single parts. It works out every colour text can end up sitting on (its
 * "grounds") and moves a text colour toward black or white, keeping its hue, until it reads on all of them.
 */
object Readability {
    /** Ordinary text: names, details, titles (WCAG AA). */
    const val TEXT = 4.5
    /** Icons and the accent used for marks and links. */
    const val MARK = 3.0

    /** Every colour that text can sit on, for one mode of a skin. */
    data class Grounds(val page: List<Int>, val card: List<Int>, val bar: List<Int>)

    fun grounds(skin: Skin, background: Int, card: Int, bar: Int, isDark: Boolean): Grounds {
        val back = skin.backdrop
        // The page: the plain background, or each colour of the gradient faded toward it.
        // The page: the plain background, or each colour of the gradient faded toward it, which then covers it.
        val stops = if (back.kind == BackdropKind.GRADIENT) back.colors.mapNotNull { Colors.parse(it) } else emptyList()
        val page = (if (stops.isEmpty()) listOf(background) else stops.map { Colors.mix(it, background, back.dim) }).distinct()
        val cardOpacity = skin.surface.cardOpacity.coerceIn(0f, 1f)
        val cards = page.map { Colors.mix(it, card, cardOpacity) }.distinct()
        val bars = if (skin.style == SkinStyle.GLASS) {
            // Glass over text is frosted with white (black when dark) at least this much.
            val scrim = if (isDark) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
            val frost = maxOf(skin.glass.frost, if (isDark) 0.45f else 0.35f)
            (page + cards).map { Colors.mix(it, scrim, frost) }.distinct()
        } else {
            val barOpacity = skin.surface.barOpacity.coerceIn(0f, 1f)
            page.map { Colors.mix(it, bar, barOpacity) }.distinct()
        }
        return Grounds(page, cards, bars)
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

    private const val BLACK = 0xFF000000.toInt()
    private const val WHITE = 0xFFFFFFFF.toInt()

    /** A screen's colours as plain ARGB numbers, before and after [repair]. */
    data class Set(
        val background: Int, val card: Int, val bar: Int,
        val text: Int, val textSecondary: Int, val accent: Int, val onAccent: Int,
        val parts: Map<Part, Int>,
    )

    /**
     * The same colours with every one that text or a mark is drawn in made readable where it sits.
     * Surfaces are never changed, only what is drawn on them.
     */
    fun repair(skin: Skin, c: Set, isDark: Boolean): Set {
        val g = grounds(skin, c.background, c.card, c.bar, isDark)
        val reading = g.page + g.card
        val parts = HashMap(c.parts)
        // A see-through colour is judged as it looks over the first ground, then made solid.
        fun solid(colour: Int, on: List<Int>): Int {
            val alpha = (colour ushr 24) / 255f
            return if (alpha >= 0.99f || on.isEmpty()) colour or 0xFF000000.toInt() else Colors.mix(on.first(), colour or 0xFF000000.toInt(), alpha)
        }
        fun part(key: Part, on: List<Int>, target: Double) {
            parts[key]?.let { parts[key] = fit(solid(it, on), on, target) }
        }
        val textGrounds = reading + listOfNotNull(parts[Part.DIALOG], parts[Part.MENU]).filter { (it ushr 24) > 0x99 }
        part(Part.FILE_NAME, reading, TEXT)
        part(Part.FILE_DETAILS, reading, TEXT)
        part(Part.PATH_TEXT, reading, TEXT)
        part(Part.PATH_CURRENT, reading, TEXT)
        // The title bar always gets its own text colour, so plain text never has to suit the bar too.
        parts[Part.BAR_TEXT] = fit(solid(parts[Part.BAR_TEXT] ?: c.text, g.bar), g.bar, TEXT)
        parts[Part.BAR_ICONS] = fit(solid(parts[Part.BAR_ICONS] ?: parts.getValue(Part.BAR_TEXT), g.bar), g.bar, MARK)
        part(Part.SEARCH_TEXT, g.bar, TEXT)
        val tabGround = parts[Part.TAB_BAR]?.takeIf { (it ushr 24) > 0x99 }?.let { listOf(it or 0xFF000000.toInt()) } ?: g.bar
        part(Part.TAB_TEXT, tabGround, TEXT)
        part(Part.TAB_SELECTED, tabGround, TEXT)
        part(Part.TAB_MARKER, tabGround, MARK)
        parts[Part.SNACKBAR]?.let { part(Part.SNACKBAR_TEXT, listOf(it or 0xFF000000.toInt()), TEXT) }
        parts[Part.BUTTON]?.let { part(Part.BUTTON_CONTENT, listOf(it or 0xFF000000.toInt()), MARK) }
        val accent = fit(c.accent, reading, MARK)
        return c.copy(
            text = fit(c.text, textGrounds, TEXT),
            textSecondary = fit(c.textSecondary, textGrounds, TEXT),
            accent = accent,
            onAccent = fit(c.onAccent, listOf(accent), TEXT),
            parts = parts,
        )
    }

    /** The weakest contrast of [colour] across [grounds]. */
    fun weakest(colour: Int, grounds: List<Int>): Double = grounds.minOfOrNull { Colors.contrast(colour, it) } ?: 21.0

    /**
     * What reads poorly in one mode of a skin as it is drawn, before any repair: each item says what,
     * how strong it is and what it needs.
     */
    fun issues(skin: Skin, p: Palette, isDark: Boolean): List<ContrastIssue> {
        fun c(s: String) = Colors.parse(s) ?: 0
        val parts = p.parts.mapValues { c(it.value) }
        val accentBar = skin.bars.accentTitle && skin.style != SkinStyle.GLASS
        val g = grounds(skin, c(p.background), c(p.card), if (accentBar) c(p.accent) else c(p.bar), isDark)
        val reading = g.page + g.card
        val checks = buildList {
            add(Triple("Text", c(p.text), reading) to TEXT)
            add(Triple("Secondary text", c(p.textSecondary), reading) to TEXT)
            add(Triple("Accent", c(p.accent), reading) to MARK)
            val title = parts[Part.BAR_TEXT] ?: if (accentBar) c(p.onAccent) else c(p.text)
            add(Triple("Title on bar", title, g.bar) to TEXT)
            add(Triple("Bar buttons", parts[Part.BAR_ICONS] ?: title, g.bar) to MARK)
            parts[Part.FILE_NAME]?.let { add(Triple("File names", it, reading) to TEXT) }
            parts[Part.FILE_DETAILS]?.let { add(Triple("Size and date", it, reading) to TEXT) }
            parts[Part.PATH_TEXT]?.let { add(Triple("Path", it, reading) to TEXT) }
            parts[Part.PATH_CURRENT]?.let { add(Triple("Current folder in the path", it, reading) to TEXT) }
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

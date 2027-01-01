package app.strata.skin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ReadabilityTest {
    private fun c(s: String) = Colors.parse(s) ?: 0

    /** Every skin, light and dark, reads well once repaired, however it was drawn. */
    @Test fun everySkinReadsAfterRepair() {
        val bad = StringBuilder()
        for (skin in BuiltInSkins.all) {
            for ((mode, p) in listOf("light" to skin.light, "dark" to skin.dark)) {
                if (p == null) continue
                val dark = mode == "dark"
                val parts = HashMap(p.parts.mapValues { c(it.value) })
                // A glass skin is drawn twice over: on its solid bars and on its glass.
                for (onGlass in if (skin.style == SkinStyle.GLASS) listOf(false, true) else listOf(false)) {
                // As the app draws it: an accent title bar carries the accent's own text colour.
                val accentBar = skin.bars.accentTitle && skin.style != SkinStyle.GLASS
                if (accentBar) parts.putIfAbsent(Part.BAR_TEXT, c(p.onAccent))
                val fixed = Readability.repair(
                    skin,
                    Readability.Set(c(p.background), c(p.card), if (accentBar) c(p.accent) else c(p.bar), c(p.text), c(p.textSecondary), c(p.accent), c(p.onAccent), parts),
                    dark, onGlass,
                )
                val after = p.copy(
                    text = Colors.toHex(fixed.text), textSecondary = Colors.toHex(fixed.textSecondary),
                    accent = Colors.toHex(fixed.accent), onAccent = Colors.toHex(fixed.onAccent),
                    parts = fixed.parts.mapValues { Colors.toHex(it.value) },
                )
                val issues = Readability.issues(skin, after, dark, onGlass)
                if (issues.isNotEmpty()) bad.append("${skin.name} ($mode${if (onGlass) ", on glass" else ""}): " + issues.joinToString { "${it.what} %.2f".format(it.ratio) } + "\n")
                }
            }
        }
        if (bad.isNotEmpty()) fail(bad.toString())
    }

    /** Colours that already read well are left exactly as they are. */
    @Test fun goodColoursAreKept() {
        val p = BuiltInSkins.slate.light!!
        val set = Readability.Set(c(p.background), c(p.card), c(p.bar), c(p.text), c(p.textSecondary), c(p.accent), c(p.onAccent), emptyMap())
        val fixed = Readability.repair(BuiltInSkins.slate, set, false)
        assertEquals(set.text, fixed.text)
        assertEquals(set.textSecondary, fixed.textSecondary)
        // The accent may deepen a touch, so that words in it also read on its own tinted chips, but stays the same blue.
        for (shift in listOf(16, 8, 0)) {
            val moved = kotlin.math.abs((set.accent shr shift and 0xFF) - (fixed.accent shr shift and 0xFF))
            assertTrue("accent moved by $moved", moved <= 20)
        }
    }

    /** One skin in one mode as the app draws it, true black included. */
    private class Shown(val name: String, val set: Readability.Set, val grounds: Readability.Grounds) {
        val reading = grounds.page + grounds.card
    }

    private fun everyLook(): List<Shown> = BuiltInSkins.all.flatMap { skin ->
        listOf("light", "dark", "true black").mapNotNull { mode ->
            val dark = mode != "light"
            val p = skin.palette(dark)
            val black = mode == "true black"
            if (black && Colors.luminance(c(p.background)) > 0.4) return@mapNotNull null
            val accentBar = skin.bars.accentTitle && skin.style != SkinStyle.GLASS
            fun shade(x: Int) = if (black) Colors.mix(c("#000000"), x, 0.45f) else x
            val background = if (black) c("#000000") else c(p.background)
            val card = shade(c(p.card))
            val bar = shade(if (accentBar) c(p.accent) else c(p.bar))
            val parts = HashMap(p.parts.mapValues { c(it.value) })
            if (accentBar) parts.putIfAbsent(Part.BAR_TEXT, c(p.onAccent))
            val set = Readability.Set(background, card, bar, c(p.text), c(p.textSecondary), c(p.accent), c(p.onAccent), parts, c(p.error))
            Shown("${skin.name} / ${skin.variant ?: skin.id} ($mode)", Readability.repair(skin, set, dark), Readability.grounds(skin, background, card, bar, dark))
        }
    }

    /** Names, details, words in the accent or in red, tinted chips and picked rows: none falls below what words need. */
    @Test fun wordsReadInEveryLook() {
        val bad = StringBuilder()
        for (look in everyLook()) {
            val s = look.set
            val name = s.parts[Part.FILE_NAME] ?: s.text
            val details = s.parts[Part.FILE_DETAILS] ?: s.textSecondary
            val own = s.parts[Part.SELECTED_ROW]
            val row = own ?: s.accent
            val amount = own?.let { (it ushr 24) / 255f } ?: Readability.TINT
            val picked = look.reading.map { Colors.mix(it, row or c("#000000"), amount) }
            fun check(what: String, colour: Int, on: List<Int>, least: Double = Readability.TEXT) {
                val ratio = Readability.weakest(colour, on)
                if (ratio < least - 0.02) bad.append("${look.name}: $what %.2f\n".format(ratio))
            }
            check("text", s.text, look.reading)
            check("notes", s.textSecondary, look.reading)
            check("names", name, look.reading)
            check("details", details, look.reading)
            check("accent", s.accent, look.reading)
            check("accent on its tint", s.accent, look.reading.map { Colors.mix(it, s.accent, Readability.TINT) }, Readability.MARK)
            check("errors", s.error!!, look.reading)
            // The side panel's banner runs from the accent to a deeper one, its words across both.
            check("side panel banner", s.onAccent, listOf(s.accent, Readability.bannerEnd(s.accent, s.onAccent)))
            check("picked name", Readability.onPicked(name, look.reading, row, amount), picked)
            check("picked details", Readability.onPicked(details, look.reading, row, amount), picked)
        }
        if (bad.isNotEmpty()) fail(bad.toString())
    }

    /** Text gets the comfortable level wherever the skin's own surfaces let black or white reach it. */
    @Test fun textIsComfortableWhereItCanBe() {
        val bad = StringBuilder()
        for (look in everyLook()) {
            for ((what, colour, want) in listOf(Triple("text", look.set.text, Readability.COMFORT), Triple("notes", look.set.textSecondary, Readability.QUIET))) {
                val lighter = Colors.luminance(colour) > look.reading.map { Colors.luminance(it) }.average()
                val reach = Readability.weakest(c(if (lighter) "#FFFFFF" else "#000000"), look.reading)
                val got = Readability.weakest(colour, look.reading)
                if (got < minOf(want, reach) - 0.05) bad.append("${look.name}: $what %.2f of %.2f\n".format(got, minOf(want, reach)))
            }
        }
        if (bad.isNotEmpty()) fail(bad.toString())
    }

    /** A photo behind the files fades just enough for words, and not at all when it needn't. */
    @Test fun photosFadeOnlyAsFarAsWordsNeed() {
        val night = IntArray(400) { c("#0B0E14") }
        val beach = IntArray(400) { if (it % 2 == 0) c("#F4E9D0") else c("#1D4E78") }
        val page = c("#111316")
        val text = c("#ECEEF1")
        val notes = c("#A2A8B2")
        assertEquals(0f, Readability.fade(Readability.tones(night), page, text, notes, 0f), 0f)
        val fade = Readability.fade(Readability.tones(beach), page, text, notes, 0f)
        assertTrue("fade $fade", fade > 0.3f && fade < 0.9f)
        val under = Readability.tones(beach).map { Colors.mix(it, page, fade) }
        assertTrue(Readability.weakest(text, under) >= Readability.TEXT)
        assertTrue(Readability.weakest(notes, under) >= Readability.MARK)
        // A stronger fade chosen in the editor is kept.
        assertEquals(0.9f, Readability.fade(Readability.tones(beach), page, text, notes, 0.9f), 0f)
        assertEquals(0.2f, Readability.fade(emptyList(), page, text, notes, 0.2f), 0f)
    }

    /** A tile keeps its colour where it can: white on strong colours, black on pale ones, and only what lies between deepens. */
    @Test fun tilesCarryTheirSymbol() {
        val white = c("#FFFFFF")
        val black = c("#000000")
        assertEquals(c("#3B86F2") to white, Readability.tile(c("#3B86F2")))
        assertEquals(c("#90CAF9") to black, Readability.tile(c("#90CAF9")))
        // Orange, and the grey of text files, which is pale but only just too light.
        for (near in listOf("#E8982E", "#8A9BAE")) {
            val (fill, symbol) = Readability.tile(c(near))
            assertEquals(white, symbol)
            assertTrue(Colors.contrast(fill, white) in 3.0..3.1)
        }
    }

    /** By day the glass shows the page's light gradient, not the skin's dark one, so its bars are as light as the page. */
    @Test fun glassBarsFollowThePage() {
        val skin = BuiltInSkins.all.first { it.id == "northern-lights" }
        val p = skin.light!!
        val g = Readability.grounds(skin, c(p.background), c(p.card), c(p.bar), false)
        assertTrue(g.glass.all { Colors.luminance(it) > 0.6 })
    }

    /** Leaves, suns and grids never outshine the words that cross them. */
    @Test fun drawingsStayBehindTheWords() {
        val pages = listOf(c("#1F1418"), c("#3A0F5E"))
        val words = Readability.settle(c("#C9A9B4"), pages, Readability.QUIET, Readability.TEXT)
        val a = Readability.calm(c("#FF9EB8"), pages, words, 1f)
        assertTrue("alpha $a", a > 0.02f && a < 0.6f)
        for (page in pages) assertTrue(Colors.contrast(words, Colors.mix(page, c("#FF9EB8"), a)) >= Readability.TEXT - 0.02)
        // A drawing that is faint already is left as it was drawn.
        assertEquals(0.02f, Readability.calm(c("#FF9EB8"), pages, words, 0.02f), 0f)
    }
}

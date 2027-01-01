package app.strata.skin

import android.content.ContextWrapper
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every skin that comes with Strata, by day and by night, in the colours the app ends up with. */
class SkinInUseTest {
    private val looks = BuiltInSkins.all.flatMap { skin -> listOf(false, true).map { "${skin.name}, ${if (it) "night" else "day"}" to skin.still(ContextWrapper(null), it) } }

    private fun contrast(a: Color, b: Color) = Colors.contrast(a.toArgbInt(), b.toArgbInt())

    private fun weak(least: Double, pairs: (ActiveSkin) -> List<Pair<Color, Color>>) = looks.mapNotNull { (name, look) ->
        val worst = pairs(look).minOf { (ink, ground) -> contrast(ink, ground) }
        if (worst < least) "$name: %.2f".format(worst) else null
    }

    /** One skin with one choice from Customise. */
    private class Look(val name: String, val look: ActiveSkin)

    /** Every skin by day and by night: as it comes, in each accent, on true black, with a wallpaper's colours, with clear and with frosted glass. */
    private val every: List<Look> by lazy {
        val context = ContextWrapper(null)
        // A skin of one's own can turn any other into glass and keep its bar: dark blue on Home, clear glass in a folder.
        val glassCopies = BuiltInSkins.all.filter { it.style != SkinStyle.GLASS }.flatMap { skin ->
            val copy = skin.copy(id = "user-${skin.id}", name = "${skin.name} (glass copy)", style = SkinStyle.GLASS)
            listOf(false, true).map { night -> Look("${copy.name}, ${if (night) "night" else "day"}", copy.still(context, night)) }
        }
        glassCopies + BuiltInSkins.all.flatMap { skin ->
            listOf(false, true).flatMap { night ->
                val blacks = if (skin.isDark(night)) listOf(false, true) else listOf(false)
                val accents = listOf<Pair<String, String?>>("own accent" to null) + NamedColours
                val plain = blacks.flatMap { black -> accents.map { (name, hex) -> Look("$name${if (black) ", true black" else ""}", skin.still(context, night, hex, black)) } }
                val glass = if (skin.style != SkinStyle.GLASS) emptyList() else listOf(0f, 2f).map { Tweaks(glass = it).applyTo(skin).let { s -> Look("glass $it", s.still(context, night)) } }
                // Material's own colours stand in for a wallpaper's, which have the same lightness in another hue.
                val scheme = if (skin.isDark(night)) androidx.compose.material3.darkColorScheme() else androidx.compose.material3.lightColorScheme()
                val wallpaper = Look("wallpaper", skin.finished(skin.still(context, night).colors.withDynamic(scheme), night))
                (plain + glass + wallpaper).map { Look("${skin.name}, ${if (night) "night" else "day"}, ${it.name}", it.look) }
            }
        }
    }

    /** Fails with each look in which [ink] reads below [least] somewhere on its grounds. */
    private fun reads(what: String, least: Double, pair: (ActiveSkin) -> Pair<Color, List<Int>>?) {
        val bad = every.mapNotNull { l ->
            val (ink, grounds) = pair(l.look) ?: return@mapNotNull null
            val worst = grounds.minOf { Colors.contrast(Colors.mix(it, ink.copy(alpha = 1f).toArgbInt(), ink.alpha), it) }
            if (worst < least - 0.03) "${l.name}: $what %.2f".format(worst) else null
        }
        assertTrue("${bad.size} of ${every.size}\n" + bad.take(40).joinToString("\n"), bad.isEmpty())
    }

    private fun ActiveSkin.grounds() = Readability.grounds(skin, colors.background.toArgbInt(), colors.card.toArgbInt(), colors.bar.toArgbInt(), colors.isDark)
    /** The same on the solid bar and, in a glass skin, on glass with the colours that belong there. */
    private fun readsOnBars(what: String, least: Double, ink: (ActiveSkin) -> Color?) {
        reads(what, least) { l -> ink(l)?.let { it to l.grounds().bar } }
        reads("$what on glass", least) { l -> if (l.skin.style == SkinStyle.GLASS) ink(l.onGlass)?.let { it to l.grounds().glass } else null }
    }
    private fun solid(c: Color) = listOf(c.copy(alpha = 1f).toArgbInt())

    @Test fun `the line under a title and the word buttons read on the bar`() {
        assertTrue(every.size > 1500)
        readsOnBars("title", 4.5) { it.colors.barText }
        readsOnBars("bar button", 3.0) { it.colors.barIcons }
        readsOnBars("line under the title", 4.5) { it.colors.barQuiet }
        readsOnBars("word button", 4.5) { it.colors.barMark }
        // The colour used before was made for the tab strip: the count under "Installed apps" could not be seen.
        val soft = every.first { it.name.startsWith("Cinnamon, night, own") }.look
        assertTrue(contrast(soft.colors.barMuted, soft.colors.bar.copy(alpha = 1f)) < 1.2)
    }

    @Test fun `the lock page hides everything and its words and clock read`() {
        val fluent = BuiltInSkins.all.single { it.name == "Windows Fluent" }.still(ContextWrapper(null), false)
        assertTrue("a skin whose page is see-through is in the test", fluent.colors.background.alpha < 1f)
        assertTrue(every.all { it.look.colors.solidPage.alpha == 1f })
        reads("lock page title", 4.5) { it.colors.text to solid(it.colors.solidPage) }
        reads("clock on the lock page", 3.0) { l -> (if (l.whiteClock(UnderClock.PAGE)) Color.White else Color.Black) to solid(l.colors.solidPage) }
    }

    @Test fun `the phone's clock reads on the title bar`() {
        reads("clock", 3.0) { l -> (if (l.whiteClock(UnderClock.TITLE_BAR)) Color.White else Color.Black) to l.grounds().bar }
        reads("clock on glass", 3.0) { l -> (if (l.whiteClock(UnderClock.GLASS)) Color.White else Color.Black) to l.grounds().glass }
        // Black, as by day before, on Windows Fluent's dark blue bar.
        val fluent = every.first { it.name.startsWith("Windows Fluent, day, own") }.look
        assertTrue(fluent.whiteClock(UnderClock.TITLE_BAR) && !fluent.whiteClock(UnderClock.PAGE))
    }

    @Test fun `a glass skin with a dark bar has light words on it and dark ones on its glass`() {
        // "Windows Fluent (mine)": one colour had to serve both, so the title on Home was black on dark blue.
        val mine = every.first { it.name == "Windows Fluent (glass copy), day" }.look
        val white = 0xFFFFFFFF.toInt()
        assertTrue(mine.bars.all { Colors.contrast(it, white) > 4.5 } && mine.glassBars.all { Colors.contrast(it, white) < 2 })
        assertTrue(Colors.luminance(mine.colors.barText.toArgbInt()) > 0.8 && mine.whiteClock(UnderClock.TITLE_BAR))
        assertTrue(Colors.luminance(mine.onGlass.colors.barText.toArgbInt()) < 0.1 && !mine.whiteClock(UnderClock.GLASS))
        // Not merely a grey that passes: the page's own black, buttons included.
        assertTrue(mine.glassBars.all { Colors.contrast(mine.onGlass.colors.barIcons.toArgbInt(), it) > 7 })
    }

    @Test fun `the buttons of a glass skin's bars are light or dark as its title is`() {
        // Platinum Glass by day had white buttons beside a black title on its grey bar.
        fun light(c: Color, on: List<Int>) = Colors.luminance(c.toArgbInt()) > on.map { Colors.luminance(it) }.average()
        val bad = every.filter { it.look.skin.style == SkinStyle.GLASS }.filter { one ->
            val l = one.look
            light(l.colors.barText, l.bars) != light(l.colors.barIcons, l.bars) ||
                light(l.onGlass.colors.barText, l.glassBars) != light(l.onGlass.colors.barIcons, l.glassBars)
        }
        assertTrue(bad.joinToString("\n") { it.name }, bad.isEmpty())
    }

    @Test fun `a glass skin's title is plain to read, not a grey that just passes`() {
        // White words made for a dark bar, over the glass of a white page: they have to turn black, not grey.
        fun clear(ink: Color, on: List<Int>): Boolean {
            // On a middling bar not even black or white reaches 7: then as good as the one on the title's own side.
            val light = Colors.luminance(ink.toArgbInt()) > on.map { Colors.luminance(it) }.average()
            val best = Readability.weakest(if (light) 0xFFFFFFFF.toInt() else 0xFF000000.toInt(), on)
            return Readability.weakest(ink.toArgbInt(), on) >= minOf(6.9, best - 0.1)
        }
        val white = every.first { it.name == "Windows Fluent (glass copy), day" }.look.skin.let { s -> s.copy(light = s.light!!.copy(background = "#FFFFFF")) }
        val onWhite = Look("on a white page", white.still(ContextWrapper(null), false))
        val bad = (every + onWhite).filter { it.look.skin.style == SkinStyle.GLASS }.flatMap { one ->
            listOf("" to (one.look.colors to one.look.bars), ", on glass" to (one.look.onGlass.colors to one.look.glassBars))
                .filter { (_, drawn) -> !clear(drawn.first.barText, drawn.second) }
                .map { (where, drawn) -> "${one.name}$where: %.2f".format(Readability.weakest(drawn.first.barText.toArgbInt(), drawn.second)) }
        }
        assertTrue("${bad.size}\n" + bad.take(40).joinToString("\n"), bad.isEmpty())
        assertTrue(onWhite.look.onGlass.colors.barText == onWhite.look.colors.text)
        assertTrue(onWhite.look.glassBars.all { Colors.contrast(onWhite.look.onGlass.colors.barIcons.toArgbInt(), it) > 7 })
    }

    @Test fun `Undo reads on the message strip`() = reads("Undo", 4.5) { l -> l.colors.toScheme().let { it.inversePrimary to solid(it.inverseSurface) } }

    @Test fun `the path and the tabs read on glass`() {
        reads("path", 4.5) { l -> if (l.skin.style == SkinStyle.GLASS) l.onGlass.colors.pathText to l.grounds().glass else l.colors.pathText to l.pages }
        reads("open folder in the path", 4.5) { l -> if (l.skin.style == SkinStyle.GLASS) l.onGlass.colors.pathCurrent to l.grounds().glass else null }
        reads("other tabs", 4.5) { l -> if (l.skin.style == SkinStyle.GLASS && Part.TAB_BAR !in l.colors.parts) l.onGlass.colors.barMuted to l.grounds().glass else null }
    }

    @Test fun `words in the accent and in red read in dialogs and menus`() {
        reads("Cancel", 4.5) { l -> l.colors.toScheme().let { it.primary to solid(it.surfaceContainerHigh) + solid(it.surfaceContainer) } }
        reads("Delete", 4.5) { l -> l.colors.toScheme().let { it.error to solid(it.surfaceContainerHigh) + solid(it.surfaceContainer) } }
        reads("a field's edge", 3.0) { l -> l.colors.toScheme().let { it.outline to solid(it.surfaceContainerHigh) + solid(l.colors.card) } }
    }

    @Test fun `file symbols show on the page and on their tiles`() {
        val types = listOf("pdf", "doc", "xls", "ppt", "epub", "txt", "apk", "zip").map { app.strata.browser.extensionColor(it)!! }
        fun colours(l: ActiveSkin) = l.colors.run { listOf(kindImage, kindVideo, kindAudio, kindDocument, kindArchive, kindApp, kindCode, kindOther) } + types
        for (n in 0 until 16) {
            reads("tile symbol $n", 3.0) { l -> colours(l)[n].tile().let { (fill, symbol) -> symbol to solid(fill) } }
            for (wash in listOf(0f, 0.16f)) reads("symbol $n on a wash of $wash", 3.0) { l ->
                val colour = colours(l)[n]
                l.symbol(colour, wash) to (l.pages + l.grounds().card).map { Colors.mix(it, colour.toArgbInt(), wash) }
            }
        }
    }

    @Test fun `a pack's deep colour reads as a bare symbol at night`() {
        // The blue of Windows Fluent's symbols: Vault, Network and Settings in Tools could hardly be seen on black.
        val blue = Color(0xFF2A4D87)
        reads("blue symbol", 4.5) { l -> if (l.colors.isDark) l.packInk(blue) to l.pages + l.grounds().card else null }
        val fluent = every.first { it.name.startsWith("Windows Fluent, night, own accent, true black") }.look
        assertTrue(contrast(blue, fluent.colors.background) in 2.2..3.0)
        // Lighter, but still blue.
        fluent.packInk(blue).let { assertTrue("$it", it != fluent.colors.accent && it.blue > it.green && it.green > it.red) }
        // Colours that read already, and a light page's, stay as the pack has them.
        val sand = Color(0xFFD7A96A)
        assertTrue(fluent.packInk(sand) == sand)
        val day = every.first { it.name.startsWith("Windows Fluent, day, own") }.look
        assertTrue(day.packInk(blue) == blue)
    }

    @Test fun `Home's tabs show on the bar they sit on`() {
        // Windows Fluent had a blue tab on its blue bar: the colour was made for its grey tab strip.
        val bad = weak(2.8) { look ->
            if (look.skin.style == SkinStyle.GLASS) return@weak listOf(Color.Black to Color.White)
            val bar = look.colors.bar.copy(alpha = 1f)
            listOf(look.colors.barMark.copy(alpha = 1f) to bar, Color(Colors.mix(bar.toArgbInt(), look.colors.barQuiet.copy(alpha = 1f).toArgbInt(), look.colors.barQuiet.alpha)) to bar)
        }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
        // The colours used before, to be sure this test can tell the difference.
        val fluent = looks.first { it.first.startsWith("Windows Fluent") }.second
        assertTrue(contrast(fluent.colors.barAccent, fluent.colors.bar.copy(alpha = 1f)) < 1.6)
        val row = Color(Colors.mix(fluent.colors.card.copy(alpha = 1f).toArgbInt(), fluent.colors.parts.getValue(Part.SELECTED_ROW).copy(alpha = 1f).toArgbInt(), PALE))
        assertTrue(contrast(fluent.pickedText.first, row) < 2.5)
    }

    @Test fun `a picked file's name reads on the light wash behind it`() {
        val bad = weak(4.4) { look ->
            val tint = (look.colors.parts[Part.SELECTED_ROW] ?: look.colors.accent).copy(alpha = 1f).toArgbInt()
            (look.pages + look.colors.card.copy(alpha = 1f).toArgbInt()).map { ground ->
                look.pickedPale.first to Color(Colors.mix(ground or 0xFF000000.toInt(), tint, PALE))
            }
        }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }
}

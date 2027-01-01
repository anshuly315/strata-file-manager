package app.strata.skin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SkinTest {
    @Test fun parseColours() {
        assertEquals(0xFF112233.toInt(), Colors.parse("#112233"))
        assertEquals(0x80112233.toInt(), Colors.parse("#80112233"))
        assertEquals(0xFFAABBCC.toInt(), Colors.parse("#abc"))
        assertNull(Colors.parse("#12345"))
        assertNull(Colors.parse("red"))
        assertEquals("#112233", Colors.toHex(0xFF112233.toInt()))
    }

    @Test fun contrastRatio() {
        assertEquals(21.0, Colors.contrast(0xFF000000.toInt(), 0xFFFFFFFF.toInt()), 0.01)
        assertEquals(1.0, Colors.contrast(0xFF777777.toInt(), 0xFF777777.toInt()), 0.001)
    }

    @Test fun ensureContrastReachesTarget() {
        val bg = 0xFFFFFFFF.toInt()
        val fixed = Colors.ensureContrast(0xFFCCCCCC.toInt(), bg, 4.5)
        assertTrue(Colors.contrast(fixed, bg) >= 4.5)
    }

    @Test fun builtInSkinsHaveUniqueIdsAndPassContrast() {
        assertEquals(BuiltInSkins.all.size, BuiltInSkins.all.map { it.id }.toSet().size)
        for (skin in BuiltInSkins.all) {
            for ((mode, p) in listOf("light" to skin.light, "dark" to skin.dark)) {
                if (p == null) continue
                val issues = ContrastCheck.issues(p)
                if (issues.isNotEmpty()) {
                    fail("${skin.name} ($mode): " + issues.joinToString { "${it.what} %.2f < %.1f".format(it.ratio, it.needed) })
                }
            }
        }
    }

    @Test fun jsonRoundTrip() {
        for (skin in BuiltInSkins.all) {
            assertEquals(skin, SkinJson.decode(SkinJson.encode(skin)))
        }
    }

    @Test fun rejectsBadFiles() {
        for (bad in listOf("not json", """{"id":"x","name":"X"}""", """{"id":"x","name":"X","dark":{"text":"blue"}}""")) {
            try {
                SkinJson.decode(bad)
                fail("accepted: $bad")
            } catch (_: IllegalArgumentException) {
            }
        }
    }

    @Test fun fixRepairsLowContrast() {
        val bad = Palette(background = "#FFFFFF", card = "#FFFFFF", text = "#DDDDDD", textSecondary = "#EEEEEE")
        assertTrue(ContrastCheck.issues(bad).isNotEmpty())
        assertTrue(ContrastCheck.issues(ContrastCheck.fix(bad)).isEmpty())
    }

    @Test fun onColorPicksTheReadableOne() {
        assertEquals(0xFF000000.toInt(), Colors.onColor(0xFFFFEB3B.toInt()))
        assertEquals(0xFFFFFFFF.toInt(), Colors.onColor(0xFF3F51B5.toInt()))
    }

    @Test fun skinFilesWithoutNewKeysStillLoad() {
        val old = """{"id":"x","name":"X","dark":{},"layout":{"rowHeight":50,"iconStyle":"PLAIN"},"type":{"titleFont":"SERIF"}}"""
        val skin = SkinJson.decode(old)
        assertEquals(IconSet.FILLED, skin.layout.iconSet)
        assertEquals(IconShape.SKIN, skin.layout.iconShape)
        assertEquals(MotionStyle.SMOOTH, skin.motion.style)
        assertEquals(FontChoice.SERIF, skin.type.titleFont)
    }

    @Test fun darkOnlySkinIsAlwaysDark() {
        assertTrue(BuiltInSkins.midnight.copy(light = null).isDark(systemDark = false))
        assertTrue(!BuiltInSkins.midnight.isDark(systemDark = false))
        assertTrue(!BuiltInSkins.dynamic.isDark(systemDark = false))
    }

    @Test fun partsSurviveJsonAndBadOnesAreRefused() {
        val skin = BuiltInSkins.classic.copy(
            id = "mine",
            light = BuiltInSkins.classic.light!!.copy(parts = mapOf(Part.BAR_TEXT to "#FFFFFF", Part.SELECTED_ROW to "#3364B5F6")),
            bars = Bars(accentTitle = true, upperCase = true),
            backdrop = Backdrop(BackdropKind.GRADIENT, listOf("#000000", "#333333", "#666666"), scene = Scene.GRID, blur = 8),
        )
        assertEquals(skin, SkinJson.decode(SkinJson.encode(skin)))
        try {
            SkinJson.decode(SkinJson.encode(skin).replace("#3364B5F6", "nope"))
            fail("accepted a bad part colour")
        } catch (_: IllegalArgumentException) {
        }
    }

    @Test fun photoPaletteFindsTheStrongHues() {
        // Mostly orange with some blue, plus grey that must be ignored.
        val pixels = IntArray(300) { i ->
            when {
                i < 150 -> 0xFFE8842A.toInt()
                i < 220 -> 0xFF2A6FE8.toInt()
                else -> 0xFF808080.toInt()
            }
        }
        val accents = PhotoPalette.accents(pixels)
        assertEquals(2, accents.size)
        val hsv = FloatArray(3)
        PhotoPalette.toHsv(accents[0], hsv)
        assertTrue("first hue ${hsv[0]}", hsv[0] in 15f..45f)
        PhotoPalette.toHsv(accents[1], hsv)
        assertTrue("second hue ${hsv[0]}", hsv[0] in 200f..235f)
        for (dark in listOf(false, true)) {
            assertTrue(ContrastCheck.issues(PhotoPalette.from(pixels, dark)).isEmpty())
        }
        // A photo with no colour at all still gives a usable palette.
        assertTrue(ContrastCheck.issues(PhotoPalette.from(IntArray(50) { 0xFF777777.toInt() }, dark = true)).isEmpty())
        assertEquals(0xFF336699.toInt(), PhotoPalette.fromHsv(210f, 2f / 3f, 0.6f))
    }

    @Test fun readsMixplorerSkins() {
        val xml = """<?xml version="1.0" encoding="utf-8"?>
            <properties>
              <entry key="title">Ocean</entry>
              <entry key="author">someone</entry>
              <!-- <entry key="bg_page">#ff0000</entry> -->
              <entry key="bg_page">#101820</entry>
              <entry key="BG_BAR_MAIN">#0b3c5d</entry>
              <entry key="text_grid_primary">#e8f1f5</entry>
              <entry key="text_grid_secondary">#8fa8b5</entry>
              <entry key="text_bar_main_primary">#ffffff</entry>
              <entry key="text_bar_tab_default">#0b3c5d</entry>
              <entry key="tint_folder">#f2a900</entry>
              <entry key="tint_progress_bar">#33c4ff</entry>
              <entry key="highlight_grid_item">#4033c4ff</entry>
              <entry key="bold_grid_primary_text">true</entry>
              <entry key="thumb_rounded_corner">50</entry>
            </properties>"""
        assertTrue(MixSkin.isProperties(xml))
        val skin = MixSkin.fromProperties(xml, "fallback")
        assertEquals("Ocean", skin.name)
        assertEquals("mix-ocean", skin.id)
        assertNull(skin.light)
        val p = skin.dark!!
        assertEquals("#101820", p.background)
        assertEquals("#0B3C5D", p.bar)
        assertEquals("#F2A900", p.folder)
        assertEquals("#FFFFFF", p.parts[Part.BAR_TEXT])
        assertEquals("#33C4FF", p.parts[Part.PROGRESS])
        assertEquals("#4033C4FF", p.parts[Part.SELECTED_ROW])
        // Tab names in the bar's own colour can't be read, so that entry is dropped.
        assertNull(p.parts[Part.TAB_TEXT])
        assertTrue(skin.layout.boldNames)
        assertEquals(12, skin.shape.thumbnail)
        assertTrue(ContrastCheck.issues(p).isEmpty())
        assertEquals(skin, SkinJson.decode(SkinJson.encode(skin)))

        val zipped = java.io.ByteArrayOutputStream().also { out ->
            java.util.zip.ZipOutputStream(out).use {
                it.putNextEntry(java.util.zip.ZipEntry("properties.xml"))
                it.write(xml.toByteArray())
                it.closeEntry()
            }
        }.toByteArray()
        assertTrue(MixSkin.isZip(zipped))
        assertEquals(skin, MixSkin.fromMit(zipped, "fallback"))
        try {
            MixSkin.fromProperties("<properties><entry key=\"title\">x</entry></properties>", "x")
            fail("accepted a skin without a page colour")
        } catch (_: IllegalArgumentException) {
        }
    }

    @Test
    fun mixThemesPairLightAndDark() {
        val themes = MixThemes.all
        // The 16 colour exports, plus the theme files (some as several colour choices of one theme).
        assertEquals(16, themes.count { !it.id.startsWith("theme-mit-") })
        assertEquals(5, themes.filter { it.id.startsWith("theme-mit-") }.distinctBy { it.family ?: it.id }.size)
        // A light-only theme gets a dark side made for it; a dark-only one stays dark (a made light side looked wrong).
        assertTrue(themes.all { it.dark != null })
        assertTrue(themes.filter { it.light == null }.all { it.description.endsWith("Dark only, as it was made") })
        // The icon themes have a light side drawn for them and their new names.
        assertTrue(themes.single { it.name == "Ayu" }.light != null)
        assertEquals("theme-mit-ayu-dark", themes.single { it.name == "Ayu" }.id)
        assertTrue(themes.filter { it.family == "Tiles" }.all { it.light != null })
        // Pitch Black was taken out: whoever used it gets Midnight, which is as black. Other ids are left alone.
        assertTrue(themes.none { "pitch" in it.id || "Pitch" in it.name })
        for (id in listOf("theme-mit-pitch-black", "theme-mit-pitch-black-blue", "theme-mit-pitch-black-code-red")) {
            assertNull(BuiltInSkins.byId(id))
            assertEquals("#000000", BuiltInSkins.insteadOf(id)!!.dark!!.background)
        }
        // Dracula was taken out too: its day colours live on in Cream, which whoever used it gets, a favourite included.
        assertTrue(themes.none { "dracula" in it.id || "Dracula" in it.name })
        for (id in listOf("theme-mit-dracula-pink", "theme-mit-dracula-purple")) {
            assertNull(BuiltInSkins.byId(id))
            assertEquals("cream", BuiltInSkins.insteadOf(id)!!.id)
        }
        assertEquals("#FFFBEB", BuiltInSkins.byId("cream")!!.light!!.background)
        assertEquals(BuiltInSkins.byId("cream")!!.family, BuiltInSkins.movedTo("Dracula"))
        assertNull(BuiltInSkins.insteadOf("theme-mit-tiles-blue"))
        for (name in listOf("Cinnamon", "Ocean", "Orchid", "Purple", "Space", "Windows Fluent", "Mix White & Black")) {
            val skin = themes.single { it.name == name }
            assertTrue("$name has both modes", skin.light != null && skin.dark != null)
        }
        // Each mode is in the right slot, and a folder never takes the page's colour.
        for (skin in themes) {
            for ((palette, dark) in listOf(skin.light to false, skin.dark to true)) {
                palette ?: continue
                val page = Colors.parse(palette.background)!!
                assertEquals("${skin.name} dark=$dark", dark, Colors.luminance(page) < 0.4)
                assertTrue("${skin.name} folder shows", Colors.contrast(Colors.parse(palette.folder)!!, page) >= 1.3)
                assertEquals("${skin.name} accent is solid", 0xFF, Colors.parse(palette.accent)!! ushr 24)
                println("${skin.name.padEnd(22)} ${if (dark) "dark " else "light"} page=${palette.background} bar=${palette.bar} card=${palette.card} accent=${palette.accent} folder=${palette.folder} text=${palette.text}")
            }
        }
        // The Cinnamon Light export was a copy of Ocean Light; the bundled one has its own accent.
        assertTrue(themes.single { it.name == "Cinnamon" }.light!!.accent != themes.single { it.name == "Ocean" }.light!!.accent)
    }
}

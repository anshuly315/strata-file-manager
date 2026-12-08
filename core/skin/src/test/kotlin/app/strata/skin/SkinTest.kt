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
        assertTrue(BuiltInSkins.midnight.isDark(systemDark = false))
        assertTrue(!BuiltInSkins.dynamic.isDark(systemDark = false))
    }
}

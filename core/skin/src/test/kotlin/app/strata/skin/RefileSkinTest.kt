package app.strata.skin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class RefileSkinTest {
    private val sample = """
        {"format":"refile-skin","version":1,"name":"Test Coast","description":"A test",
         "colors":{"forcesDark":false,
           "light":{"neutrals":{"ground":"#FFFFF4EE","lowest":"#FFFFFFFF","ink":"#FF1F0F1A","ink2":"#FF5E3A50","outlineVariant":"#FFEAC9D6"},
                    "primary":"#FFCC1A63","folder":"#FF0E7C86","kinds":{"images":"#FFC2410C"},"roles":{"onPrimary":"#FFFFFFFF","secondary":"#FFE8590C"}},
           "dark":{"neutrals":{"ground":"#FF120A1F","lowest":"#FF1C1230","ink":"#FFFFF0F6","ink2":"#FFD3A9C4","outlineVariant":"#FF3E2D60"},
                   "primary":"#FFFF4FA3","folder":"#FF2EE6D6","roles":{"onPrimary":"#FF23001A"}}},
         "corners":{"small":12,"medium":18,"large":24,"extraLarge":32,"field":-1},
         "type":{"font":"Jakarta"},"divider":"Gap","border":"None","selection":"Wash","tile":"Tinted","tileShape":"Circle",
         "iconStyle":"Rounded","motion":"Spring","density":"Comfortable","wallpaper":{"kind":"Coast"},"glassBars":true}
    """.trimIndent()

    private fun zip(name: String, text: String): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z -> z.putNextEntry(ZipEntry(name)); z.write(text.toByteArray()); z.closeEntry() }
        return out.toByteArray()
    }

    @Test fun readsColoursShapesAndLook() {
        val bytes = zip("skin.json", sample)
        assertTrue(RefileSkin.isRefile(bytes))
        val skin = RefileSkin.fromFile(bytes, "x")
        assertEquals("Test Coast", skin.name)
        assertEquals("#FFF4EE", skin.light!!.background)
        assertEquals("#FFFFFF", skin.light!!.card)
        assertEquals("#0E7C86", skin.light!!.folder)
        assertEquals("#C2410C", skin.light!!.kindImage)
        assertEquals("#120A1F", skin.dark!!.background)
        assertEquals(24, skin.shape.card)
        assertEquals(FontChoice.MANROPE, skin.type.titleFont)
        assertEquals(IconStyle.TONAL, skin.layout.iconStyle)
        assertEquals(IconShape.CIRCLE, skin.layout.iconShape)
        assertEquals(MotionStyle.SPRINGY, skin.motion.style)
        assertEquals(Scene.NONE, skin.backdrop.scene)
        assertTrue(skin.bars.searchPill)
        // It goes through Strata's own skin format and back unchanged.
        assertEquals(skin, SkinJson.decode(SkinJson.encode(skin)))
    }

    @Test fun aDarkOnlySkinHasNoLightColours() {
        val skin = RefileSkin.fromJson(sample.replace("\"forcesDark\":false", "\"forcesDark\":true"), "x")
        assertNull(skin.light)
        assertTrue(skin.dark != null)
    }

    @Test fun otherZipsAreNotRefileSkins() {
        assertFalse(RefileSkin.isRefile(zip("properties.xml", "<properties><entry key=\"a\">b</entry></properties>")))
        assertFalse(RefileSkin.isRefile("{}".toByteArray()))
    }
}

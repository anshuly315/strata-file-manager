package app.strata.settings

import app.strata.skin.BuiltInSkins
import app.strata.skin.SkinJson
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

/** Settings come back whole or not at all, and with the owner's own skins. (Second audit, N13.) */
class SettingsBackupTest {
    private fun pack(bytes: ByteArray) = Base64.getEncoder().encodeToString(bytes)
    private fun unpack(text: String) = Base64.getDecoder().decode(text)
    private fun read(text: String) = SettingsBackup.read(text, ::unpack)

    @Test
    fun everyKindOfSettingComesBack() {
        val browser = mapOf("on" to true, "n" to 7, "at" to 5_000_000_000L, "size" to 1.22f, "name" to "Ä \"q\"\n", "many" to setOf("a", "b"))
        val skin = SkinJson.encode(BuiltInSkins.default.copy(id = "user-1")).toByteArray()
        val cover = byteArrayOf(0, -1, 5)
        val got = read(SettingsBackup.write(mapOf("browser" to browser), mapOf("skins/user-1.json" to skin, "covers/123.webp" to cover), ::pack))
        assertEquals(mapOf("browser" to browser), got.settings)
        assertArrayEquals(skin, got.own["skins/user-1.json"])
        assertArrayEquals(cover, got.own["covers/123.webp"])
    }

    /** Strata's first look has no entry of its own. A file saved with it left the look in use as it was. */
    @Test
    fun theFirstLookComesBackToo() {
        val saved = mapOf("skins" to emptyMap<String, Any>(), "browser" to emptyMap()).filter { (name, values) -> SettingsBackup.worthWriting(name, values) }
        assertEquals(mapOf("skins" to emptyMap<String, Any>()), read(SettingsBackup.write(saved, emptyMap(), ::pack)).settings)
    }

    @Test
    fun aFileFromAnOlderStrataStillWorks() {
        val got = read("""{"kind":"strata-settings","version":1,"files":{"home":{"x":{"i":3},"f":{"f":1.5}}}}""")
        assertEquals(mapOf("home" to mapOf("x" to 3, "f" to 1.5f)), got.settings)
        assertTrue(got.own.isEmpty())
    }

    @Test
    fun oneBadEntryStopsAllOfIt() {
        for (bad in listOf(
            """{"kind":"strata-settings","files":{"home":{"x":{"i":3}},"skins":{"y":{"i":"many"}}}}""",
            """{"kind":"strata-settings","files":{"home":{"x":7}}}""",
            """{"kind":"strata-settings","files":{},"own":{"skins/a.json":"${pack("{}broken".toByteArray())}"}}""",
            """{"kind":"something else"}""", "", "[1]",
        )) assertThrows(bad, IllegalArgumentException::class.java) { read(bad) }
    }

    /** A file made to do harm can write nowhere but where Strata keeps its own pictures, and set nothing secret. */
    @Test
    fun nothingElseIsTouched() {
        val x = pack(byteArrayOf(1))
        val names = listOf("../shared_prefs/applock.xml", "skins/../../x.json", "/etc/x", "network.bin", "iconpacks/../adb/key.txt", "iconpacks/../x.webp", "covers/a.webp", "backdrops/photo-1/x", "adb/key")
        val own = names.joinToString(",") { "\"$it\":\"$x\"" }
        val got = read("""{"kind":"strata-settings","files":{"applock":{"pin":{"s":"1"}},"vault":{"k":{"s":"1"}},"reader":{"zoom":{"i":120},"at:/book.epub":{"i":3}}},"own":{$own,"iconpacks/My pack/folder.webp":"$x"}}""")
        assertEquals(mapOf("reader" to mapOf("zoom" to 120)), got.settings)
        assertEquals(setOf("iconpacks/My pack/folder.webp"), got.own.keys)
    }
}

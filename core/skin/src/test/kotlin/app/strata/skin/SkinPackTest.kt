package app.strata.skin

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SkinPackTest {
    private val photo = ByteArray(5000) { (it % 97).toByte() }

    private fun withPhoto(skin: Skin, path: String) =
        skin.copy(id = "mine-${skin.id}", backdrop = skin.backdrop.copy(kind = BackdropKind.PHOTO, image = path, blur = 12, dim = 0.3f))

    @Test fun aSkinTravelsWithItsPhoto() {
        val skin = withPhoto(BuiltInSkins.all.first(), "/data/user/0/dev.anshul.strata/files/backdrops/photo-1")
        val bytes = SkinPack.pack(listOf(SkinPack.Item(skin, photo)))
        assertTrue(SkinPack.isPack(bytes))
        val back = SkinPack.unpack(bytes)
        assertEquals(1, back.size)
        assertArrayEquals(photo, back[0].photo)
        // The path on the first phone is not carried along; the importer fills in where it keeps the photo.
        assertEquals(skin.copy(backdrop = skin.backdrop.copy(image = "")), back[0].skin)
        assertFalse(String(bytes, Charsets.ISO_8859_1).contains("dev.anshul.strata"))
    }

    @Test fun severalSkinsInOnePack() {
        val plain = BuiltInSkins.all[1].copy(id = "mine-plain")
        val pictured = withPhoto(BuiltInSkins.all[2], "/somewhere/photo")
        val lost = withPhoto(BuiltInSkins.all[3], "/somewhere/missing")
        val back = SkinPack.unpack(SkinPack.pack(listOf(SkinPack.Item(plain), SkinPack.Item(pictured, photo), SkinPack.Item(lost, null))))
        assertEquals(listOf("mine-plain", pictured.id, lost.id), back.map { it.skin.id })
        assertNull(back[0].photo)
        assertEquals(plain, back[0].skin)
        assertArrayEquals(photo, back[1].photo)
        assertEquals(BackdropKind.PHOTO, back[1].skin.backdrop.kind)
        // A photo skin whose photo couldn't be packed comes back without a backdrop rather than a broken one.
        assertNull(back[2].photo)
        assertEquals(BackdropKind.NONE, back[2].skin.backdrop.kind)
    }

    @Test fun otherFilesAreNotPacks() {
        assertFalse(SkinPack.isPack("{}".toByteArray()))
        assertFalse(SkinPack.isPack(ByteArray(0)))
        val otherZip = java.io.ByteArrayOutputStream().also { out ->
            java.util.zip.ZipOutputStream(out).use {
                it.putNextEntry(java.util.zip.ZipEntry("properties.xml"))
                it.write("<properties/>".toByteArray())
                it.closeEntry()
            }
        }.toByteArray()
        assertFalse(SkinPack.isPack(otherZip))
        val broken = java.io.ByteArrayOutputStream().also { out ->
            java.util.zip.ZipOutputStream(out).use {
                it.putNextEntry(java.util.zip.ZipEntry("skins/1.json"))
                it.write("{\"id\":\"x\"}".toByteArray())
                it.closeEntry()
            }
        }.toByteArray()
        assertTrue(SkinPack.isPack(broken))
        try {
            SkinPack.unpack(broken)
            fail("A pack without a valid skin was accepted")
        } catch (_: IllegalArgumentException) {
        }
        try {
            SkinPack.pack(emptyList())
            fail("An empty pack was made")
        } catch (_: IllegalArgumentException) {
        }
    }
}

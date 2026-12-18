package app.strata.vfs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PathsTest {
    @Test fun normalize() {
        assertEquals("/a/c", Paths.normalize("/a/./b/../c/"))
        assertEquals("/", Paths.normalize(""))
        assertEquals("/", Paths.normalize("/.."))
    }

    @Test fun parentAndName() {
        assertEquals("/sdcard", Paths.parent("/sdcard/Download"))
        assertEquals("/", Paths.parent("/sdcard"))
        assertNull(Paths.parent("/"))
        assertEquals("Download", Paths.name("/sdcard/Download/"))
    }

    @Test fun inside() {
        assertTrue(Paths.isInside("/a/b/c", "/a/b"))
        assertTrue(Paths.isInside("/a/b", "/a/b"))
        assertFalse(Paths.isInside("/a/bc", "/a/b"))
    }

    @Test fun segmentsFromRoot() {
        val s = Paths.segments("/storage/emulated/0/DCIM", "/storage/emulated/0")
        assertEquals(listOf("0", "DCIM"), s.map { it.first })
        assertEquals("/storage/emulated/0/DCIM", s.last().second)
    }

    @Test fun numbered() {
        assertEquals("photo (2).jpg", Paths.numbered("photo.jpg", 2, false))
        assertEquals("Music (3)", Paths.numbered("Music", 3, true))
        assertEquals(".nomedia (2)", Paths.numbered(".nomedia", 2, false))
    }

    @Test fun otherNamesForStorageBecomeTheRealOne() {
        assertEquals("/storage/emulated/0", Paths.real("/sdcard"))
        assertEquals("/storage/emulated/0/Music/a.mp3", Paths.real("/sdcard/Music/a.mp3"))
        assertEquals("/storage/emulated/0/DCIM", Paths.real("/storage/self/primary/DCIM/"))
        assertEquals("/storage/emulated/0/x", Paths.real("/mnt/sdcard/./x"))
        // Names that only start the same are left alone, and so is everything else.
        assertEquals("/sdcard2/x", Paths.real("/sdcard2/x"))
        assertEquals("/storage/1234-ABCD/x", Paths.real("/storage/1234-ABCD/x"))
        assertEquals("/data/local/tmp", Paths.real("/data/local/tmp"))
    }
}

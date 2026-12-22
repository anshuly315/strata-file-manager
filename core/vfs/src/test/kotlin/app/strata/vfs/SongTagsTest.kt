package app.strata.vfs

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Works on one-second songs made with ffmpeg, in src/test/resources/songs. */
class SongTagsTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun bytes(name: String) = javaClass.getResourceAsStream("/songs/$name")!!.use { it.readBytes() }

    private fun song(name: String): File = File(tmp.root, name).apply { writeBytes(bytes(name)) }

    private val full = SongTags(
        title = "Tere Bina – तेरे बिना", artist = "A. R. Rahman", album = "Guru", albumArtist = "Various", track = "3/12", year = "2007", genre = "Soundtrack",
        comment = "from the CD", lyrics = "line one\nline two",
    )

    @Test
    fun everyKindTakesNewTagsAndGivesThemBack() {
        val cover = bytes("cover.png")
        for (name in listOf("tone3.mp3", "tone4.mp3", "bare.mp3", "tone.flac", "front.m4a", "back.m4a")) {
            val f = song(name)
            SongTagFiles.write(f, full.copy(cover = cover))
            val got = SongTagFiles.read(f)
            assertEquals(name, full.copy(cover = cover), got)
            // Again, with less: what is emptied is gone and the rest stays.
            SongTagFiles.write(f, got.copy(lyrics = "", comment = "", cover = null, title = "New"))
            val less = SongTagFiles.read(f)
            assertEquals(name, "New", less.title)
            assertEquals(name, "Guru", less.album)
            assertEquals(name, "", less.lyrics)
            assertNull(name, less.cover)
            // To check with other programs' eyes: set STRATA_SONGS to a folder.
            System.getenv("STRATA_SONGS")?.let { out ->
                SongTagFiles.write(f, full.copy(cover = cover))
                f.copyTo(File(out, name), overwrite = true)
            }
            assertEquals("nothing is left beside the song", 1, tmp.root.listFiles()!!.count { name in it.name || it.name.startsWith(".strata") })
        }
    }

    @Test
    fun readsWhatOtherProgramsWrote() {
        val mp3 = SongTagFiles.read(song("tone3.mp3"))
        assertEquals(listOf("Alt", "Café", "2/9", "2019"), listOf(mp3.title, mp3.artist, mp3.track, mp3.year))
        for (name in listOf("tone4.mp3", "tone.flac", "front.m4a")) assertEquals(name, "Alt", SongTagFiles.read(song(name)).title)
    }

    @Test
    fun keepsWhatItDoesNotKnow() {
        for (name in listOf("tone3.mp3", "tone4.mp3", "tone.flac", "front.m4a")) {
            val f = song(name)
            SongTagFiles.write(f, SongTagFiles.read(f).copy(artist = "Someone"))
            assertTrue(name, f.readBytes().toString(Charsets.ISO_8859_1).replace("\u0000", "").contains("Keeper"))
        }
        // An unchanged date keeps its month and day.
        val f = song("tone4.mp3")
        SongTagFiles.write(f, SongTagFiles.read(f).copy(artist = "Someone"))
        assertTrue(f.readBytes().toString(Charsets.ISO_8859_1).contains("2019-05-06"))
    }

    @Test
    fun leavesOtherFilesAlone() {
        val f = File(tmp.root, "notes.mp3").apply { writeText("this is not a song at all") }
        assertTrue(runCatching { SongTagFiles.write(f, full) }.exceptionOrNull() is FileSystemException)
        assertEquals("this is not a song at all", f.readText())
        val cut = File(tmp.root, "cut.m4a").apply { writeBytes(bytes("front.m4a").copyOf(900)) }
        assertTrue(runCatching { SongTagFiles.write(cut, full) }.isFailure)
        assertArrayEquals(bytes("front.m4a").copyOf(900), cut.readBytes())
    }

    @Test
    fun timedLyrics() {
        val lines = Lyrics.timed("[ti:x]\n[00:12.50]one\n[00:05]zero\n[00:20.1][01:00.123]again\nno time")
        assertEquals(listOf(5000L to "zero", 12500L to "one", 20100L to "again", 60123L to "again"), lines)
        assertEquals(-1, Lyrics.at(lines, 10))
        assertEquals(1, Lyrics.at(lines, 13000))
        assertTrue(Lyrics.timed("just words").isEmpty())
    }
}

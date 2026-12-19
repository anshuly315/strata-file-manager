package app.strata.vfs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SourceGroupsTest {
    @get:Rule val tmp = TemporaryFolder()
    private fun e(name: String) = FileEntry("/x/$name", name, false, 1, 0)

    @Test fun foldersSayWhatFilesAreFor() {
        assertEquals(SourceGroup.VOICE, SourceGroups.groupOf("WhatsApp Voice Notes/202651", e("PTT-1.opus")))
        assertEquals(SourceGroup.STICKERS, SourceGroups.groupOf("WhatsApp Stickers", e("a.webp")))
        assertEquals(SourceGroup.STATUS, SourceGroups.groupOf(".Statuses", e("b.mp4")))
        assertEquals(SourceGroup.WALLPAPERS, SourceGroups.groupOf("WallPaper", e("w.jpg")))
        assertEquals(SourceGroup.GIFS, SourceGroups.groupOf("WhatsApp Animated Gifs", e("g.mp4")))
        assertEquals(SourceGroup.IMAGES, SourceGroups.groupOf("WhatsApp Images/Sent", e("i.jpg")))
        assertEquals(SourceGroup.DOCUMENTS, SourceGroups.groupOf("Telegram Documents", e("d.pdf")))
        assertEquals(SourceGroup.AUDIO, SourceGroups.groupOf("Telegram Audio", e("song.mp3")))
        assertNull(SourceGroups.groupOf("WhatsApp Images", e(".nomedia")))
    }

    @Test fun scansAndSkipsHousekeeping() {
        val root = tmp.newFolder("Media")
        fun put(path: String) = File(root, path).apply { parentFile.mkdirs(); writeText("x") }
        put("WhatsApp Images/a.jpg"); put("WhatsApp Images/Sent/b.jpg"); put("WhatsApp Images/.nomedia")
        put("WhatsApp Voice Notes/1/PTT.opus"); put("WhatsApp Video/v.mp4"); put("Databases/msgstore.db")
        val shelves = SourceGroups.scan(root).associate { it.group to it.files.size }
        assertEquals(mapOf(SourceGroup.IMAGES to 2, SourceGroup.VIDEOS to 1, SourceGroup.VOICE to 1), shelves)
    }
}

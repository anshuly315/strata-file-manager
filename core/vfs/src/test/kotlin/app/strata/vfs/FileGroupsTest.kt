package app.strata.vfs

import org.junit.Assert.assertEquals
import org.junit.Test

class FileGroupsTest {
    private fun f(name: String) = FileEntry("/s/$name", name, false, 10, 0)

    @Test fun documentsAreGroupedByWhatTheyAre() {
        val files = listOf("a.pdf", "b.PDF", "c.docx", "d.xlsx", "e.csv", "f.txt", "g.epub", "h.xyz").map(::f)
        val groups = TypeGroups.groups(Category.DOCUMENTS, files)
        assertEquals(listOf("PDF" to 2, "Sheets" to 2, "E-books" to 1, "Text" to 1, "Word" to 1, "Other" to 1), groups.map { it.label to it.count })
        assertEquals(listOf("a.pdf", "b.PDF"), TypeGroups.filter(Category.DOCUMENTS, files, groups, "PDF").map { it.name })
        assertEquals(listOf("h.xyz"), TypeGroups.filter(Category.DOCUMENTS, files, groups, "Other").map { it.name })
    }

    @Test fun otherCategoriesGoByFormatAndTheRareOnesAreOther() {
        val names = listOf("a.zip", "b.zip", "z.zip", "c.rar", "d.7z", "e.tar", "f.gz", "g.tgz", "h.xz", "i.bz2", "j.zst", "k.lz4", "noext")
        val files = names.map(::f)
        val groups = TypeGroups.groups(Category.ARCHIVES, files)
        assertEquals("ZIP", groups.first().label)
        assertEquals(2, groups.first { it.label == "GZ" }.count)
        assertEquals(8, groups.size) // seven formats and Other
        assertEquals(files.size, groups.sumOf { it.count })
        val other = TypeGroups.filter(Category.ARCHIVES, files, groups, "Other")
        assertEquals(groups.last().count, other.size)
    }

    @Test fun appSourcesAreTheFoldersThatExist() {
        val there = setOf("/s/DCIM/Camera", "/s/WhatsApp/Media", "/s/Pictures/Telegram", "/s/Android/media/org.telegram.messenger/Telegram")
        val found = AppSources.find("/s") { it in there }
        assertEquals(listOf("Camera", "WhatsApp", "Telegram"), found.map { it.label })
        assertEquals("/s/WhatsApp/Media", found[1].path)
        // The app's own folder comes before the older places.
        assertEquals("/s/Android/media/org.telegram.messenger/Telegram", found[2].path)
        assertEquals("org.telegram.messenger", found[2].packageName)
    }

    @Test fun aFolderInsideAnAppsSpaceKnowsItsApp() {
        assertEquals("com.whatsapp", AppSources.packageIn("/s/Android/media/com.whatsapp/WhatsApp/Media"))
        assertEquals("org.x.y", AppSources.packageIn("/s/Android/data/org.x.y"))
        assertEquals(null, AppSources.packageIn("/s/Android/media"))
        assertEquals(null, AppSources.packageIn("/s/Pictures/Android/notes"))
        assertEquals(null, AppSources.packageIn("/s/DCIM/Camera"))
    }

    @Test fun rowsAreKeptEven() {
        fun sizes(n: Int) = AppSources.evenRows((1..n).toList(), 4).map { it.size }
        assertEquals(emptyList<Int>(), sizes(0))
        assertEquals(listOf(3), sizes(3))
        assertEquals(listOf(3, 2), sizes(5))
        assertEquals(listOf(4, 3), sizes(7))
        assertEquals(listOf(4, 4), sizes(8))
        assertEquals(listOf(3, 3, 3), sizes(9))
        assertEquals((1..10).toList(), AppSources.evenRows((1..10).toList(), 4).flatten())
    }
}

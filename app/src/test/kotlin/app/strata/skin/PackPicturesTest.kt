package app.strata.skin

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PackPicturesTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun `packs taken out of Strata leave the phone too, the others stay`() {
        for (pack in listOf("windows", "mit-1ebd6269b172", "mit-72ef7c5c53da", "mit-78f9b1f4f941")) {
            File(folder.newFolder(pack), "folder.webp").writeText("x")
        }
        PackPictures.dropRemoved(folder.root)
        assertEquals(setOf("windows", "mit-1ebd6269b172"), folder.root.list()!!.toSet())
        PackPictures.dropRemoved(File(folder.root, "never made"))
    }
}

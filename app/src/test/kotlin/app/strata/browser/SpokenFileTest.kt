package app.strata.browser

import app.strata.vfs.FileEntry
import org.junit.Assert.assertEquals
import org.junit.Test

class SpokenFileTest {
    private val file = FileEntry("/s/Report part 2.pdf", "Report part 2.pdf", false, 10, 0)
    private val folder = FileEntry("/s/Trip", "Trip", true, 0, 0)

    @Test fun aFileIsItsWholeNameAndItsDetails() {
        assertEquals("Report part 2.pdf, 10 B, 3 May", spokenFile(file, "10 B, 3 May", null, pinned = false, kept = false))
    }

    @Test fun aFolderWithNothingElseToSayIsCalledOne() {
        assertEquals("Trip, folder", spokenFile(folder, null, null, pinned = false, kept = false))
        assertEquals("Trip, 12 items", spokenFile(folder, "12 items", null, pinned = false, kept = false))
    }

    @Test fun marksAndTagsThatOnlyTheEyeSawAreSaid() {
        val redAndBlue = (1 shl 0) or (1 shl 4)
        assertEquals("Trip, folder, Pinned to the top, Kept on this phone, tag Red, Blue", spokenFile(folder, "", redAndBlue, pinned = true, kept = true))
        assertEquals("Report part 2.pdf", spokenFile(file, null, 0, pinned = false, kept = false))
    }

    @Test fun aHiddenTypeIsStillSaid() {
        assertEquals("Report part 2, PDF", spokenFile(file, null, null, pinned = false, kept = false, name = "Report part 2"))
    }
}

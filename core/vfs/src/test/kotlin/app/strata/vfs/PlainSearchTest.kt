package app.strata.vfs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class PlainSearchTest {
    private val zone = ZoneOffset.UTC
    // Friday 11 December 2026, noon.
    private val now = LocalDate.of(2026, 12, 11).atTime(12, 0).toInstant(zone).toEpochMilli()
    private fun day(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d).atStartOfDay(zone).toInstant().toEpochMilli()
    private fun parse(text: String) = PlainSearch.parse(text, now, zone)!!

    @Test
    fun bigVideosFromLastWeek() {
        val p = parse("big videos from last week")
        assertTrue("mp4" in p.extensions!!)
        assertEquals(100L * 1024 * 1024, p.minSize)
        assertEquals(day(2026, 11, 30), p.modifiedAfter)
        assertEquals(day(2026, 12, 7), p.modifiedBefore)
        assertEquals(emptyList<String>(), p.words)
        assertEquals(listOf("Videos", "100 MB or more", "Last week"), p.labels)
    }

    @Test
    fun pdfsInDownloadsOverASize() {
        val p = parse("PDFs in downloads over 2.5 mb")
        assertEquals(setOf("pdf"), p.extensions)
        assertEquals("Download", p.folder)
        assertEquals((2.5 * 1024 * 1024).toLong(), p.minSize)
        assertTrue(p.words.isEmpty())
    }

    @Test
    fun namesStayAsWords() {
        val p = parse("invoice march")
        assertEquals(listOf("invoice"), p.words)
        assertEquals(day(2026, 3, 1), p.modifiedAfter)
        assertEquals(day(2026, 4, 1), p.modifiedBefore)
        val plain = parse("holiday notes")
        // "notes" is understood as text files.
        assertEquals(listOf("holiday"), plain.words)
        assertFalse(parse("report").understood)
    }

    @Test
    fun timesAndSizes() {
        assertEquals(day(2026, 12, 10), parse("photos yesterday").modifiedAfter)
        assertEquals(now - 3 * 86_400_000L, parse("songs from the last 3 days").modifiedAfter)
        assertEquals(now - 2L * 365 * 86_400_000L, parse("apks older than 2 years").modifiedBefore)
        assertEquals(day(2024, 1, 1), parse("zips in 2024").modifiedAfter)
        assertEquals(day(2025, 1, 1), parse("zips in 2024").modifiedBefore)
        assertEquals(500L * 1024, parse("images under 500kb").maxSize)
        assertEquals(1024L * 1024 * 1024, parse("files at least 1 gb").minSize)
        assertEquals(day(2026, 12, 1), parse("music december").modifiedAfter)
        // A month still to come this year means last year's.
        val inMarch = LocalDate.of(2026, 3, 5).atStartOfDay(zone).toInstant().toEpochMilli()
        assertEquals(day(2025, 12, 1), PlainSearch.parse("music in december", inMarch, zone)!!.modifiedAfter)
        assertEquals(setOf("mp4"), parse("mp4 files").extensions)
        assertEquals(setOf("heic"), parse(".heic").extensions)
        assertTrue(parse("word documents").extensions!!.contains("docx"))
        assertEquals(listOf("word"), parse("word").words)
    }

    @Test
    fun queryMatchesWhatWasAskedFor() {
        val q = parse("big videos in camera").toQuery(includeHidden = false)
        val big = 200L * 1024 * 1024
        fun f(path: String, size: Long, dir: Boolean = false) =
            FileEntry(path, path.substringAfterLast('/'), isDirectory = dir, size = size, lastModified = now)
        assertTrue(q.matches(f("/s/DCIM/Camera/a.mp4", big)))
        assertFalse(q.matches(f("/s/DCIM/Camera/a.mp4", 10)))
        assertFalse(q.matches(f("/s/Movies/a.mp4", big)))
        assertFalse(q.matches(f("/s/DCIM/Camera/a.jpg", big)))
        assertFalse(q.matches(f("/s/DCIM/Camera/sub", 0, dir = true)))
        assertNull(PlainSearch.parse("  "))
    }
}

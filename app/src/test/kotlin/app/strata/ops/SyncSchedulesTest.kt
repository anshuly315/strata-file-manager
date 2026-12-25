package app.strata.ops

import app.strata.vfs.SyncMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncSchedulesTest {
    /** One entry that can't be read must not take the other schedules with it. (Second audit, L3.) */
    @Test
    fun oneBadScheduleDoesNotTakeTheOthers() {
        val text = """[
            {"id":1,"here":"/a","there":"/b","mode":"MIRROR","every":24,"wifi":true,"charging":false,"last":5000000000,"result":"3 copied","kind":"SYNC","older":0,"keep":0},
            {"id":2,"here":"/a"},
            "nonsense",
            {"id":3,"here":"/a","there":"/c","every":6,"kind":"SOMETHING_NEWER"},
            {"id":4,"here":"/d","there":"/e","mode":"ONE_WAY","every":168,"kind":"MOVE","older":30}
        ]"""
        val got = SyncSchedules.read(text)
        assertEquals(listOf(1, 4), got.map { it.id })
        assertEquals(SyncSchedule(1, "/a", "/b", SyncMode.MIRROR, 24, wifiOnly = true, lastRun = 5_000_000_000, lastResult = "3 copied"), got[0])
        assertEquals(TaskKind.MOVE, got[1].kind)
        assertEquals(30, got[1].olderDays)
        assertTrue(SyncSchedules.read("not a list").isEmpty())
    }

    /** A task Android had dropped starts as soon as it is given back; one that has just run must not run again. */
    @Test
    fun aTaskGivenBackWaitsWhenItHasJustRun() {
        val hour = 3_600_000L
        val now = 1_000 * hour
        assertTrue("never ran", SyncSchedules.isDue(0, 24, now))
        assertEquals(false, SyncSchedules.isDue(now - hour, 24, now))
        assertEquals(false, SyncSchedules.isDue(now - 11 * hour, 24, now))
        assertTrue("half its time has passed", SyncSchedules.isDue(now - 12 * hour, 24, now))
        assertTrue("missed for days", SyncSchedules.isDue(now - 90 * hour, 24, now))
        assertTrue("the clock was set back", SyncSchedules.isDue(now + 5 * hour, 24, now))
        assertTrue(SyncSchedules.isAskedFor(7_000_001))
        assertEquals(false, SyncSchedules.isAskedFor(7_001))
    }
}

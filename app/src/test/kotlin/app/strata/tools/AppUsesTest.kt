package app.strata.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUsesTest {
    private val day = 24 * 3600_000L
    private val now = 20_000 * day

    @Test fun `an app counts as unused after thirty days without use or update`() {
        assertTrue(AppUses.unused(now - 31 * day, now - 400 * day, now))
        assertFalse(AppUses.unused(now - 29 * day, now - 400 * day, now))
        assertFalse("just installed, never opened", AppUses.unused(0, now - 3 * day, now))
        assertTrue("installed long ago, no use on record", AppUses.unused(0, now - 90 * day, now))
    }

    @Test fun `the last use is told in plain words`() {
        assertEquals("No use on record", AppUses.words(0, now))
        assertEquals("Used today", AppUses.words(now - 1000, now))
        assertEquals("Used yesterday", AppUses.words(now - day, now))
        assertEquals("Used 12 days ago", AppUses.words(now - 12 * day, now))
        assertEquals("Used 5 months ago", AppUses.words(now - 155 * day, now))
        assertEquals("Used 2 years ago", AppUses.words(now - 731 * day, now))
    }
}

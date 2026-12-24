package app.strata.ops

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutomationTest {
    @Test fun `only the right secret is taken`() {
        assertTrue(Automation.fits("abc", "abc"))
        assertFalse(Automation.fits(null, "abc"))
        assertFalse(Automation.fits("", "abc"))
        assertFalse(Automation.fits("abd", "abc"))
    }

    @Test fun `both kinds of job lead back to their task`() {
        assertEquals(3, SyncSchedules.idOf(7_003))
        assertEquals(3, SyncSchedules.idOf(7_000_003))
    }
}

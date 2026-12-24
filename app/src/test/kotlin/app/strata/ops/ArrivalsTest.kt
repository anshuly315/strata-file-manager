package app.strata.ops

import org.junit.Assert.assertEquals
import org.junit.Test

class ArrivalsTest {
    @Test fun `only new, finished files in the chosen places are told about`() {
        val found = listOf(
            Arrivals.Found(1, "a.pdf", "Download/"), Arrivals.Found(2, "b.pdf", "Download/Sub/"), Arrivals.Found(3, "c.pdf.crdownload", "Download/"),
            Arrivals.Found(4, ".hidden", "Download/"), Arrivals.Found(5, "d.jpg", "DCIM/Camera/"), Arrivals.Found(6, "told.pdf", "Download/"),
        )
        assertEquals(listOf(1L, 2L), Arrivals.fresh(found, setOf(ArrivalPlace.DOWNLOADS), setOf(6L)).map { it.id })
    }
}

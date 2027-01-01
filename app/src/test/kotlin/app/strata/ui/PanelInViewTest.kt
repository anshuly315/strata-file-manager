package app.strata.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class PanelInViewTest {
    @Test fun `it follows the panel from closed to open`() {
        assertEquals(0f, panelInView(-264f, 264f))
        assertEquals(0.5f, panelInView(-132f, 264f))
        assertEquals(1f, panelInView(0f, 264f))
    }

    @Test fun `the page is still before the panel has a place and when it is pulled too far`() {
        assertEquals(0f, panelInView(Float.NaN, 264f))
        assertEquals(0f, panelInView(-360f, 264f))
        assertEquals(1f, panelInView(20f, 264f))
        assertEquals(0f, panelInView(0f, 0f))
    }
}

package app.strata.browser

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShortcutTest {
    @Test fun `no two shortcuts share their keys`() = assertEquals(Shortcut.entries.size, Shortcut.entries.map { it.key to it.held }.toSet().size)

    @Test fun `the held keys must match exactly`() {
        assertEquals(Shortcut.NEW_TAB, Shortcut.of(KeyEvent.KEYCODE_T, ctrl = true, shift = false, alt = false))
        assertEquals(Shortcut.REOPEN_TAB, Shortcut.of(KeyEvent.KEYCODE_T, ctrl = true, shift = true, alt = false))
        assertNull(Shortcut.of(KeyEvent.KEYCODE_T, ctrl = false, shift = false, alt = false))
        assertNull(Shortcut.of(KeyEvent.KEYCODE_FORWARD_DEL, ctrl = false, shift = true, alt = false))
    }
}

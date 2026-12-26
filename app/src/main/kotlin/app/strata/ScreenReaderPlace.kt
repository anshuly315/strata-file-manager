package app.strata

import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.compose.ui.AndroidComposeUiFlags
import androidx.compose.ui.ExperimentalComposeUiApi

/**
 * Keeps a screen reader's place in a list that scrolls.
 *
 * After every scroll Compose (seen in 1.13.0 and 1.13.1) announces that the reader's focus is where the KEYBOARD's
 * focus is, unless the screen was touched last. TalkBack believes it: stepping through a folder with a keyboard, it
 * fell from the last row on the screen back to the title bar and never reached the rest. With fingers alone it did not.
 * The announcement is meant for magnifiers that follow the keyboard, so it is held back only while a reader is on.
 *
 * When a newer Compose no longer has this flag, walk a long folder with TalkBack and a keyboard before removing this.
 */
object ScreenReaderPlace {
    private var watching = false

    /** Call before the first screen is drawn. Safe to call from every activity. */
    fun watch(context: Context) {
        if (watching) return
        val manager = context.applicationContext.getSystemService(AccessibilityManager::class.java) ?: return
        watching = true
        reader(manager.isTouchExplorationEnabled)
        manager.addTouchExplorationStateChangeListener { on -> reader(on) }
    }

    @OptIn(ExperimentalComposeUiApi::class)
    internal fun reader(on: Boolean) {
        AndroidComposeUiFlags.isScrollAccessibilityFocusEventEnabled = !on
    }
}

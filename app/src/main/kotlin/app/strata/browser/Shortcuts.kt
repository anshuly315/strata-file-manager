package app.strata.browser

import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.KeyboardShortcutInfo

/** What a real keyboard can do in the file list, with the keys most file managers on a computer use. */
enum class Shortcut(val label: String, val key: Int, val held: Int = 0) {
    COPY("Copy", KeyEvent.KEYCODE_C, KeyEvent.META_CTRL_ON),
    CUT("Move", KeyEvent.KEYCODE_X, KeyEvent.META_CTRL_ON),
    PASTE("Paste", KeyEvent.KEYCODE_V, KeyEvent.META_CTRL_ON),
    UNDO("Undo the last change", KeyEvent.KEYCODE_Z, KeyEvent.META_CTRL_ON),
    SELECT_ALL("Select all", KeyEvent.KEYCODE_A, KeyEvent.META_CTRL_ON),
    RENAME("Rename", KeyEvent.KEYCODE_F2),
    DELETE("Delete", KeyEvent.KEYCODE_FORWARD_DEL),
    PROPERTIES("Details", KeyEvent.KEYCODE_ENTER, KeyEvent.META_ALT_ON),
    NEW_FOLDER("New folder", KeyEvent.KEYCODE_N, KeyEvent.META_CTRL_ON or KeyEvent.META_SHIFT_ON),
    SEARCH("Search", KeyEvent.KEYCODE_F, KeyEvent.META_CTRL_ON),
    GO_TO("Go to a folder", KeyEvent.KEYCODE_L, KeyEvent.META_CTRL_ON),
    HIDDEN("Show or hide hidden files", KeyEvent.KEYCODE_H, KeyEvent.META_CTRL_ON),
    REFRESH("Refresh", KeyEvent.KEYCODE_F5),
    UP("Folder above", KeyEvent.KEYCODE_DPAD_UP, KeyEvent.META_ALT_ON),
    BACK("Back", KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.META_ALT_ON),
    FORWARD("Forward", KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.META_ALT_ON),
    NEW_TAB("New tab", KeyEvent.KEYCODE_T, KeyEvent.META_CTRL_ON),
    CLOSE_TAB("Close tab", KeyEvent.KEYCODE_W, KeyEvent.META_CTRL_ON),
    REOPEN_TAB("Open the closed tab again", KeyEvent.KEYCODE_T, KeyEvent.META_CTRL_ON or KeyEvent.META_SHIFT_ON),
    NEXT_TAB("Next tab", KeyEvent.KEYCODE_TAB, KeyEvent.META_CTRL_ON),
    LEAVE("Clear the selection", KeyEvent.KEYCODE_ESCAPE),
    ;

    companion object {
        fun of(key: Int, ctrl: Boolean, shift: Boolean, alt: Boolean): Shortcut? {
            val held = (if (ctrl) KeyEvent.META_CTRL_ON else 0) or (if (shift) KeyEvent.META_SHIFT_ON else 0) or (if (alt) KeyEvent.META_ALT_ON else 0)
            return entries.firstOrNull { it.key == key && it.held == held }
        }
    }
}

/** Keys nothing on the screen wanted come here from the activity; the file list answers while it is showing. */
object Shortcuts {
    var answer: ((Shortcut) -> Boolean)? = null

    fun onKey(event: KeyEvent): Boolean {
        if (event.repeatCount > 0) return false
        val shortcut = Shortcut.of(event.keyCode, event.isCtrlPressed, event.isShiftPressed, event.isAltPressed) ?: return false
        return answer?.invoke(shortcut) == true
    }

    /** For Android's own list of shortcuts, shown with the Windows or Command key and "/". */
    fun list(): KeyboardShortcutGroup = KeyboardShortcutGroup("Files", Shortcut.entries.map { KeyboardShortcutInfo(it.label, it.key, it.held) })
}

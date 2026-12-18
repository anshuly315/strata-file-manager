package app.strata.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * How much room the window gives, by Material's three widths: a phone held upright, a folded-open phone or
 * small tablet, and a tablet or a phone on its side. The window, not the screen: half of a split screen counts
 * as what it is.
 */
enum class WindowClass {
    COMPACT, MEDIUM, EXPANDED;

    companion object {
        fun of(width: Dp): WindowClass = when {
            width < 600.dp -> COMPACT
            width < 840.dp -> MEDIUM
            else -> EXPANDED
        }
    }
}

/** When the browser shows two panes. */
enum class PaneChoice(val label: String, val note: String) {
    AUTO("Automatic", "Two panes when the window is wide enough: tablets, unfolded phones, a phone on its side"),
    ALWAYS("Always", "Two panes on every screen; on a narrow one they sit one above the other"),
    NEVER("Never", "One pane on every screen");

    /** Whether two panes show in a window of this size. */
    fun twoPanes(window: WindowClass): Boolean = when (this) {
        AUTO -> window != WindowClass.COMPACT
        ALWAYS -> true
        NEVER -> false
    }

    fun next(): PaneChoice = entries[(ordinal + 1) % entries.size]
}

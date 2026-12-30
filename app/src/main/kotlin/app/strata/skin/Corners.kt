package app.strata.skin

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * How round the small parts of a screen are: as round as suits their size, but never rounder than the skin's own cards,
 * so in a square skin a row, a highlight and a panel are square too. Cards themselves take the skin's corner as it is
 * (see [skinCard]).
 */
enum class Corner(private val most: Int) {
    /** Pictures side by side, edge to edge. */
    TINY(4),
    /** Words that can be tapped, keys, steps of the path. */
    SMALL(8),
    /** Rows, fields and small badges. */
    ROW(12),
    /** Tiles, pictures and previews. */
    TILE(16),
    /** Parts as large as a card: a section of the side panel, a floating bar. */
    PANEL(24);

    /** The corner in dp where the skin's cards have [card]. */
    fun within(card: Int): Int = card.coerceIn(0, most)

    val size: Dp @Composable @ReadOnlyComposable get() = within(LocalSkin.current.skin.shape.card).dp
    val shape: RoundedCornerShape @Composable @ReadOnlyComposable get() = RoundedCornerShape(size)
}

/** Below this corner on its buttons a skin counts as sharp-cornered, and its pills are not round either. */
private const val SHARP = 8

/** Whether [button], a skin's corner for buttons, belongs to a sharp-cornered skin. */
internal fun sharpCorners(button: Int): Boolean = button < SHARP

/** A pill: the open tab, a chosen place, a chip. A sharp-cornered skin gives it the corners of its buttons. */
val pillShape: RoundedCornerShape
    @Composable @ReadOnlyComposable get() = LocalSkin.current.skin.shape.button.let {
        if (sharpCorners(it)) RoundedCornerShape(it.coerceAtLeast(0).dp) else RoundedCornerShape(50)
    }

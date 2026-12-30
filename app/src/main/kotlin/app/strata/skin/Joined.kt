package app.strata.skin

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/*
 * Joined lists: each row on its own surface, rounded big on the outside of the list and small
 * between rows, a small gap apart. This is the look of the lists in Lede
 * (https://github.com/anshuly315/Lede, GPL-3.0, brief/ui/Groups.kt, which came from Brief You),
 * with the outer corner taken from the skin instead of being fixed.
 */
object Joined {
    /** The space between two rows. */
    val Gap = 3.dp

    /** True when this skin's plain rows are drawn joined: not for card rows, lined rows or sharp-cornered skins. */
    fun on(skin: Skin): Boolean =
        skin.layout.rowJoined && !skin.layout.rowCards && !skin.layout.dividers && skin.shape.card >= 8

    /** The shape of row [index] of [count]. [card] is the skin's card corner; [small] is for short rows. */
    fun shape(index: Int, count: Int, card: Int, small: Boolean = false): RoundedCornerShape {
        val outer = (if (small) card.coerceAtMost(16) else card.coerceAtMost(28)).coerceAtLeast(0).dp
        // A square skin's rows are square all round.
        val inner = minOf(if (small) 4.dp else 6.dp, outer)
        val top = if (index == 0) outer else inner
        val bottom = if (index == count - 1) outer else inner
        return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
    }
}

/** The surface of one row of a joined list: the skin's card colour in the row's [shape]. */
@Composable
fun Modifier.joinedRow(shape: Shape): Modifier {
    val active = LocalSkin.current
    return clip(shape).background(active.colors.card.copy(alpha = active.skin.surface.cardOpacity))
}

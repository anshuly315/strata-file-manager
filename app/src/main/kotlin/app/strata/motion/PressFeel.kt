package app.strata.motion

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp

/*
 * From Lede (https://github.com/anshuly315/Lede, GPL-3.0), brief/ui/PressFeel.kt, which grew out of
 * Brief You and Read You. Changed for Strata: the bounce comes from the skin's motion, and the
 * cookie turn and banner helpers are left out.
 */

/**
 * The press feel for any tile: while held it squeezes a little and its corners tighten; let go, it
 * springs back a little past its size. Pass [interaction] to the tile's clickable, use [corner] for
 * its shape and [squeeze] on the tile.
 */
@Stable
class PressFeel internal constructor(
    val interaction: MutableInteractionSource,
    private val cornerState: State<Dp>,
    private val scaleState: State<Float>,
    private val progressState: State<Float>,
) {
    val corner: Dp get() = cornerState.value

    /** 0 at rest, 1 while held (springing a little past on the way back): for anything else that moves with the press. */
    val progress: Float get() = progressState.value

    /** The squeeze, for a graphicsLayer. */
    val scale: Float get() = scaleState.value
}

/** Squeezes the tile with its [press]. */
fun Modifier.squeeze(press: PressFeel): Modifier = graphicsLayer {
    scaleX = press.scale
    scaleY = press.scale
}

/**
 * [rest] and [held] are the tile's corners. [squeezeTo] is the size while held: 96%, or a gentler
 * 98% for big cards and full-width rows.
 */
@Composable
fun rememberPressFeel(rest: Dp, held: Dp = rest, squeezeTo: Float = 0.96f): PressFeel {
    val motion = LocalMotion.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val on = pressed && motion.enabled
    val scale = animateFloatAsState(if (on) squeezeTo else 1f, motion.press(), label = "press size")
    val corner = animateDpAsState(if (on) held else rest, motion.press(), label = "press corner")
    val progress = animateFloatAsState(if (on) 1f else 0f, motion.press(), label = "press progress")
    return remember(interaction) { PressFeel(interaction, corner, scale, progress) }
}

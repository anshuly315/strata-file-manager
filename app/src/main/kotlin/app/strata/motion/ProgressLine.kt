package app.strata.motion

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.progressSemantics
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import app.strata.skin.LocalSkin
import app.strata.skin.ProgressBars
import app.strata.skin.StorageBar
import app.strata.skin.progressBars
import androidx.compose.ui.unit.dp

/**
 * The line that shows how far a copy, a download or any other long job has got. [fraction] is 0..1, or null
 * while the amount of work isn't known. It glides between updates instead of jumping. It is drawn as the skin draws its bars:
 * solid, in blocks, or as a wave that keeps moving while work is under way. A skin that leaves it open has the wave with
 * expressive motion. Blocks can't say "no idea yet", so until the amount is known their line is the plain one.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ProgressLine(fraction: Float?, color: Color, trackColor: Color, modifier: Modifier = Modifier) {
    val motion = LocalMotion.current
    val skin = LocalSkin.current.skin
    val style = if (skin.layout.progress == null && motion.expressive) ProgressBars.WAVY else skin.progressBars
    val wavy = style == ProgressBars.WAVY && motion.enabled
    if (fraction == null) {
        if (wavy) {
            LinearWavyProgressIndicator(modifier = modifier, color = color, trackColor = trackColor)
        } else {
            LinearProgressIndicator(modifier = modifier, color = color, trackColor = trackColor)
        }
        return
    }
    val shown by animateFloatAsState(fraction.coerceIn(0f, 1f), motion.effect(300), label = "progress")
    if (style == ProgressBars.BLOCKS) {
        // TalkBack hears the share, as from Material's own bars.
        StorageBar(listOf(shown to color), trackColor, color, modifier.progressSemantics(shown), height = 8.dp, style = style)
    } else if (wavy) {
        LinearWavyProgressIndicator(progress = { shown }, modifier = modifier, color = color, trackColor = trackColor)
    } else {
        LinearProgressIndicator(progress = { shown }, modifier = modifier, color = color, trackColor = trackColor)
    }
}

package app.strata.motion

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

/**
 * The line that shows how far a copy, a download or any other long job has got. [fraction] is 0..1, or null
 * while the amount of work isn't known. It glides between updates instead of jumping. With expressive motion
 * the line is a wave that keeps moving while work is under way; with subtle or no motion it is the plain bar.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ProgressLine(fraction: Float?, color: Color, trackColor: Color, modifier: Modifier = Modifier) {
    val motion = LocalMotion.current
    if (fraction == null) {
        if (motion.expressive) {
            LinearWavyProgressIndicator(modifier = modifier, color = color, trackColor = trackColor)
        } else {
            LinearProgressIndicator(modifier = modifier, color = color, trackColor = trackColor)
        }
        return
    }
    val shown by animateFloatAsState(fraction.coerceIn(0f, 1f), motion.effect(300), label = "progress")
    if (motion.expressive) {
        LinearWavyProgressIndicator(progress = { shown }, modifier = modifier, color = color, trackColor = trackColor)
    } else {
        LinearProgressIndicator(progress = { shown }, modifier = modifier, color = color, trackColor = trackColor)
    }
}

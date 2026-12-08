package app.strata.motion

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow

/*
 * Text that rolls to its new words: the new line rises in from below while the old one leaves
 * upward. From Lede (https://github.com/anshuly315/Lede, GPL-3.0), ui/component/base/AnimatedText.kt,
 * which comes from Read You. Changed for Strata: trimmed to the parameters used here, the timing
 * follows the skin's motion, and nothing moves when motion is off.
 */
@Composable
fun AnimatedText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    maxLines: Int = Int.MAX_VALUE,
    style: TextStyle = LocalTextStyle.current,
) {
    val motion = LocalMotion.current
    if (!motion.enabled) {
        Text(text, modifier, color = color, overflow = overflow, maxLines = maxLines, style = style)
        return
    }
    val duration = motion.millis(200)
    AnimatedContent(
        targetState = text,
        transitionSpec = {
            (slideInVertically(tween(duration, easing = FastOutSlowInEasing)) { height -> height } + fadeIn(tween(duration))) togetherWith
                (slideOutVertically(tween(duration, easing = FastOutSlowInEasing)) { height -> -height } +
                    fadeOut(tween(duration, easing = FastOutSlowInEasing)))
        },
        label = "text",
    ) { target ->
        Text(target, modifier, color = color, overflow = overflow, maxLines = maxLines, style = style)
    }
}

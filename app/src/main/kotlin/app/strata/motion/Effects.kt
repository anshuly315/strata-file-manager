package app.strata.motion

import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import app.strata.skin.LocalSkin
import app.strata.skin.toShape
import kotlinx.coroutines.delay

/*
 * Small effects written for Strata after patterns in the fantastic-ios-animation list and
 * YouXianMing's Animations demos: a shake for a wrong entry, a pop for something that appears,
 * and shimmering placeholder rows while a folder loads.
 */

/** Shakes sideways each time [trigger] goes up: "no, not that". */
@Composable
fun Modifier.shake(trigger: Int): Modifier {
    val motion = LocalMotion.current
    val offset = remember { Animatable(0f) }
    LaunchedEffect(trigger) {
        if (trigger > 0 && motion.enabled) {
            offset.snapTo(0f)
            offset.animateTo(
                0f,
                keyframes {
                    durationMillis = motion.millis(420)
                    -10f at durationMillis * 1 / 8
                    9f at durationMillis * 2 / 8
                    -7f at durationMillis * 3 / 8
                    5f at durationMillis * 4 / 8
                    -3f at durationMillis * 5 / 8
                    2f at durationMillis * 6 / 8
                    0f at durationMillis
                },
            )
        }
    }
    return graphicsLayer { translationX = offset.value.dp.toPx() }
}

/** Grows and fades in once, when it first shows. */
@Composable
fun Modifier.popIn(): Modifier {
    val motion = LocalMotion.current
    if (!motion.enabled) return this
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, motion.spatial()) }
    return graphicsLayer {
        val p = progress.value
        alpha = p.coerceIn(0f, 1f)
        val size = 0.9f + 0.1f * p
        scaleX = size
        scaleY = size
    }
}

/**
 * Placeholder rows in the shape of the file list, shown while a folder loads. They wait [afterMillis]
 * first, so quick folders never flash them, then breathe in a slow wave from the top row down.
 */
@Composable
fun LoadingRows(modifier: Modifier = Modifier, rows: Int = 7, afterMillis: Long = 200) {
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(afterMillis)
        show = true
    }
    if (!show) return
    val active = LocalSkin.current
    val motion = LocalMotion.current
    val layout = active.skin.layout
    val tone = active.colors.textSecondary
    val wave = if (motion.enabled) {
        val transition = rememberInfiniteTransition(label = "loading")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(motion.millis(1300), easing = LinearEasing), RepeatMode.Restart),
            label = "wave",
        )
    } else {
        null
    }
    val iconBox = (layout.rowHeight - 24).coerceIn(28, 48).dp
    val iconShape = remember(layout.iconShape, active.skin.shape.thumbnail) {
        layout.iconShape.toShape(active.skin.shape.thumbnail.dp)
    }
    val bar = RoundedCornerShape(50)
    Column(modifier.fillMaxWidth().popIn(), verticalArrangement = Arrangement.spacedBy(if (layout.rowCards) 8.dp else 0.dp)) {
        repeat(rows) { row ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(layout.rowHeight.dp)
                    .padding(horizontal = 16.dp)
                    .graphicsLayer {
                        // Each row is a beat behind the one above it; lower rows are fainter.
                        val phase = ((wave?.value ?: 0.5f) - row * 0.09f).mod(1f)
                        val pulse = 1f - kotlin.math.abs(phase - 0.5f) * 2f
                        alpha = (0.10f + 0.16f * pulse) * (1f - row * 0.09f).coerceAtLeast(0.2f)
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(iconBox).clip(iconShape).background(tone))
                Spacer(Modifier.width(16.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.fillMaxWidth(0.35f + 0.4f * ((row * 37) % 10) / 10f).height(12.dp).clip(bar).background(tone))
                    Box(Modifier.width(96.dp).height(9.dp).clip(bar).background(tone))
                }
            }
        }
    }
}

/**
 * A dialog that pops in with the skin's motion (a small grow and fade, with a bounce when the skin
 * is springy) instead of just appearing. Takes what [AlertDialog] takes.
 */
@Composable
fun MovingDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        // A tall dialog shrinks to the room above the keyboard, so its buttons are never behind it.
        modifier = modifier.safeDrawingPadding().popIn(),
        dismissButton = dismissButton,
        icon = icon,
        title = title,
        text = text,
        properties = DialogProperties(decorFitsSystemWindows = false),
    )
}

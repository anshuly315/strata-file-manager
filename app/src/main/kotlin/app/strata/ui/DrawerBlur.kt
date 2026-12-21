package app.strata.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.unit.dp

/**
 * Softly blurs the screen behind the side panel while it is open or opening, so the panel stands out.
 * On phones older than Android 12 (which cannot blur) it does nothing and the usual dimming remains.
 */
@Composable
fun Modifier.blurBehind(drawer: DrawerState): Modifier {
    val radius by animateDpAsState(
        targetValue = if (drawer.targetValue == DrawerValue.Open) 14.dp else 0.dp,
        animationSpec = tween(durationMillis = 220),
        label = "drawer blur",
    )
    return if (radius.value > 0.1f) blur(radius, BlurredEdgeTreatment.Unbounded) else this
}

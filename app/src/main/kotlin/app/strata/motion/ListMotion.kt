package app.strata.motion

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * The moment a folder's files first show. Rows drawn within [WINDOW_MS] of it rise in one after
 * another; rows that come in later (by scrolling) are simply there.
 */
@Stable
class Entrance(private val firstIndex: Int) {
    private val start = SystemClock.uptimeMillis()

    fun open(): Boolean = SystemClock.uptimeMillis() - start < WINDOW_MS

    /** How many rows down from the top of the screen this row is, for its wait. */
    fun rank(index: Int): Int = (index - firstIndex).coerceIn(0, MAX_RANK)

    private companion object {
        const val WINDOW_MS = 400L
        const val MAX_RANK = 14
    }
}

@Composable
fun rememberEntrance(firstIndex: Int = 0): Entrance = remember { Entrance(firstIndex) }

/** Rises and fades in, each row a beat after the one above it. */
@Composable
fun Modifier.entrance(entrance: Entrance, index: Int): Modifier {
    val motion = LocalMotion.current
    if (!motion.enabled) return this
    val progress = remember { Animatable(if (entrance.open()) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (progress.value < 1f) {
            delay((entrance.rank(index) * STEP_MS / motion.speed).toLong())
            progress.animateTo(1f, motion.spatial())
        }
    }
    return graphicsLayer {
        val p = progress.value
        alpha = p.coerceIn(0f, 1f)
        translationY = (1f - p) * 24.dp.toPx()
        val size = 0.96f + 0.04f * p
        scaleX = size
        scaleY = size
    }
}

private const val STEP_MS = 22f

/** A spinner that only shows if the wait is long enough to notice, so quick folders don't flash one. */
@Composable
fun DelayedSpinner(modifier: Modifier = Modifier, afterMillis: Long = 200) {
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(afterMillis)
        show = true
    }
    if (show) CircularProgressIndicator(modifier)
}

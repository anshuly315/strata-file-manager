package app.strata.motion

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/** True while Android itself is told not to animate ("Remove animations", or an animator scale of 0). */
fun systemMotionOff(context: Context): Boolean =
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

/**
 * Follows Android's own animation switch while the screen is up. When it is off, Strata's motion is off
 * too, whatever the skin or the Skins screen says: rows don't rise in one after another, nothing shimmers,
 * nothing bounces.
 */
@Composable
fun rememberSystemMotionOff(): Boolean {
    val context = LocalContext.current.applicationContext
    var off by remember { mutableStateOf(systemMotionOff(context)) }
    DisposableEffect(context) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                off = systemMotionOff(context)
            }
        }
        context.contentResolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer,
        )
        off = systemMotionOff(context)
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    return off
}

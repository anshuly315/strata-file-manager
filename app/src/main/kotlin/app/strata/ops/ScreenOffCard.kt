package app.strata.ops

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.strata.skin.LocalSkin

/** Whether Android lets Strata run in the background without its battery limits. */
fun runsFreely(context: Context): Boolean =
    context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) ?: true

/**
 * Asks to keep copying with the screen off, shown only while Strata is under the phone's battery limits.
 * Some phones (seen on a vivo, 21 Dec) freeze an app a few seconds after the screen goes off even while its
 * copy shows in the notifications; the copy then stands still until the screen comes on again.
 */
@Composable
fun ScreenOffCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var free by remember { mutableStateOf(runsFreely(context)) }
    // Checked again on coming back from the phone's dialog or settings.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { free = runsFreely(context) }
    if (free) return
    val colors = LocalSkin.current.colors
    Surface(
        color = colors.card,
        contentColor = colors.text,
        shape = RoundedCornerShape(LocalSkin.current.skin.shape.card.coerceIn(0, 28).dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("Keep copying with the screen off", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                "This phone may pause Strata soon after the screen goes off, so a long copy stops until you turn the " +
                    "screen on again. Let Strata run in the background to keep it going.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
                modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")),
                            )
                        }.onFailure { openAppSettings(context) }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                ) { Text("Allow") }
                // Some makers keep a switch of their own ("High background power use") on the app's page.
                TextButton(onClick = { openAppSettings(context) }) { Text("App's battery settings") }
            }
        }
    }
}

private fun openAppSettings(context: Context) {
    runCatching {
        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
    }
}

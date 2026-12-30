package app.strata.settings

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.strata.R
import app.strata.StrataActivity
import app.strata.motion.MovingDialog
import app.strata.skin.Corner
import app.strata.skin.LocalSkin

/**
 * The icons Strata can wear. Each is an entry in the manifest that opens [StrataActivity], and only the chosen one is
 * switched on. The usual one keeps the name home screens have known from the start, so an update doesn't lose it.
 */
enum class AppIcon(val label: String, val entry: String, val back: Int, val front: Int) {
    STRATA("Strata", "app.strata.MainActivity", R.drawable.ic_launcher_background, R.drawable.ic_launcher_foreground),
    BLACK("Black", "app.strata.icon.Black", R.drawable.ic_launcher_background_black, R.drawable.ic_launcher_foreground),
    LIGHT("Light", "app.strata.icon.Light", R.drawable.ic_launcher_background_light, R.drawable.ic_launcher_foreground),
    OCEAN("Ocean", "app.strata.icon.Ocean", R.drawable.ic_launcher_background_ocean, R.drawable.ic_launcher_foreground_ocean),
    FOREST("Forest", "app.strata.icon.Forest", R.drawable.ic_launcher_background_forest, R.drawable.ic_launcher_foreground_forest),
    BERRY("Berry", "app.strata.icon.Berry", R.drawable.ic_launcher_background_berry, R.drawable.ic_launcher_foreground_berry),
    GRAPHITE("Graphite", "app.strata.icon.Graphite", R.drawable.ic_launcher_background_graphite, R.drawable.ic_launcher_foreground_graphite),
    PLAIN("Plain", "app.strata.icon.Plain", R.drawable.ic_launcher_background_plain, R.drawable.ic_launcher_monochrome);

    private fun component(context: Context) = ComponentName(context.packageName, entry)

    private fun isOn(context: Context) = when (context.packageManager.getComponentEnabledSetting(component(context))) {
        PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
        PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> this == STRATA
        else -> false
    }

    companion object {
        fun current(context: Context): AppIcon = entries.firstOrNull { it != STRATA && it.isOn(context) } ?: STRATA

        /** Switches [chosen] on first and the others off after, so that Strata is never without a way in. */
        fun use(context: Context, chosen: AppIcon) {
            fun put(icon: AppIcon, on: Boolean) = context.packageManager.setComponentEnabledSetting(
                icon.component(context),
                if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
            put(chosen, true)
            for (icon in entries) if (icon != chosen && icon.isOn(context)) put(icon, false)
            moveShortcuts(context)
            app.strata.browser.setIconMenu(context)
        }

        /** Folder shortcuts made before there was a choice open the usual icon's entry, which may be off: they are pointed at the app itself. */
        fun moveShortcuts(context: Context) {
            runCatching {
                val manager = context.getSystemService(ShortcutManager::class.java)
                val old = manager.pinnedShortcuts.filter { s -> s.intents.orEmpty().any { it.component?.className == STRATA.entry } }
                if (old.isEmpty()) return
                manager.updateShortcuts(old.map { s ->
                    val intents = s.intents!!.map { i -> if (i.component?.className == STRATA.entry) i.setClass(context, StrataActivity::class.java) else i }
                    ShortcutInfo.Builder(context, s.id).setIntents(intents.toTypedArray()).build()
                })
            }
        }
    }
}

@Composable
internal fun AppIconDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val colors = LocalSkin.current.colors
    var worn by remember { mutableStateOf(AppIcon.current(context)) }
    var chosen by remember { mutableStateOf(worn) }
    MovingDialog(
        onDismissRequest = onDismiss, title = { Text("App icon") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for (four in AppIcon.entries.chunked(4)) Row(Modifier.fillMaxWidth()) {
                    for (icon in four) Column(
                        Modifier.weight(1f).clip(Corner.ROW.shape).clickable { chosen = icon }.semantics { selected = icon == chosen }.padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        val shape = RoundedCornerShape(15.dp) // look: the shape launchers give an icon
                        Box(Modifier.border(2.dp, if (icon == chosen) colors.accent else Color.Transparent, RoundedCornerShape(18.dp)).padding(4.dp).size(52.dp).clip(shape)) { // look: runs around that icon
                            // Launchers show the middle two thirds of the drawing.
                            Image(painterResource(icon.back), contentDescription = null, modifier = Modifier.fillMaxSize().scale(1.5f))
                            Image(painterResource(icon.front), contentDescription = null, modifier = Modifier.fillMaxSize().scale(1.5f))
                        }
                        Text(icon.label, style = MaterialTheme.typography.labelMedium, maxLines = 1, color = if (icon == chosen) colors.accent else colors.text)
                    }
                }
                Text(
                    "Strata may close when you change it; copying and music carry on. Some home screens drop the icon then: drag it back from the app list.",
                    style = MaterialTheme.typography.bodySmall, color = colors.textSecondary,
                )
            }
        },
        confirmButton = { TextButton(enabled = chosen != worn, onClick = { AppIcon.use(context, chosen); worn = chosen; onDismiss() }) { Text("Use") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

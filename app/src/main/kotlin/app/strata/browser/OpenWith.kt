package app.strata.browser

import androidx.compose.ui.semantics.Role
import app.strata.feel.turns
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.strata.skin.SkinStore
import app.strata.skin.SkinTheme

/**
 * Which app opens which kind of file, remembered per file ending when the person ticks "Always". Strata asks
 * through its own list instead of Android's chooser, so the choice can be kept and changed later.
 */
object OpenWith {
    private fun prefs(context: Context) = context.getSharedPreferences("open_with", Context.MODE_PRIVATE)

    fun remembered(context: Context, ending: String): ComponentName? =
        prefs(context).getString(ending.lowercase(), null)?.let(ComponentName::unflattenFromString)

    fun remember(context: Context, ending: String, app: ComponentName) {
        prefs(context).edit().putString(ending.lowercase(), app.flattenToString()).apply()
    }

    fun forget(context: Context, ending: String) {
        prefs(context).edit().remove(ending.lowercase()).apply()
    }

    /** Every remembered choice: file ending to app. */
    fun all(context: Context): Map<String, ComponentName> = prefs(context).all.mapNotNull { (k, v) ->
        (v as? String)?.let(ComponentName::unflattenFromString)?.let { k to it }
    }.toMap()

    @Suppress("DEPRECATION")
    fun handlers(context: Context, intent: Intent): List<ResolveInfo> {
        val pm = context.packageManager
        val list = if (Build.VERSION.SDK_INT >= 33) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
        } else {
            pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
        }
        return list.filter { it.activityInfo.packageName != context.packageName }
            .sortedBy { it.loadLabel(pm).toString().lowercase() }
    }

    /**
     * Opens [intent] with the remembered app for [ending], or asks which app to use. [choose] always asks,
     * as the menu's "Open with…" does.
     */
    fun open(context: Context, intent: Intent, ending: String, title: String, choose: Boolean = false) {
        val kept = if (choose || ending.isEmpty()) null else remembered(context, ending)
        if (kept != null && handlers(context, intent).any { it.activityInfo.packageName == kept.packageName && it.activityInfo.name == kept.className }) {
            context.startActivity(Intent(intent).setComponent(kept).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        context.startActivity(
            Intent(context, OpenWithActivity::class.java)
                .putExtra(OpenWithActivity.TARGET, intent)
                .putExtra(OpenWithActivity.ENDING, ending)
                .putExtra(OpenWithActivity.TITLE, title)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

/** The "Open with" list: the apps that can open a file, with a box to keep the choice for that kind of file. */
class OpenWithActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app.strata.ScreenReaderPlace.watch(this)
        @Suppress("DEPRECATION")
        val target = intent.getParcelableExtra<Intent>(TARGET) ?: return finish()
        val ending = intent.getStringExtra(ENDING).orEmpty().lowercase()
        val title = intent.getStringExtra(TITLE).orEmpty()
        val apps = OpenWith.handlers(this, target)
        if (apps.isEmpty()) {
            android.widget.Toast.makeText(this, "No app can open $title", android.widget.Toast.LENGTH_SHORT).show()
            return finish()
        }
        val store = SkinStore(applicationContext)
        setContent {
            val systemDark = isSystemInDarkTheme()
            val day by store.current.collectAsState()
            val night by store.night.collectAsState()
            val skin = if (systemDark) night ?: day else day
            SkinTheme(skin) {
                OpenWithDialog(
                    title = title,
                    ending = ending,
                    apps = apps,
                    kept = OpenWith.remembered(this, ending),
                    onPick = { app, always ->
                        val component = ComponentName(app.activityInfo.packageName, app.activityInfo.name)
                        if (always && ending.isNotEmpty()) OpenWith.remember(this, ending, component)
                        try {
                            startActivity(Intent(target).setComponent(component))
                        } catch (e: Exception) {
                            android.widget.Toast.makeText(this, "Couldn't open $title: ${e.message}", android.widget.Toast.LENGTH_SHORT).show()
                        }
                        finish()
                    },
                    onForget = { OpenWith.forget(this, ending) },
                    onDismiss = { finish() },
                )
            }
        }
    }

    companion object {
        const val TARGET = "app.strata.openwith.target"
        const val ENDING = "app.strata.openwith.ending"
        const val TITLE = "app.strata.openwith.title"
    }
}

@Composable
private fun OpenWithDialog(
    title: String,
    ending: String,
    apps: List<ResolveInfo>,
    kept: ComponentName?,
    onPick: (ResolveInfo, Boolean) -> Unit,
    onForget: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val pm = context.packageManager
    var always by remember { mutableStateOf(false) }
    var keptNow by remember { mutableStateOf(kept) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Open $title with", maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(apps, key = { it.activityInfo.packageName + "/" + it.activityInfo.name }) { app ->
                        val icon = remember(app) { app.loadIcon(pm).toImage() }
                        val isKept = keptNow?.let { it.packageName == app.activityInfo.packageName && it.className == app.activityInfo.name } == true
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onPick(app, always) }.padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            icon?.let { Image(it, contentDescription = null, modifier = Modifier.size(36.dp)) }
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(app.loadLabel(pm).toString(), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (isKept) Text("Always opens .$ending", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
                if (ending.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth().turns(always, role = Role.Checkbox) { always = it }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = always, onCheckedChange = null, modifier = Modifier.padding(12.dp))
                        Text("Always use it for .$ending files")
                    }
                }
            }
        },
        confirmButton = {
            if (keptNow != null) {
                TextButton(onClick = { onForget(); keptNow = null }) { Text("Forget .$ending choice") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun android.graphics.drawable.Drawable.toImage(): ImageBitmap? = runCatching {
    val w = intrinsicWidth.takeIf { it > 0 } ?: 96
    val h = intrinsicHeight.takeIf { it > 0 } ?: 96
    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    setBounds(0, 0, w, h)
    draw(canvas)
    bitmap.asImageBitmap()
}.getOrNull()

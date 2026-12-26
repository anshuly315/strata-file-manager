package app.strata.ops

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.strata.motion.MovingDialog
import app.strata.settings.AppLock
import app.strata.settings.AppLockCover
import app.strata.skin.LocalSkin
import app.strata.skin.SkinStore
import app.strata.skin.SkinTheme
import java.security.MessageDigest
import java.util.UUID

/**
 * Lets automation apps such as Tasker, MacroDroid and Automate run one of the tasks set up in Strata's settings. They
 * all speak the same plug-in language, first made for the app Locale. A request can only name a task the owner made
 * and picked here, and must carry the secret that picking it handed out, so other apps can't start anything.
 */
object Automation {
    const val EDIT = "com.twofortyfouram.locale.intent.action.EDIT_SETTING"
    const val FIRE = "com.twofortyfouram.locale.intent.action.FIRE_SETTING"
    const val BUNDLE = "com.twofortyfouram.locale.intent.extra.BUNDLE"
    const val BLURB = "com.twofortyfouram.locale.intent.extra.BLURB"
    internal const val TASK = "app.strata.task"
    internal const val KEY = "app.strata.key"

    private fun prefs(context: Context) = context.getSharedPreferences("automation", Context.MODE_PRIVATE)

    internal fun key(context: Context): String = prefs(context).getString("key", null) ?: UUID.randomUUID().toString().also { prefs(context).edit().putString("key", it).apply() }

    internal fun fits(asked: String?, key: String): Boolean = asked != null && MessageDigest.isEqual(asked.toByteArray(), key.toByteArray())
}

/** Picks the task an automation app should run. */
class AutomationActivity : ComponentActivity() {
    override fun onStart() { super.onStart(); AppLock.load(this); AppLock.onStart(this) }

    override fun onStop() { super.onStop(); AppLock.onStop() }

    @Deprecated("Only the screen-lock check before Android 11 answers here")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (!AppLock.onActivityResult(requestCode, resultCode)) super.onActivityResult(requestCode, resultCode, data)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app.strata.ScreenReaderPlace.watch(this)
        SyncSchedules.load(this)
        AppLock.load(this)
        val store = SkinStore(applicationContext)
        setContent {
            val day by store.current.collectAsState()
            val night by store.night.collectAsState()
            SkinTheme(if (isSystemInDarkTheme()) night ?: day else day) {
                AppLockCover(this@AutomationActivity)
                if (!AppLock.locked) MovingDialog(
                    onDismissRequest = ::finish,
                    title = { Text("Run a Strata task") },
                    text = {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            val tasks = SyncSchedules.all
                            if (tasks.isEmpty()) Text("There are no tasks yet. Make one in Strata under Settings, Transfers and tasks.")
                            for (task in tasks) Column(Modifier.fillMaxWidth().clickable { choose(task) }.padding(vertical = 10.dp)) {
                                Text(task.title, style = MaterialTheme.typography.bodyLarge)
                                Text(task.what, style = MaterialTheme.typography.bodySmall, color = LocalSkin.current.colors.textSecondary)
                            }
                        }
                    },
                    confirmButton = { TextButton(onClick = ::finish) { Text("Cancel") } },
                )
            }
        }
    }

    private fun choose(task: SyncSchedule) {
        val bundle = Bundle().apply { putInt(Automation.TASK, task.id); putString(Automation.KEY, Automation.key(this@AutomationActivity)) }
        setResult(Activity.RESULT_OK, Intent().putExtra(Automation.BUNDLE, bundle).putExtra(Automation.BLURB, "${task.what}: ${task.title}"))
        finish()
    }
}

/** Runs the picked task when the automation app says so. */
class AutomationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Automation.FIRE) return
        // Extras come from another app; anything unreadable is simply not a request.
        val bundle = runCatching { intent.getBundleExtra(Automation.BUNDLE) }.getOrNull() ?: return
        val key = runCatching { bundle.getString(Automation.KEY) }.getOrNull()
        if (!Automation.fits(key, Automation.key(context))) return
        SyncSchedules.load(context)
        val task = SyncSchedules.all.firstOrNull { it.id == bundle.getInt(Automation.TASK, -1) } ?: return
        SyncSchedules.runSoon(context, task)
    }
}

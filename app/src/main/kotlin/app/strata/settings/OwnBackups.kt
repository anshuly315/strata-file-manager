package app.strata.settings

import android.content.Context
import android.os.Environment
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A copy of the settings kept by itself, at most one a week. It is made as Strata opens: settings only change while
 * Strata is in use, so nothing has to run in the background. Holds no more than [SettingsBackup] does.
 */
object OwnBackups {
    const val MOST = 5
    const val FOLDER = "Documents/Strata backups"
    private const val START = "Strata settings "
    private const val WEEK = 7 * 24 * 3_600_000L

    var on by mutableStateOf(false)
        private set

    private fun prefs(context: Context) = context.getSharedPreferences(AppSettings.PREFS, Context.MODE_PRIVATE)

    fun set(context: Context, value: Boolean) {
        on = value
        prefs(context).edit().putBoolean("ownBackups", value).apply()
        if (value) Thread { write(context.applicationContext) }.start()
    }

    /** Reads the choice and makes this week's copy if it is due. */
    fun keep(context: Context) {
        on = prefs(context).getBoolean("ownBackups", false)
        if (on) Thread { if (due(files().firstOrNull()?.lastModified(), System.currentTimeMillis())) write(context) }.start()
    }

    internal fun due(last: Long?, now: Long): Boolean = last == null || now - last >= WEEK || last > now

    private fun folder() = File(Environment.getExternalStorageDirectory(), FOLDER)

    /** The copies made here, newest first. Nothing else in the folder is ever touched. */
    private fun files(): List<File> = folder().listFiles { f -> f.isFile && Regex(Regex.escape(START) + "\\d{4}-\\d{2}-\\d{2}\\.json").matches(f.name) }.orEmpty().sortedByDescending { it.name }

    private fun write(context: Context) {
        runCatching {
            val folder = folder().apply { mkdirs() }
            val part = File(folder, ".strata-settings-part")
            part.writeText(SettingsBackup.export(context).text)
            val to = File(folder, START + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) + ".json")
            if (!part.renameTo(to)) part.delete()
            files().drop(MOST).forEach { it.delete() }
        }
    }
}

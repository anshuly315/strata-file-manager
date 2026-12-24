package app.strata.ops

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import app.strata.browser.EXTRA_FOLDER
import app.strata.settings.AppLock
import app.strata.settings.AppSettings

/** The places whose new files can be told about; [folder] is relative to the phone's storage. */
enum class ArrivalPlace(val label: String, val folder: String) {
    DOWNLOADS("Downloads", "Download/"),
    BLUETOOTH("Bluetooth", "Bluetooth/"),
    DOCUMENTS("Documents", "Documents/"),
    SCREENSHOTS("Screenshots", "Pictures/Screenshots/"),
    CAMERA("Camera", "DCIM/Camera/"),
    WHATSAPP("WhatsApp documents", "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents/"),
}

/**
 * A quiet note when another app puts new files in the chosen places. Android wakes Strata when its own list of files
 * changes, so nothing keeps running to wait for them.
 */
object Arrivals {
    private const val JOB = 6_100
    private const val NOTE = 6_100
    private const val CHANNEL = "arrivals"
    /** A download listed this long ago can still turn up when it is done. */
    private const val SLOW = 6 * 3_600L

    var on by mutableStateOf(false)
        private set
    var places by mutableStateOf(setOf(ArrivalPlace.DOWNLOADS, ArrivalPlace.BLUETOOTH))
        private set

    private fun prefs(context: Context) = context.getSharedPreferences(AppSettings.PREFS, Context.MODE_PRIVATE)
    /** What was told already; not a setting, so kept apart and out of the settings backup. */
    private fun memory(context: Context) = context.getSharedPreferences("arrivals", Context.MODE_PRIVATE)

    fun load(context: Context) {
        val p = prefs(context)
        on = p.getBoolean("arrivals", false)
        p.getStringSet("arrivalPlaces", null)?.let { names -> places = ArrivalPlace.entries.filter { it.name in names }.toSet() }
        if (on) wait(context)
    }

    fun set(context: Context, value: Boolean) {
        on = value
        prefs(context).edit().putBoolean("arrivals", value).apply()
        if (value) {
            memory(context).edit().putLong("since", System.currentTimeMillis() / 1000).apply()
            wait(context)
        } else context.getSystemService(JobScheduler::class.java).cancel(JOB)
    }

    fun choose(context: Context, place: ArrivalPlace) {
        places = if (place in places) places - place else places + place
        prefs(context).edit().putStringSet("arrivalPlaces", places.map { it.name }.toSet()).apply()
    }

    /** Asks Android for the next change. Each request answers once, so it is made anew every time, and after a restart. */
    fun wait(context: Context) {
        val list = MediaStore.Files.getContentUri("external")
        runCatching {
            context.getSystemService(JobScheduler::class.java).schedule(
                JobInfo.Builder(JOB, ComponentName(context, ArrivalService::class.java))
                    .addTriggerContentUri(JobInfo.TriggerContentUri(list, JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS))
                    .setTriggerContentUpdateDelay(4_000).setTriggerContentMaxDelay(60_000).build(),
            )
        }
    }

    internal class Found(val id: Long, val name: String, val folder: String)

    /** Which of [found] to tell about: in a chosen place, not told yet, not a hidden or half-made file. */
    internal fun fresh(found: List<Found>, places: Set<ArrivalPlace>, told: Set<Long>): List<Found> = found.filter { f ->
        f.id !in told && !f.name.startsWith(".") && f.name.substringAfterLast('.').lowercase() !in setOf("crdownload", "part", "tmp", "partial") &&
            places.any { f.folder.startsWith(it.folder, ignoreCase = true) }
    }

    /** Looks for files that came since last time and shows a note about them. */
    fun look(context: Context) {
        load(context)
        if (!on || Build.VERSION.SDK_INT < 29) return
        val memory = memory(context)
        val since = maxOf(memory.getLong("since", System.currentTimeMillis() / 1000), System.currentTimeMillis() / 1000 - SLOW)
        val told = memory.getString("told", "").orEmpty().split(',').mapNotNull { it.toLongOrNull() }
        val cols = MediaStore.Files.FileColumns._ID to MediaStore.Files.FileColumns.DISPLAY_NAME
        val found = ArrayList<Found>()
        context.contentResolver.query(
            MediaStore.Files.getContentUri("external"), arrayOf(cols.first, cols.second, MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.OWNER_PACKAGE_NAME),
            "${MediaStore.MediaColumns.DATE_ADDED} >= ? AND ${MediaStore.MediaColumns.MIME_TYPE} IS NOT NULL", arrayOf("$since"), "${MediaStore.MediaColumns.DATE_ADDED} DESC",
        )?.use { c ->
            // What Strata itself put there is no news.
            while (c.moveToNext() && found.size < 500) if (c.getString(3) != context.packageName) found += Found(c.getLong(0), c.getString(1) ?: continue, c.getString(2) ?: continue)
        }
        val news = fresh(found, places, told.toSet())
        if (news.isEmpty()) return
        memory.edit().putString("told", (told + news.map { it.id }).takeLast(800).joinToString(",")).apply()
        tell(context, news)
    }

    private fun tell(context: Context, news: List<Found>) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "New files", NotificationManager.IMPORTANCE_LOW).apply { description = "Files other apps put in the places you chose" })
        val folder = news[0].folder.trimEnd('/')
        val oneFolder = news.all { it.folder == news[0].folder }
        AppLock.load(context)
        val open = Intent(context, app.strata.StrataActivity::class.java).setAction("app.strata.arrivals").putExtra(EXTRA_FOLDER, "/storage/emulated/0/$folder").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val names = news.take(6).joinToString("\n") { it.name } + if (news.size > 6) "\nand ${news.size - 6} more" else ""
        val note = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle((if (news.size == 1) "New file" else "${news.size} new files") + if (oneFolder) " in ${folder.substringAfterLast('/')}" else "")
            // With the app lock on, names stay inside Strata.
            .setContentText(if (AppLock.enabled) "Open Strata to see" else news.take(3).joinToString { it.name })
            .apply { if (!AppLock.enabled && news.size > 1) setStyle(NotificationCompat.BigTextStyle().bigText(names)) }
            .setContentIntent(PendingIntent.getActivity(context, NOTE, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .setAutoCancel(true).build()
        runCatching { manager.notify(NOTE, note) }
    }
}

/** Where Android says that its list of files changed. */
class ArrivalService : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Thread {
            runCatching { Arrivals.look(applicationContext) }
            if (Arrivals.on) Arrivals.wait(applicationContext)
            jobFinished(params, false)
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = false
}

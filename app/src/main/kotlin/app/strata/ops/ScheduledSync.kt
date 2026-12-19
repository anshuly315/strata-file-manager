package app.strata.ops

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import app.strata.net.Net
import app.strata.vfs.FolderSync
import app.strata.vfs.Paths
import app.strata.vfs.SyncMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** Two folders kept in step on a schedule, as set up from the Sync dialog. */
data class SyncSchedule(
    val id: Int,
    val here: String,
    val there: String,
    val mode: SyncMode,
    /** Hours between runs. Android may run it a little later, to save battery. */
    val everyHours: Int,
    val wifiOnly: Boolean = false,
    val chargingOnly: Boolean = false,
    val lastRun: Long = 0,
    val lastResult: String = "",
) {
    val title: String get() = "${Paths.name(here).ifEmpty { here }} → ${Paths.name(there).ifEmpty { there }}"
}

/** The choices of how often, as offered in the Sync dialog. */
val SYNC_REPEATS = listOf("Once" to 0, "Every hour" to 1, "Every 6 hours" to 6, "Daily" to 24, "Weekly" to 168)

/**
 * Keeps the scheduled syncs and hands them to Android's job scheduler, which runs [SyncJobService]
 * at the chosen times, when the chosen conditions (Wi-Fi, charging) hold, and again after a restart.
 */
object SyncSchedules {
    private const val PREFS = "syncs"
    private const val JOB_BASE = 7_000

    /** The schedules, for the screen that lists them. */
    var all by mutableStateOf<List<SyncSchedule>>(emptyList())
        private set
    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val text = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("list", null) ?: return
        all = runCatching {
            val array = JSONArray(text)
            (0 until array.length()).map { i ->
                val o = array.getJSONObject(i)
                SyncSchedule(
                    o.getInt("id"), o.getString("here"), o.getString("there"),
                    runCatching { SyncMode.valueOf(o.getString("mode")) }.getOrDefault(SyncMode.ONE_WAY),
                    o.getInt("every"), o.optBoolean("wifi"), o.optBoolean("charging"), o.optLong("last"), o.optString("result"),
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun save(context: Context, list: List<SyncSchedule>) {
        all = list
        val array = JSONArray()
        for (s in list) array.put(
            JSONObject().put("id", s.id).put("here", s.here).put("there", s.there).put("mode", s.mode.name).put("every", s.everyHours)
                .put("wifi", s.wifiOnly).put("charging", s.chargingOnly).put("last", s.lastRun).put("result", s.lastResult),
        )
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("list", array.toString()).apply()
    }

    /** The schedule for this pair of folders, if there is one. */
    fun find(context: Context, here: String, there: String): SyncSchedule? {
        load(context)
        return all.firstOrNull { it.here == here && it.there == there }
    }

    /** Saves [schedule] (replacing one for the same folders) and tells Android when to run it. */
    fun put(context: Context, here: String, there: String, mode: SyncMode, everyHours: Int, wifiOnly: Boolean, chargingOnly: Boolean) {
        load(context)
        val old = find(context, here, there)
        val id = old?.id ?: ((all.maxOfOrNull { it.id } ?: 0) + 1)
        val schedule = SyncSchedule(id, here, there, mode, everyHours, wifiOnly, chargingOnly, old?.lastRun ?: 0, old?.lastResult.orEmpty())
        save(context, all.filter { it.id != id } + schedule)
        val remote = Net.isRemote(here) || Net.isRemote(there)
        val info = JobInfo.Builder(JOB_BASE + id, ComponentName(context, SyncJobService::class.java))
            .setPeriodic(everyHours * 3_600_000L)
            .setPersisted(true)
            .setRequiredNetworkType(
                when {
                    wifiOnly -> JobInfo.NETWORK_TYPE_UNMETERED
                    remote -> JobInfo.NETWORK_TYPE_ANY
                    else -> JobInfo.NETWORK_TYPE_NONE
                },
            )
            .setRequiresCharging(chargingOnly)
            .setRequiresBatteryNotLow(true)
            .build()
        context.getSystemService(JobScheduler::class.java).schedule(info)
    }

    fun remove(context: Context, schedule: SyncSchedule) {
        load(context)
        context.getSystemService(JobScheduler::class.java).cancel(JOB_BASE + schedule.id)
        save(context, all.filter { it.id != schedule.id })
    }

    internal fun idOf(jobId: Int): Int = jobId - JOB_BASE

    internal fun record(context: Context, id: Int, result: String) {
        load(context)
        save(context, all.map { if (it.id == id) it.copy(lastRun = System.currentTimeMillis(), lastResult = result) else it })
    }

    /**
     * Runs [schedule] now and returns what happened in words. Works out the plan afresh each time, so only
     * what changed since the last run is copied.
     */
    suspend fun run(context: Context, schedule: SyncSchedule): String {
        Net.init(context)
        val fs = Operations.fs
        val result = try {
            if (fs.stat(schedule.here) == null) {
                "${schedule.here} isn't there"
            } else if (fs.stat(schedule.there) == null) {
                "${schedule.there} isn't there"
            } else {
                val sync = FolderSync()
                val plan = sync.plan(fs, schedule.here, fs, schedule.there, schedule.mode)
                if (plan.isEmpty) {
                    "Already in step"
                } else {
                    val done = sync.run(plan)
                    buildString {
                        append(listOfNotNull(
                            plan.copies.takeIf { it > 0 }?.let { "$it copied" },
                            plan.deletes.takeIf { it > 0 }?.let { "$it deleted" },
                        ).joinToString(", ").ifEmpty { "Folders made" })
                        if (done.failed.isNotEmpty()) append("; ${done.failed.size} failed: ${done.failed.first().second}")
                    }
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            "Couldn't sync: ${e.message ?: e.javaClass.simpleName}"
        }
        record(context, schedule.id, result)
        return result
    }

    /** A quiet note that a scheduled sync ran, unless there was nothing to do. */
    internal fun notify(context: Context, schedule: SyncSchedule, result: String) {
        if (result == "Already in step") return
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "Scheduled syncs", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "What each scheduled folder sync did"
                },
            )
        }
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
            android.app.PendingIntent.getActivity(context, 0, it, android.app.PendingIntent.FLAG_IMMUTABLE)
        }
        val note = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("Synced ${schedule.title}")
            .setContentText(result)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { manager.notify(NOTE_BASE + schedule.id, note) }
    }

    private const val CHANNEL = "syncs"
    private const val NOTE_BASE = 7_000
}

/** Where Android runs a scheduled sync. */
class SyncJobService : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var running: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val id = SyncSchedules.idOf(params.jobId)
        SyncSchedules.load(applicationContext)
        val schedule = SyncSchedules.all.firstOrNull { it.id == id } ?: return false
        running = scope.launch {
            val result = SyncSchedules.run(applicationContext, schedule)
            SyncSchedules.notify(applicationContext, schedule, result)
            jobFinished(params, false)
        }
        return true
    }

    /** Android took the chance away (Wi-Fi lost, charger pulled): stop, and try again later. */
    override fun onStopJob(params: JobParameters): Boolean {
        running?.cancel()
        return true
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}

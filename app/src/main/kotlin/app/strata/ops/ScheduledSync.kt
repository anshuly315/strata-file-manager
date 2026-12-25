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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.json.JSONArray
import org.json.JSONObject

/** What a scheduled task does. */
enum class TaskKind(val label: String, val detail: String) {
    SYNC("Copy what is new", "Files missing or older in the second folder are copied there."),
    MOVE("Move old files away", "Files directly in the first folder move once they are old enough. Nothing is replaced."),
    ARCHIVE("Keep dated archives", "The first folder is packed into a new zip with the date in its name."),
}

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
    val kind: TaskKind = TaskKind.SYNC,
    /** For moving: how old a file must be, in days. */
    val olderDays: Int = 0,
    /** For archives: how many to keep, 0 for all. */
    val keep: Int = 0,
) {
    val what: String get() = when (kind) {
        TaskKind.SYNC -> mode.label
        TaskKind.MOVE -> if (olderDays > 0) "Move files older than $olderDays days" else "Move files"
        TaskKind.ARCHIVE -> if (keep > 0) "Archive, keeping the last $keep" else "Archive"
    }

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
    private const val NOW_BASE = 7_000_000

    /** The schedules, for the screen that lists them. */
    var all by mutableStateOf<List<SyncSchedule>>(emptyList())
        private set
    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val text = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("list", null) ?: return
        all = read(text)
    }

    /** The schedules in [text]. One that can't be read is left out; the others still run. */
    internal fun read(text: String): List<SyncSchedule> {
        val entries = runCatching { Json.parseToJsonElement(text).jsonArray }.getOrNull() ?: return emptyList()
        return entries.mapNotNull { entry ->
            runCatching {
                val o = entry.jsonObject
                fun word(key: String) = o[key]?.jsonPrimitive?.content
                SyncSchedule(
                    word("id")!!.toInt(), word("here")!!, word("there")!!,
                    SyncMode.entries.firstOrNull { it.name == word("mode") } ?: SyncMode.ONE_WAY,
                    word("every")!!.toInt(), word("wifi") == "true", word("charging") == "true", word("last")?.toLongOrNull() ?: 0, word("result").orEmpty(),
                    // An unknown kind is from a newer Strata. Guessing could copy or delete what wasn't meant.
                    word("kind").let { k -> if (k == null) TaskKind.SYNC else TaskKind.valueOf(k) }, word("older")?.toIntOrNull() ?: 0, word("keep")?.toIntOrNull() ?: 0,
                )
            }.getOrNull()
        }
    }

    private fun save(context: Context, list: List<SyncSchedule>) {
        all = list
        val array = JSONArray()
        for (s in list) array.put(
            JSONObject().put("id", s.id).put("here", s.here).put("there", s.there).put("mode", s.mode.name).put("every", s.everyHours)
                .put("wifi", s.wifiOnly).put("charging", s.chargingOnly).put("last", s.lastRun).put("result", s.lastResult)
                .put("kind", s.kind.name).put("older", s.olderDays).put("keep", s.keep),
        )
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("list", array.toString()).apply()
    }

    /** The schedule for this pair of folders, if there is one. */
    fun find(context: Context, here: String, there: String, kind: TaskKind = TaskKind.SYNC): SyncSchedule? {
        load(context)
        return all.firstOrNull { it.here == here && it.there == there && it.kind == kind }
    }

    /** Saves [schedule] (replacing one for the same folders) and tells Android when to run it. */
    fun put(context: Context, here: String, there: String, mode: SyncMode, everyHours: Int, wifiOnly: Boolean, chargingOnly: Boolean, kind: TaskKind = TaskKind.SYNC, olderDays: Int = 0, keep: Int = 0) {
        load(context)
        val old = find(context, here, there, kind)
        val id = old?.id ?: ((all.maxOfOrNull { it.id } ?: 0) + 1)
        val schedule = SyncSchedule(id, here, there, mode, everyHours, wifiOnly, chargingOnly, old?.lastRun ?: 0, old?.lastResult.orEmpty(), kind, olderDays, keep)
        save(context, all.filter { it.id != id } + schedule)
        plan(context, schedule)
    }

    /**
     * Gives Android back the tasks it has lost. It forgets them when an app is force-stopped, which some phones do to
     * every app when recent apps are cleared; the task would still be listed here and never run again.
     */
    fun restore(context: Context) {
        load(context)
        val jobs = context.getSystemService(JobScheduler::class.java)
        for (schedule in all) if (jobs.getPendingJob(JOB_BASE + schedule.id) == null) plan(context, schedule)
    }

    /**
     * Whether a task that last ran at [lastRun] should run at its next turn. Android starts a task it is given at once,
     * so one that was given back must not run again right after: each run of "Keep dated archives" lets go of an old one.
     */
    internal fun isDue(lastRun: Long, everyHours: Int, now: Long): Boolean =
        lastRun <= 0 || now < lastRun || now - lastRun >= everyHours * 3_600_000L / 2

    private fun plan(context: Context, schedule: SyncSchedule) {
        val remote = Net.isRemote(schedule.here) || Net.isRemote(schedule.there)
        val info = JobInfo.Builder(JOB_BASE + schedule.id, ComponentName(context, SyncJobService::class.java))
            .setPeriodic(schedule.everyHours * 3_600_000L)
            .setPersisted(true)
            .setRequiredNetworkType(
                when {
                    schedule.wifiOnly -> JobInfo.NETWORK_TYPE_UNMETERED
                    remote -> JobInfo.NETWORK_TYPE_ANY
                    else -> JobInfo.NETWORK_TYPE_NONE
                },
            )
            .setRequiresCharging(schedule.chargingOnly)
            .setRequiresBatteryNotLow(true)
            .build()
        context.getSystemService(JobScheduler::class.java).schedule(info)
    }

    fun remove(context: Context, schedule: SyncSchedule) {
        load(context)
        context.getSystemService(JobScheduler::class.java).cancel(JOB_BASE + schedule.id)
        save(context, all.filter { it.id != schedule.id })
    }

    /** Whether the job is a "Run now" rather than one of the task's own turns. */
    internal fun isAskedFor(jobId: Int): Boolean = jobId >= NOW_BASE

    internal fun idOf(jobId: Int): Int = if (jobId >= NOW_BASE) jobId - NOW_BASE else jobId - JOB_BASE

    /** Runs [schedule] once, as soon as Android allows, beside its own times. Asking again while it waits changes nothing. */
    fun runSoon(context: Context, schedule: SyncSchedule) {
        val job = JobInfo.Builder(NOW_BASE + schedule.id, ComponentName(context, SyncJobService::class.java))
        if (Net.isRemote(schedule.here) || Net.isRemote(schedule.there)) job.setRequiredNetworkType(if (schedule.wifiOnly) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY)
        if (android.os.Build.VERSION.SDK_INT >= 31) job.setExpedited(true) else job.setMinimumLatency(0)
        val jobs = context.getSystemService(JobScheduler::class.java)
        if (jobs.getPendingJob(NOW_BASE + schedule.id) == null) jobs.schedule(job.build())
    }

    internal fun record(context: Context, id: Int, result: String) {
        load(context)
        save(context, all.map { if (it.id == id) it.copy(lastRun = System.currentTimeMillis(), lastResult = result) else it })
    }

    /**
     * Runs [schedule] now and returns what happened in words. Works out the plan afresh each time, so only
     * what changed since the last run is copied.
     */
    suspend fun run(context: Context, schedule: SyncSchedule): String = turns.getOrPut(schedule.id) { Mutex() }.withLock { runNow(context, schedule) }

    /** One turn at a time for each schedule: its own time and "run now" can fall together. */
    private val turns = java.util.concurrent.ConcurrentHashMap<Int, Mutex>()

    private suspend fun runNow(context: Context, schedule: SyncSchedule): String {
        Net.init(context)
        val fs = Operations.fs
        val result = try {
            if (fs.stat(schedule.here) == null) {
                "${schedule.here} isn't there"
            } else if (fs.stat(schedule.there) == null) {
                "${schedule.there} isn't there"
            } else if (schedule.kind == TaskKind.MOVE) {
                val done = app.strata.vfs.FolderTasks.clearOut(fs, schedule.here, schedule.there, schedule.olderDays)
                when {
                    done.failed.isNotEmpty() -> "${done.done} moved; ${done.failed.size} failed: ${done.failed.first().second}"
                    done.done == 0 -> NOTHING
                    else -> "${done.done} moved"
                }
            } else if (schedule.kind == TaskKind.ARCHIVE) {
                "Made " + app.strata.vfs.FolderTasks.archive(fs, schedule.here, schedule.there, schedule.keep)
            } else {
                val sync = FolderSync()
                val plan = sync.plan(fs, schedule.here, fs, schedule.there, schedule.mode)
                if (plan.isEmpty) {
                    "Already in step"
                } else if (schedule.mode == SyncMode.MIRROR && plan.deletes > 0 && plan.copies == 0 && fs.list(schedule.here).isEmpty()) {
                    // With nobody watching, an empty source more likely means a card or server that isn't there than a wish
                    // to empty the other side.
                    "Nothing was deleted: ${app.strata.vfs.Paths.name(schedule.here)} is empty, which may mean it isn't connected. Sync by hand if the other side should be emptied."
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
            (if (schedule.kind == TaskKind.SYNC) "Couldn't sync: " else "Couldn't finish: ") + "${e.message ?: e.javaClass.simpleName}"
        }
        record(context, schedule.id, result)
        return result
    }

    /** A quiet note that a scheduled sync ran, unless there was nothing to do. */
    internal fun notify(context: Context, schedule: SyncSchedule, result: String) {
        if (result == "Already in step" || result == NOTHING) return
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "Scheduled tasks", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "What each scheduled folder sync did"
                },
            )
        }
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
            android.app.PendingIntent.getActivity(context, 0, it, android.app.PendingIntent.FLAG_IMMUTABLE)
        }
        val note = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle((if (schedule.kind == TaskKind.SYNC) "Synced " else "Scheduled task: ") + schedule.title)
            .setContentText(result)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { manager.notify(NOTE_BASE + schedule.id, note) }
    }

    private const val NOTHING = "Nothing to move"
    private const val CHANNEL = "syncs"
    private const val NOTE_BASE = 7_000
}

/** Where Android runs a scheduled sync. */
class SyncJobService : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** By job: Android runs several through this one service at the same time. */
    private val running = java.util.concurrent.ConcurrentHashMap<Int, Job>()

    override fun onStartJob(params: JobParameters): Boolean {
        val id = SyncSchedules.idOf(params.jobId)
        SyncSchedules.load(applicationContext)
        val schedule = SyncSchedules.all.firstOrNull { it.id == id } ?: return false
        if (!SyncSchedules.isAskedFor(params.jobId) && !SyncSchedules.isDue(schedule.lastRun, schedule.everyHours, System.currentTimeMillis())) return false
        running[params.jobId] = scope.launch {
            val result = SyncSchedules.run(applicationContext, schedule)
            SyncSchedules.notify(applicationContext, schedule, result)
            jobFinished(params, false)
        }
        return true
    }

    /** Android took the chance away (Wi-Fi lost, charger pulled): stop, and try again later. */
    override fun onStopJob(params: JobParameters): Boolean {
        running.remove(params.jobId)?.cancel()
        return true
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}

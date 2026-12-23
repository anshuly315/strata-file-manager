package app.strata.tools

import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Process
import android.os.storage.StorageManager
import android.provider.Settings

/** What Android tells about one app once "usage access" is given. */
class AppUse(
    /** When it was last on screen; 0 when Android remembers no time. */
    val lastUsed: Long,
    /** The app's files, its data and its cache together. */
    val total: Long,
    val cache: Long,
)

/** When apps were last used and what they take up. Android gives it only with "usage access", set by hand in its settings. */
object AppUses {
    const val UNUSED_DAYS = 30
    private const val DAY = 24 * 3600_000L

    fun allowed(context: Context): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java)
        @Suppress("DEPRECATION")
        val mode = if (Build.VERSION.SDK_INT >= 29) {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun read(context: Context, packages: List<String>): Map<String, AppUse> {
        val now = System.currentTimeMillis()
        val used = HashMap<String, Long>()
        val stats = context.getSystemService(UsageStatsManager::class.java)
        for (interval in listOf(UsageStatsManager.INTERVAL_DAILY, UsageStatsManager.INTERVAL_YEARLY)) {
            for (entry in runCatching { stats.queryUsageStats(interval, now - 730 * DAY, now) }.getOrNull().orEmpty()) {
                used[entry.packageName] = maxOf(used[entry.packageName] ?: 0L, entry.lastTimeUsed)
            }
        }
        val sizes = context.getSystemService(StorageStatsManager::class.java)
        return packages.mapNotNull { name ->
            val size = runCatching { sizes.queryStatsForPackage(StorageManager.UUID_DEFAULT, name, Process.myUserHandle()) }.getOrNull() ?: return@mapNotNull null
            // Android counts the cache as part of the data already.
            name to AppUse(used[name] ?: 0L, size.appBytes + size.dataBytes, size.cacheBytes)
        }.toMap()
    }

    /** Not opened for [UNUSED_DAYS] days, nor installed or updated in that time. */
    fun unused(lastUsed: Long, updated: Long, now: Long): Boolean = maxOf(lastUsed, updated) < now - UNUSED_DAYS * DAY

    /** "Used today", "Used 12 days ago", "Used 5 months ago"; no time remembered says so. */
    fun words(lastUsed: Long, now: Long): String {
        // Android writes the start of 1970 for "never".
        if (lastUsed < DAY * 365) return "No use on record"
        val days = ((now - lastUsed) / DAY).coerceAtLeast(0)
        return when {
            days == 0L -> "Used today"
            days == 1L -> "Used yesterday"
            days < 60 -> "Used $days days ago"
            days < 730 -> "Used ${days / 30} months ago"
            else -> "Used ${days / 365} years ago"
        }
    }

    /** Android's own page where usage access is given; on some phones only the list of all apps opens. */
    fun askAccess(context: Context) {
        val page = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
        runCatching { context.startActivity(Intent(page).setData(Uri.parse("package:${context.packageName}"))) }
            .recoverCatching { context.startActivity(page) }
    }

    /** Clears every app's cache through root or Shizuku. The number is the free space to aim for, more than any phone has. */
    suspend fun clearAll(): Boolean = runCatching {
        val run = app.strata.shell.Shell.start("pm trim-caches 9999999999999", "/")
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { run.output.use { it.readBytes() } }
        run.exitCode() == 0
    }.getOrDefault(false)

    /**
     * Android's own question whether to clear app caches; only from Android 11. It clears what apps keep on
     * shared storage, not the caches inside them.
     */
    fun clearCaches(): Intent? = if (Build.VERSION.SDK_INT >= 30) Intent(StorageManager.ACTION_CLEAR_APP_CACHE) else null
}

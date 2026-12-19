package app.strata.home

import android.content.Context
import android.os.Environment
import android.os.StatFs
import app.strata.vfs.Category
import app.strata.vfs.StorageScan
import org.json.JSONArray
import org.json.JSONObject

/**
 * How full the phone was, one snapshot a day from each storage scan, kept for a year, so the analyser can
 * show whether space is running out and what grew.
 */
object StorageHistory {
    class Point(val day: Long, val used: Long, val total: Long, val files: Long, val byCategory: Map<String, Long>)

    private const val PREFS = "storagehistory"
    private const val KEEP_DAYS = 366
    private const val DAY_MS = 86_400_000L

    /** Saves today's snapshot from [scan], replacing an earlier one from today. */
    fun record(context: Context, scan: StorageScan) {
        val stat = runCatching { StatFs(Environment.getExternalStorageDirectory().absolutePath) }.getOrNull() ?: return
        val today = System.currentTimeMillis() / DAY_MS
        val point = Point(
            today, stat.totalBytes - stat.availableBytes, stat.totalBytes, scan.totalBytes,
            Category.entries.associate { it.name to scan.total(it).bytes },
        )
        val kept = read(context).filter { it.day != today && it.day > today - KEEP_DAYS } + point
        val array = JSONArray()
        for (p in kept) {
            val cats = JSONObject()
            p.byCategory.forEach { (k, v) -> cats.put(k, v) }
            array.put(JSONObject().put("d", p.day).put("u", p.used).put("t", p.total).put("f", p.files).put("c", cats))
        }
        prefs(context).edit().putString("points", array.toString()).apply()
    }

    /** The snapshots, oldest first. */
    fun read(context: Context): List<Point> = runCatching {
        val array = JSONArray(prefs(context).getString("points", null) ?: return emptyList())
        (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            val c = o.optJSONObject("c")
            Point(o.getLong("d"), o.getLong("u"), o.getLong("t"), o.optLong("f"), c?.keys()?.asSequence()?.associateWith { c.getLong(it) }.orEmpty())
        }.sortedBy { it.day }
    }.getOrDefault(emptyList())

    fun dayMillis(day: Long): Long = day * DAY_MS

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

package app.strata.browser

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.strata.ops.Operations
import app.strata.vfs.FileIndex
import app.strata.vfs.Paths
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * The search index for the phone's own storage: a kept list of every file and folder, so searches
 * by name, kind, size or date answer at once. It is made again when Strata is opened and the list
 * is more than [STALE_HOURS] hours old, never while Strata is closed.
 */
object SearchIndex {
    private const val PREFS = "searchindex"
    private const val STALE_HOURS = 12
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    var on by mutableStateOf(true)
        private set
    /** How many items the index lists, or -1 when there is none. */
    var items by mutableStateOf(-1)
        private set
    var builtAt by mutableStateOf(0L)
        private set
    /** How many items the build has counted so far, or -1 when none is running. */
    var building by mutableStateOf(-1)
        private set

    @Volatile private var index: FileIndex? = null

    private fun file(context: Context) = File(File(context.filesDir, "index"), "storage.idx")

    /** The index when it can answer a search from [from], else null. */
    fun usable(from: String): FileIndex? = index?.takeIf { on && it.covers(from) }

    /** Reads the kept index and, when it is old or missing, makes a fresh one a few seconds later. */
    fun start(context: Context, root: String) {
        val app = context.applicationContext
        on = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("on", true)
        if (!on || job?.isActive == true) return
        job = scope.launch {
            if (index == null) FileIndex.load(file(app))?.takeIf { it.root == Paths.normalize(root) }?.let(::took)
            val age = System.currentTimeMillis() - (index?.builtAt ?: 0)
            if (age > STALE_HOURS * 3_600_000L) {
                // Not during the first moments, when the screen is still being drawn.
                delay(4000)
                build(app, root)
            }
        }
    }

    fun rebuild(context: Context, root: String) {
        if (building >= 0) return
        val app = context.applicationContext
        job = scope.launch { build(app, root) }
    }

    fun setOn(context: Context, value: Boolean, root: String) {
        val app = context.applicationContext
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("on", value).apply()
        on = value
        if (value) {
            start(app, root)
        } else {
            job?.cancel()
            building = -1
            index = null
            items = -1
            builtAt = 0
            file(app).delete()
        }
    }

    private fun took(fresh: FileIndex) {
        index = fresh
        items = fresh.entries.size
        builtAt = fresh.builtAt
    }

    private suspend fun build(context: Context, root: String) {
        building = 0
        try {
            val bin = Paths.join(root, BrowserViewModel.TRASH_DIR)
            // Other apps' private folders can't be read, and the recycle bin is not for searching.
            val fresh = FileIndex.build(
                Operations.fs, root,
                skip = { it == bin || it.startsWith("$bin/") },
                onCount = { building = it },
            )
            took(fresh)
            runCatching { fresh.save(file(context)) }
        } catch (_: Exception) {
            // Left as it was; the walk still answers searches.
        } finally {
            building = -1
        }
    }
}

/** A search kept under a name, to run again in one tap: a "smart folder". */
data class SavedSearch(
    val name: String,
    val text: String,
    val size: Int = 0,
    val age: Int = 0,
    val inside: Boolean = false,
    /** The folder searched from; empty for all of the storage. */
    val where: String = "",
    val options: SearchOptions = SearchOptions(),
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("name", name); put("text", text); put("size", size); put("age", age); put("inside", inside); put("where", where)
        put("kinds", JSONArray(options.kinds.toList()))
        put("regex", options.regex); put("matchCase", options.matchCase); put("foldersOnly", options.foldersOnly)
        options.hidden?.let { put("hidden", it) }
        put("skipNoSearch", options.skipNoSearch); put("insideArchives", options.insideArchives)
        options.minMb?.let { put("minMb", it) }; options.maxMb?.let { put("maxMb", it) }
        options.newerDays?.let { put("newerDays", it) }; options.olderDays?.let { put("olderDays", it) }
    }

    companion object {
        fun from(o: JSONObject): SavedSearch = SavedSearch(
            name = o.getString("name"),
            text = o.optString("text"),
            size = o.optInt("size").coerceIn(0, SIZE_FILTERS.lastIndex),
            age = o.optInt("age").coerceIn(0, AGE_FILTERS.lastIndex),
            inside = o.optBoolean("inside"),
            where = o.optString("where"),
            options = SearchOptions(
                kinds = o.optJSONArray("kinds")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }.orEmpty(),
                regex = o.optBoolean("regex"),
                matchCase = o.optBoolean("matchCase"),
                foldersOnly = o.optBoolean("foldersOnly"),
                hidden = if (o.has("hidden")) o.getBoolean("hidden") else null,
                everywhere = o.optString("where").isEmpty(),
                skipNoSearch = o.optBoolean("skipNoSearch", true),
                minMb = if (o.has("minMb")) o.getLong("minMb") else null,
                maxMb = if (o.has("maxMb")) o.getLong("maxMb") else null,
                newerDays = if (o.has("newerDays")) o.getInt("newerDays") else null,
                olderDays = if (o.has("olderDays")) o.getInt("olderDays") else null,
                insideArchives = o.optBoolean("insideArchives"),
            ),
        )

        fun readAll(text: String?): List<SavedSearch> = try {
            val a = JSONArray(text ?: "[]")
            (0 until a.length()).mapNotNull { runCatching { from(a.getJSONObject(it)) }.getOrNull() }
        } catch (_: Exception) {
            emptyList()
        }

        fun writeAll(list: List<SavedSearch>): String = JSONArray(list.map { it.toJson() }).toString()

        /** The smart folders Strata starts with; each can be removed. */
        val STARTERS = listOf(
            SavedSearch("Changed this week", "", options = SearchOptions(everywhere = true, newerDays = 7, kinds = setOf("Pictures", "Videos", "Audio", "Documents", "Archives", "Apps"))),
            SavedSearch("Large files", "", options = SearchOptions(everywhere = true, minMb = 100)),
            SavedSearch("Old downloads", "", where = "Download", options = SearchOptions(olderDays = 90)),
        )
    }
}

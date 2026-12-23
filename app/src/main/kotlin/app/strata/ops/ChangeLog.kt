package app.strata.ops

import android.content.Context
import android.os.Environment
import app.strata.browser.BrowserViewModel
import app.strata.elevated.RoutingFileSystem
import app.strata.vfs.Change
import app.strata.vfs.ChangeKind
import app.strata.vfs.ChangeStep
import app.strata.vfs.ChangeUndo
import app.strata.vfs.Paths
import app.strata.vfs.Trash
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.atomic.AtomicLong

/** The last things done to files, kept so that they can be taken back later, even after Strata was closed. */
object ChangeLog {
    private const val KEEP = 60
    /** A change of more items than this is remembered, but not item by item, so it can't be taken back. */
    private const val MOST_STEPS = 5000
    private var file: File? = null
    private val ids = AtomicLong(System.currentTimeMillis())
    private val _changes = MutableStateFlow<List<Change>>(emptyList())
    /** Newest first. */
    val changes: StateFlow<List<Change>> = _changes.asStateFlow()

    @Synchronized
    fun open(context: Context) {
        if (file != null) return
        val f = File(context.filesDir, "changes.json")
        file = f
        _changes.value = runCatching { parse(f.readText()) }.getOrDefault(emptyList())
    }

    /** Remembers a finished change; [said] is the message shown for it, which then offers Undo. Returns [said]. */
    fun add(kind: ChangeKind, steps: List<ChangeStep>, said: String, lost: Int = 0): String {
        if (steps.isEmpty() || steps.size > MOST_STEPS) return said
        _changes.update { (listOf(Change(ids.incrementAndGet(), System.currentTimeMillis(), kind, steps, said, lost)) + it).take(KEEP) }
        save()
        return said
    }

    /** The change a message that has just appeared is about, if it can be taken back. */
    fun about(message: String): Change? =
        _changes.value.firstOrNull()?.takeIf { it.said == message && !it.undone && System.currentTimeMillis() - it.at < 5000 }

    fun clear() { _changes.value = emptyList(); save() }

    /** Takes [change] back, as a job of its own. */
    fun undo(context: Context, change: Change) {
        val now = _changes.value.firstOrNull { it.id == change.id && !it.undone } ?: return
        val bin = Paths.join(Environment.getExternalStorageDirectory().absolutePath, BrowserViewModel.TRASH_DIR)
        val touches = now.steps.flatMap { listOf(it.from, it.to) }.filter { it.startsWith("/") } + bin
        Operations.enqueue(context, "Putting back ${items(now.steps.size)}", touches = touches) {
            // Two taps in a row must not do it twice.
            if (_changes.value.none { it.id == now.id && !it.undone }) return@enqueue "That was put back already"
            val result = ChangeUndo(Operations.fs, Trash(bin)) { !RoutingFileSystem.skipsTrash(it) }.undo(now, report)
            val missing = result.failed.map { it.first }.toSet()
            _changes.update { list -> list.map { c -> if (c.id != now.id) c else if (missing.isEmpty()) c.copy(undone = true) else c.copy(steps = c.steps.filter { it.from.ifEmpty { it.to } in missing }) } }
            save()
            if (missing.isEmpty()) "Put back ${items(result.done)}"
            else "Put back ${items(result.done)}, ${missing.size} failed: ${Paths.name(result.failed.first().first)}: ${result.failed.first().second}"
        }
    }

    fun items(n: Int) = if (n == 1) "1 item" else "$n items"

    @Synchronized
    private fun save() {
        val f = file ?: return
        runCatching {
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(JSONArray(_changes.value.map { c ->
                JSONObject().put("id", c.id).put("at", c.at).put("kind", c.kind.name).put("said", c.said).put("lost", c.lost).put("undone", c.undone)
                    .put("steps", JSONArray(c.steps.flatMap { listOf(it.from, it.to) }))
            }).toString())
            if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
        }
    }

    private fun parse(text: String): List<Change> {
        val all = JSONArray(text)
        return (0 until all.length()).mapNotNull { i ->
            runCatching {
                val o = all.getJSONObject(i)
                val s = o.getJSONArray("steps")
                Change(
                    o.getLong("id"), o.getLong("at"), ChangeKind.valueOf(o.getString("kind")),
                    (0 until s.length() / 2).map { ChangeStep(s.getString(2 * it), s.getString(2 * it + 1)) },
                    o.optString("said"), o.optInt("lost"), o.optBoolean("undone"),
                )
            }.getOrNull()
        }
    }
}

package app.strata.ops

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Where a copy or move stands. */
enum class TransferState(val label: String) {
    WAITING("Waiting"),
    RUNNING("Running"),
    DONE("Done"),
    /** Finished, but some items could not be copied. */
    PARTLY("Some items failed"),
    PAUSED("Paused"),
    CANCELLED("Cancelled"),
    /** Strata was closed or stopped by Android while this was running or waiting. */
    INTERRUPTED("Interrupted"),
    FAILED("Failed");

    /** Whether there is something left that going on could finish. */
    val canResume: Boolean get() = this == PAUSED || this == INTERRUPTED || this == PARTLY || this == FAILED
    val active: Boolean get() = this == WAITING || this == RUNNING
}

/** One copy or move, as it is remembered after it ends. */
data class TransferRecord(
    val id: Long,
    val move: Boolean,
    val sources: List<String>,
    val target: String,
    val startedAt: Long,
    val endedAt: Long = 0,
    val state: TransferState = TransferState.WAITING,
    val done: Int = 0,
    val skipped: Int = 0,
    /** Path and reason of each item that could not be copied. */
    val failed: List<Pair<String, String>> = emptyList(),
    val note: String = "",
) {
    val title: String get() = "${if (move) "Move" else "Copy"} ${if (sources.size == 1) "1 item" else "${sources.size} items"}"
}

/**
 * Every copy and move, kept in a small file so the list outlasts the app. A transfer that was running
 * when Strata stopped shows as interrupted the next time and can be gone on with from there.
 */
object TransferLog {
    private const val KEEP = 100
    private var file: File? = null
    private val _records = MutableStateFlow<List<TransferRecord>>(emptyList())
    /** Newest first. */
    val records: StateFlow<List<TransferRecord>> = _records.asStateFlow()

    @Synchronized
    fun open(context: Context) {
        if (file != null) return
        val f = File(context.filesDir, "transfers.json")
        file = f
        val read = runCatching { parse(f.readText()) }.getOrDefault(emptyList())
        // Nothing can still be running in a process that has only just started.
        _records.value = read.map {
            if (it.state.active) it.copy(state = TransferState.INTERRUPTED, endedAt = it.endedAt.takeIf { t -> t > 0 } ?: it.startedAt) else it
        }
        save()
    }

    fun add(record: TransferRecord) {
        _records.update { (listOf(record) + it).take(KEEP) }
        save()
    }

    fun update(id: Long, change: (TransferRecord) -> TransferRecord) {
        _records.update { list -> list.map { if (it.id == id) change(it) else it } }
        save()
    }

    fun remove(id: Long) {
        _records.update { list -> list.filterNot { it.id == id && !it.state.active } }
        save()
    }

    /** Forgets everything that has ended. */
    fun clearEnded() {
        _records.update { list -> list.filter { it.state.active } }
        save()
    }

    @Synchronized
    private fun save() {
        val f = file ?: return
        runCatching {
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(JSONArray(_records.value.map(::toJson)).toString())
            if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
        }
    }

    private fun toJson(r: TransferRecord) = JSONObject().apply {
        put("id", r.id); put("move", r.move); put("sources", JSONArray(r.sources)); put("target", r.target)
        put("startedAt", r.startedAt); put("endedAt", r.endedAt); put("state", r.state.name)
        put("done", r.done); put("skipped", r.skipped); put("note", r.note)
        put("failed", JSONArray(r.failed.map { JSONObject().put("path", it.first).put("why", it.second) }))
    }

    private fun parse(text: String): List<TransferRecord> {
        val array = JSONArray(text)
        return (0 until array.length()).mapNotNull { i ->
            runCatching {
                val o = array.getJSONObject(i)
                val sources = o.getJSONArray("sources")
                val failed = o.optJSONArray("failed") ?: JSONArray()
                TransferRecord(
                    id = o.getLong("id"),
                    move = o.getBoolean("move"),
                    sources = (0 until sources.length()).map { sources.getString(it) },
                    target = o.getString("target"),
                    startedAt = o.getLong("startedAt"),
                    endedAt = o.optLong("endedAt"),
                    state = TransferState.valueOf(o.getString("state")),
                    done = o.optInt("done"),
                    skipped = o.optInt("skipped"),
                    failed = (0 until failed.length()).map { failed.getJSONObject(it).let { f -> f.getString("path") to f.getString("why") } },
                    note = o.optString("note"),
                )
            }.getOrNull()
        }
    }
}

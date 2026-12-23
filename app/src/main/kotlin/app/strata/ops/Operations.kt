package app.strata.ops

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import app.strata.elevated.Elevated
import app.strata.elevated.RoutingFileSystem
import app.strata.net.Net
import app.strata.vfs.ConflictChoice
import app.strata.vfs.FileEntry
import app.strata.vfs.FileOperations
import app.strata.vfs.LocalFileSystem
import app.strata.vfs.Progress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * A job that is running now. [id] tells it apart from the others running beside it (a copy or move uses the id
 * of its Transfers record). [pausable] is true for copies and moves, which can be stopped and gone on with later.
 */
data class RunningOperation(val title: String, val progress: Progress?, val pausable: Boolean = false, val id: Long = 0)

/** A name clash waiting for an answer, and the job ([title]) that ran into it. */
data class ConflictPrompt(val existing: FileEntry, val answer: CompletableDeferred<Pair<ConflictChoice, Boolean>>, val title: String = "")

/** What an operation can use while it runs. */
class OperationScope internal constructor(
    val report: (Progress) -> Unit,
    /** Asks the person what to do about a name clash; remembers "for all" answers. */
    val onConflict: suspend (FileEntry) -> ConflictChoice,
)

/**
 * The app-wide queue of file operations. They outlive the screen that started them; [OperationService] keeps
 * the app alive meanwhile. Copies, moves and deletes say which files they touch, and several of them run at
 * once (up to [AppSettings.transfersAtOnce]) as long as none touches another's files. Every other job runs
 * alone, as before, because what it touches isn't known.
 */
object Operations {
    /** Normal storage access, the privileged helper for the paths that need it, and network connections. */
    val fs: RoutingFileSystem = RoutingFileSystem(LocalFileSystem(), Net.mounts) { Elevated.fileSystem }
    val engine = FileOperations()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** A job holding a place: what it touches (null: it must run alone) and its coroutine. */
    private class Slot(val id: Long, val touches: List<String>?, val job: Job)

    /** The jobs running now; a waiting job looks here for its turn. Changed only under [gate]. */
    private val slots = MutableStateFlow<List<Slot>>(emptyList())
    private val gate = Mutex()
    private val ids = java.util.concurrent.atomic.AtomicLong(1)

    private val _active = MutableStateFlow<List<RunningOperation>>(emptyList())
    /** Every job running now, in the order they started. */
    val active: StateFlow<List<RunningOperation>> = _active.asStateFlow()

    private val _running = MutableStateFlow<RunningOperation?>(null)
    /** The first job running, for places that show one at a time. */
    val running: StateFlow<RunningOperation?> = _running.asStateFlow()

    private fun publish(update: (List<RunningOperation>) -> List<RunningOperation>) {
        val list = _active.updateAndGet(update)
        _running.value = list.firstOrNull()
    }

    /** Whether two jobs may run side by side: neither runs alone and their files don't overlap. */
    private fun apart(a: List<String>?, b: List<String>?): Boolean {
        if (a == null || b == null) return false
        return a.none { x -> b.any { y -> app.strata.vfs.Paths.isInside(x, y) || app.strata.vfs.Paths.isInside(y, x) } }
    }

    /** Waits until [touches] may run beside what is running and there is a free place, then takes it. */
    private suspend fun takePlace(id: Long, touches: List<String>?, job: Job) {
        while (true) {
            var seen: List<Slot>? = null
            val got = gate.withLock {
                val now = slots.value
                seen = now
                val limit = app.strata.settings.AppSettings.transfersAtOnce.coerceIn(1, 4)
                if (now.size < limit && now.all { apart(it.touches, touches) }) {
                    slots.value = now + Slot(id, touches, job)
                    true
                } else false
            }
            if (got) return
            // Sleep until a job ends (or the limit is raised), then look again.
            val before = seen
            kotlinx.coroutines.withTimeoutOrNull(1000) { slots.first { it !== before } }
        }
    }

    private suspend fun leavePlace(id: Long) {
        gate.withLock { slots.value = slots.value.filter { it.id != id } }
    }

    /** Operations running or waiting their turn. */
    private val _pending = MutableStateFlow(0)
    val pending: StateFlow<Int> = _pending.asStateFlow()

    /** Name clashes waiting for an answer, one per job that ran into one; the first is asked. */
    private val prompts = MutableStateFlow<List<ConflictPrompt>>(emptyList())
    private val _conflict = MutableStateFlow<ConflictPrompt?>(null)
    val conflict: StateFlow<ConflictPrompt?> = _conflict.asStateFlow()

    private val _finished = MutableSharedFlow<String>(extraBufferCapacity = 16)
    /** One message per finished operation, e.g. "Copied 3 items". */
    val finished: SharedFlow<String> = _finished.asSharedFlow()

    /** The copies and moves asked to pause, not to stop for good. */
    private val pausing: MutableSet<Long> = java.util.Collections.synchronizedSet(HashSet())

    /**
     * Copies or moves [sources] into [target] through the queue, remembered in [TransferLog]. [resumeOf] goes
     * on with an earlier transfer instead of starting a new one: whole files are left, half-written ones continued.
     */
    fun transfer(context: Context, sources: List<String>, target: String, move: Boolean, resumeOf: TransferRecord? = null) {
        if (sources.isEmpty()) return
        TransferLog.open(context)
        val id = resumeOf?.id ?: System.currentTimeMillis()
        if (resumeOf == null) {
            TransferLog.add(TransferRecord(id, move, sources, target, startedAt = id))
        } else {
            TransferLog.update(id) { it.copy(state = TransferState.WAITING, failed = emptyList(), note = "") }
        }
        val n = sources.size
        val title = "${if (move) "Moving" else "Copying"} ${if (n == 1) "1 item" else "$n items"}"
        enqueue(context, title, pausable = true, id = id, touches = sources + target) {
            TransferLog.update(id) { it.copy(state = TransferState.RUNNING) }
            pausing -= id
            val options = app.strata.vfs.TransferOptions(resume = resumeOf != null, keepParts = { id in pausing })
            val pairs = sources.map { fs to it }
            try {
                val result = if (move) engine.move(pairs, fs, target, onConflict, options, report)
                else engine.copy(pairs, fs, target, onConflict, options, report)
                // What was done before a pause counts too.
                val done = (resumeOf?.done ?: 0) + result.done
                val skipped = (resumeOf?.skipped ?: 0) + result.skipped
                TransferLog.update(id) {
                    it.copy(
                        state = if (result.failed.isEmpty()) TransferState.DONE else TransferState.PARTLY,
                        // Going on again only needs what is still missing.
                        sources = if (result.failed.isEmpty()) it.sources else result.failed.map { f -> f.first },
                        done = done, skipped = skipped, failed = result.failed, endedAt = System.currentTimeMillis(),
                    )
                }
                val said = buildString {
                    append(if (move) "Moved " else "Copied ").append(if (result.done == 1) "1 item" else "${result.done} items")
                    if (result.skipped > 0) append(", skipped ${result.skipped}")
                    if (result.failed.isNotEmpty()) append(", ${result.failed.size} failed: ${result.failed.first().second}")
                }
                val steps = if (move) result.placed else result.placed.map { it.copy(from = "") }
                ChangeLog.add(if (move) app.strata.vfs.ChangeKind.MOVED else app.strata.vfs.ChangeKind.COPIED, steps, said, lost = result.done - steps.size)
            } catch (e: CancellationException) {
                val paused = id in pausing
                pausing -= id
                TransferLog.update(id) {
                    it.copy(state = if (paused) TransferState.PAUSED else TransferState.CANCELLED, endedAt = System.currentTimeMillis())
                }
                if (paused) return@enqueue "Paused. Go on with it from Transfers."
                throw e
            } catch (e: Exception) {
                TransferLog.update(id) {
                    it.copy(state = TransferState.FAILED, note = e.message ?: "Something went wrong", endedAt = System.currentTimeMillis())
                }
                throw e
            }
        }
    }

    /** Goes on with a transfer that was paused, interrupted or left items behind. */
    fun resume(context: Context, record: TransferRecord) {
        if (!record.state.canResume) return
        transfer(context, record.sources, record.target, record.move, resumeOf = record)
    }

    /** Stops a running copy or move ([id], or the first one) but keeps what it has written, so it can be gone on with. */
    fun pause(id: Long? = null) {
        val op = (if (id == null) _active.value.firstOrNull() else _active.value.firstOrNull { it.id == id }) ?: return
        if (!op.pausable) return
        pausing += op.id
        slots.value.firstOrNull { it.id == op.id }?.job?.cancel()
    }

    /** The first running copy or move, paused. Kept for places that show one job. */
    fun pauseCurrent() = pause(null)

    /**
     * Runs [block] as a job. [touches] are the paths it reads or writes; with them it may run beside other jobs
     * whose paths don't overlap. Without them (null) it runs alone. [id] names it, for pause and cancel.
     */
    fun enqueue(
        context: Context,
        title: String,
        pausable: Boolean = false,
        id: Long = ids.getAndIncrement(),
        touches: List<String>? = null,
        block: suspend OperationScope.() -> String,
    ) {
        _pending.update { it + 1 }
        startService(context)
        scope.launch {
            var placed = false
            val message = try {
                takePlace(id, touches?.map { app.strata.vfs.Paths.normalize(it) }, coroutineContext.job)
                placed = true
                publish { it + RunningOperation(title, null, pausable, id) }
                var forAll: ConflictChoice? = null
                val opScope = OperationScope(
                    report = { p -> publish { list -> list.map { if (it.id == id) it.copy(progress = p) else it } } },
                    onConflict = { existing ->
                        forAll ?: run {
                            val answer = CompletableDeferred<Pair<ConflictChoice, Boolean>>()
                            val prompt = ConflictPrompt(existing, answer, title)
                            prompts.update { it + prompt }
                            _conflict.value = prompts.value.firstOrNull()
                            val (choice, all) = try {
                                answer.await()
                            } finally {
                                prompts.update { list -> list.filter { it !== prompt } }
                                _conflict.value = prompts.value.firstOrNull()
                            }
                            if (all) forAll = choice
                            choice
                        }
                    },
                )
                opScope.block()
            } catch (_: CancellationException) {
                "Cancelled: $title"
            } catch (e: Exception) {
                e.message ?: "Something went wrong"
            } finally {
                publish { list -> list.filter { it.id != id } }
                if (placed) kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { leavePlace(id) }
                _pending.update { it - 1 }
            }
            _finished.tryEmit(message)
            app.strata.widget.ListWidget.refreshAll(context.applicationContext)
        }
    }

    /** Answers the name clash being asked about now; another job's question, if any, comes next. */
    fun answerConflict(choice: ConflictChoice, forAll: Boolean) {
        _conflict.value?.answer?.complete(choice to forAll)
    }

    /** Stops the running job [id]; the others and those waiting go on. */
    fun cancel(id: Long) {
        slots.value.firstOrNull { it.id == id }?.job?.cancel()
    }

    /** Stops the first running job. Kept for places that show one job. */
    fun cancelCurrent() {
        _active.value.firstOrNull()?.let { cancel(it.id) }
    }

    /** Stops every running job; waiting ones still run. */
    fun cancelAll() {
        slots.value.forEach { it.job.cancel() }
    }

    private fun startService(context: Context) {
        try {
            ContextCompat.startForegroundService(
                context.applicationContext,
                Intent(context.applicationContext, OperationService::class.java),
            )
        } catch (_: Exception) {
            // Not allowed right now (app in background). The operation still runs in-process.
        }
    }
}

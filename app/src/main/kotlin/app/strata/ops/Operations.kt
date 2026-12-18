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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** [pausable] is true for copies and moves, which can be stopped and gone on with later. */
data class RunningOperation(val title: String, val progress: Progress?, val pausable: Boolean = false)

data class ConflictPrompt(val existing: FileEntry, val answer: CompletableDeferred<Pair<ConflictChoice, Boolean>>)

/** What an operation can use while it runs. */
class OperationScope internal constructor(
    val report: (Progress) -> Unit,
    /** Asks the person what to do about a name clash; remembers "for all" answers. */
    val onConflict: suspend (FileEntry) -> ConflictChoice,
)

/**
 * The app-wide queue of file operations. Operations run one at a time and outlive
 * the screen that started them; [OperationService] keeps the app alive meanwhile.
 */
object Operations {
    /** Normal storage access, the privileged helper for the paths that need it, and network connections. */
    val fs: RoutingFileSystem = RoutingFileSystem(LocalFileSystem(), Net.mounts) { Elevated.fileSystem }
    val engine = FileOperations()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Mutex()
    private var currentJob: Job? = null

    private val _running = MutableStateFlow<RunningOperation?>(null)
    val running: StateFlow<RunningOperation?> = _running.asStateFlow()

    /** Operations running or waiting their turn. */
    private val _pending = MutableStateFlow(0)
    val pending: StateFlow<Int> = _pending.asStateFlow()

    private val _conflict = MutableStateFlow<ConflictPrompt?>(null)
    val conflict: StateFlow<ConflictPrompt?> = _conflict.asStateFlow()

    private val _finished = MutableSharedFlow<String>(extraBufferCapacity = 16)
    /** One message per finished operation, e.g. "Copied 3 items". */
    val finished: SharedFlow<String> = _finished.asSharedFlow()

    /** Set when the running copy or move was asked to pause, not to stop for good. */
    @Volatile private var pausing = false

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
        enqueue(context, title, pausable = true) {
            TransferLog.update(id) { it.copy(state = TransferState.RUNNING) }
            pausing = false
            val options = app.strata.vfs.TransferOptions(resume = resumeOf != null, keepParts = { pausing })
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
                buildString {
                    append(if (move) "Moved " else "Copied ").append(if (result.done == 1) "1 item" else "${result.done} items")
                    if (result.skipped > 0) append(", skipped ${result.skipped}")
                    if (result.failed.isNotEmpty()) append(", ${result.failed.size} failed: ${result.failed.first().second}")
                }
            } catch (e: CancellationException) {
                val paused = pausing
                pausing = false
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

    /** Stops the running copy or move but keeps what it has written, so it can be gone on with. */
    fun pauseCurrent() {
        if (_running.value?.pausable != true) return
        pausing = true
        currentJob?.cancel()
    }

    fun enqueue(context: Context, title: String, pausable: Boolean = false, block: suspend OperationScope.() -> String) {
        _pending.update { it + 1 }
        startService(context)
        scope.launch {
            val message = try {
                lock.withLock {
                    currentJob = coroutineContext.job
                    _running.value = RunningOperation(title, null, pausable)
                    var forAll: ConflictChoice? = null
                    val opScope = OperationScope(
                        report = { p -> _running.value = RunningOperation(title, p, pausable) },
                        onConflict = { existing ->
                            forAll ?: run {
                                val answer = CompletableDeferred<Pair<ConflictChoice, Boolean>>()
                                _conflict.value = ConflictPrompt(existing, answer)
                                val (choice, all) = try {
                                    answer.await()
                                } finally {
                                    _conflict.value = null
                                }
                                if (all) forAll = choice
                                choice
                            }
                        },
                    )
                    opScope.block()
                }
            } catch (_: CancellationException) {
                "Cancelled: $title"
            } catch (e: Exception) {
                e.message ?: "Something went wrong"
            } finally {
                _running.value = null
                _conflict.value = null
                _pending.update { it - 1 }
            }
            _finished.tryEmit(message)
        }
    }

    fun answerConflict(choice: ConflictChoice, forAll: Boolean) {
        _conflict.value?.answer?.complete(choice to forAll)
    }

    /** Stops the operation that is running now; queued ones still run. */
    fun cancelCurrent() {
        currentJob?.cancel()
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

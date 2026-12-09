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

data class RunningOperation(val title: String, val progress: Progress?)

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

    fun enqueue(context: Context, title: String, block: suspend OperationScope.() -> String) {
        _pending.update { it + 1 }
        startService(context)
        scope.launch {
            val message = try {
                lock.withLock {
                    currentJob = coroutineContext.job
                    _running.value = RunningOperation(title, null)
                    var forAll: ConflictChoice? = null
                    val opScope = OperationScope(
                        report = { p -> _running.value = RunningOperation(title, p) },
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

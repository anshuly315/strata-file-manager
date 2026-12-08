package app.strata.browser

import android.os.Environment
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.strata.vfs.ConflictChoice
import app.strata.vfs.FileEntry
import app.strata.vfs.FileOperations
import app.strata.vfs.FileSystem
import app.strata.vfs.ListOptions
import app.strata.vfs.LocalFileSystem
import app.strata.vfs.Paths
import app.strata.vfs.Progress
import app.strata.vfs.arrange
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class Clipboard(val paths: List<String>, val cut: Boolean)

data class RunningOperation(val title: String, val progress: Progress?)

data class ConflictPrompt(val existing: FileEntry, val answer: CompletableDeferred<Pair<ConflictChoice, Boolean>>)

data class BrowserState(
    val root: String,
    val path: String,
    val entries: List<FileEntry> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null,
    val options: ListOptions = ListOptions(),
    val selection: Set<String> = emptySet(),
    val clipboard: Clipboard? = null,
    val operation: RunningOperation? = null,
    val conflict: ConflictPrompt? = null,
    val message: String? = null,
) {
    val selecting: Boolean get() = selection.isNotEmpty()
    val canGoUp: Boolean get() = Paths.normalize(path) != Paths.normalize(root)
}

class BrowserViewModel : ViewModel() {
    private val fs: FileSystem = LocalFileSystem()
    private val ops = FileOperations()
    private val root: String = Environment.getExternalStorageDirectory().absolutePath
    private var raw: List<FileEntry> = emptyList()
    private var job: Job? = null

    private val _state = MutableStateFlow(BrowserState(root = root, path = root))
    val state: StateFlow<BrowserState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun open(path: String) {
        _state.update { it.copy(path = Paths.normalize(path), selection = emptySet(), options = it.options.copy(filter = "")) }
        refresh()
    }

    /** Returns false when already at the top, so the caller can leave the app. */
    fun goUp(): Boolean {
        val s = _state.value
        if (s.selecting) {
            clearSelection()
            return true
        }
        if (!s.canGoUp) return false
        open(Paths.parent(s.path) ?: s.root)
        return true
    }

    fun refresh() {
        val path = _state.value.path
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                raw = fs.list(path)
                _state.update { if (it.path == path) it.copy(loading = false, entries = raw.arrange(it.options)) else it }
            } catch (e: Exception) {
                raw = emptyList()
                _state.update { if (it.path == path) it.copy(loading = false, entries = emptyList(), error = e.message) else it }
            }
        }
    }

    fun setOptions(options: ListOptions) {
        _state.update { it.copy(options = options, entries = raw.arrange(options)) }
    }

    fun toggle(entry: FileEntry) {
        _state.update {
            it.copy(selection = if (entry.path in it.selection) it.selection - entry.path else it.selection + entry.path)
        }
    }

    fun selectAll() = _state.update { s -> s.copy(selection = s.entries.map { it.path }.toSet()) }

    fun clearSelection() = _state.update { it.copy(selection = emptySet()) }

    fun copySelection(cut: Boolean) {
        _state.update { it.copy(clipboard = Clipboard(it.selection.toList(), cut), selection = emptySet()) }
    }

    fun clearClipboard() = _state.update { it.copy(clipboard = null) }

    fun showMessage(text: String) = _state.update { it.copy(message = text) }

    fun dismissMessage() = _state.update { it.copy(message = null) }

    fun paste() {
        val s = _state.value
        val clip = s.clipboard ?: return
        val target = s.path
        val verb = if (clip.cut) "Moving" else "Copying"
        launchOperation("$verb ${count(clip.paths.size)}") { report ->
            var forAll: ConflictChoice? = null
            val onConflict: suspend (FileEntry) -> ConflictChoice = { existing ->
                forAll ?: run {
                    val answer = CompletableDeferred<Pair<ConflictChoice, Boolean>>()
                    _state.update { it.copy(conflict = ConflictPrompt(existing, answer)) }
                    val (choice, all) = try {
                        answer.await()
                    } finally {
                        _state.update { it.copy(conflict = null) }
                    }
                    if (all) forAll = choice
                    choice
                }
            }
            val sources = clip.paths.map { fs to it }
            val result = if (clip.cut) {
                ops.move(sources, fs, target, onConflict, report)
            } else {
                ops.copy(sources, fs, target, onConflict, report)
            }
            if (clip.cut) _state.update { it.copy(clipboard = null) }
            summary(if (clip.cut) "Moved" else "Copied", result.done, result.skipped, result.failed)
        }
    }

    fun answerConflict(choice: ConflictChoice, forAll: Boolean) {
        _state.value.conflict?.answer?.complete(choice to forAll)
    }

    fun deleteSelection() {
        val paths = _state.value.selection.toList()
        _state.update { it.copy(selection = emptySet()) }
        launchOperation("Deleting ${count(paths.size)}") { report ->
            val result = ops.delete(paths.map { fs to it }, report)
            summary("Deleted", result.done, 0, result.failed)
        }
    }

    fun createFolder(name: String) = simple { fs.createDirectory(_state.value.path, name.trim()); null }

    fun createFile(name: String) = simple { fs.createFile(_state.value.path, name.trim()); null }

    fun rename(path: String, newName: String) = simple {
        fs.rename(path, newName.trim())
        _state.update { it.copy(selection = emptySet()) }
        null
    }

    fun cancelOperation() {
        job?.cancel()
    }

    private fun simple(block: suspend () -> String?) {
        viewModelScope.launch {
            val message = try {
                block()
            } catch (e: Exception) {
                e.message ?: "Something went wrong"
            }
            _state.update { it.copy(message = message) }
            refresh()
        }
    }

    private fun launchOperation(title: String, block: suspend ((Progress) -> Unit) -> String) {
        if (job?.isActive == true) {
            _state.update { it.copy(message = "Another operation is still running") }
            return
        }
        _state.update { it.copy(operation = RunningOperation(title, null)) }
        job = viewModelScope.launch {
            val message = try {
                block { p -> _state.update { it.copy(operation = RunningOperation(title, p)) } }
            } catch (_: CancellationException) {
                "Cancelled"
            } catch (e: Exception) {
                e.message ?: "Something went wrong"
            }
            _state.update { it.copy(operation = null, conflict = null, message = message) }
            refresh()
        }
    }

    private fun count(n: Int) = if (n == 1) "1 item" else "$n items"

    private fun summary(verb: String, done: Int, skipped: Int, failed: List<Pair<String, String>>): String {
        val parts = mutableListOf("$verb ${count(done)}")
        if (skipped > 0) parts += "skipped $skipped"
        if (failed.isNotEmpty()) parts += "${failed.size} failed: ${failed.first().second}"
        return parts.joinToString(", ")
    }
}

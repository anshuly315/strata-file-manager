package app.strata.home

import android.app.Application
import android.os.Environment
import android.os.StatFs
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.strata.Prefs
import app.strata.browser.BrowserViewModel
import app.strata.ops.Operations
import app.strata.vfs.FileEntry
import app.strata.vfs.Paths
import app.strata.vfs.Progress
import app.strata.vfs.StorageScan
import app.strata.vfs.StorageScanner
import app.strata.vfs.Trash
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** One storage volume: the phone's own storage, an SD card or a USB drive. */
data class Volume(val label: String, val path: String, val total: Long, val free: Long, val removable: Boolean) {
    val used: Long get() = (total - free).coerceAtLeast(0)
}

data class HomeState(
    val volumes: List<Volume> = emptyList(),
    /** null until the first scan has finished. */
    val scan: StorageScan? = null,
    val scanning: Boolean = false,
    /** Groups of identical files; null until the person asks for them. */
    val duplicates: List<List<FileEntry>>? = null,
    val findingDuplicates: Boolean = false,
    val duplicateProgress: Float = 0f,
)

/** Keeps the home screen's picture of the phone's storage: volumes, categories and cleanup lists. */
class HomeViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = Prefs(app)
    private val root: File = Environment.getExternalStorageDirectory()
    private val trash = Trash(Paths.join(root.absolutePath, BrowserViewModel.TRASH_DIR))

    private val _state = MutableStateFlow(HomeState())
    val state: StateFlow<HomeState> = _state.asStateFlow()

    private var stale = true
    private var visible = 0
    private var scanJob: Job? = null
    private var duplicateJob: Job? = null

    init {
        viewModelScope.launch {
            // Any copy, move or delete can change the numbers.
            Operations.finished.collect {
                stale = true
                _state.update { it.copy(duplicates = null) }
                if (visible > 0) refreshIfStale()
            }
        }
    }

    /** Told by the home screens when they appear and go, so scans only run while someone is looking. */
    fun setVisible(on: Boolean) {
        visible = (visible + if (on) 1 else -1).coerceAtLeast(0)
        if (on) refreshIfStale()
    }

    /** Scans again if files may have changed since the last scan. */
    private fun refreshIfStale() {
        if (stale && scanJob?.isActive != true) refresh()
    }

    fun refresh() {
        stale = false
        scanJob?.cancel()
        _state.update { it.copy(scanning = true) }
        scanJob = viewModelScope.launch {
            val volumes = withContext(Dispatchers.IO) { readVolumes() }
            _state.update { it.copy(volumes = volumes) }
            val scan = withContext(Dispatchers.IO) {
                val roots = volumes.map { File(it.path) }
                StorageScanner.scan(
                    roots = roots,
                    // Other apps' private folders can't be read without elevated access.
                    skip = roots.flatMap { listOf(File(it, "Android/data").absolutePath, File(it, "Android/obb").absolutePath) }.toSet(),
                    downloads = roots.map { File(it, Environment.DIRECTORY_DOWNLOADS) },
                    isCancelled = { !isActive },
                )
            }
            if (isActive) _state.update { it.copy(scan = scan, scanning = false) }
        }
    }

    /** Compares file contents to find true copies. This reads a lot, so it only runs when asked. */
    fun findDuplicates() {
        val scan = _state.value.scan ?: return
        if (duplicateJob?.isActive == true) return
        _state.update { it.copy(findingDuplicates = true, duplicateProgress = 0f) }
        duplicateJob = viewModelScope.launch {
            val groups = withContext(Dispatchers.IO) {
                StorageScanner.duplicates(scan.sameSize, isCancelled = { !isActive }) { p ->
                    _state.update { it.copy(duplicateProgress = p) }
                }
            }
            _state.update { it.copy(duplicates = if (isActive) groups else it.duplicates, findingDuplicates = false) }
        }
    }

    fun cancelDuplicates() {
        duplicateJob?.cancel()
        _state.update { it.copy(findingDuplicates = false) }
    }

    /** True if deleting from the home screen goes to the recycle bin first. */
    val usesTrash: Boolean get() = prefs.useTrash

    /** Deletes [files] in the background: into the recycle bin when it is on and can take them. */
    fun delete(files: List<FileEntry>) {
        if (files.isEmpty()) return
        val toBin = prefs.useTrash
        val count = if (files.size == 1) "1 item" else "${files.size} items"
        Operations.enqueue(getApplication(), "${if (toBin) "Moving to recycle bin" else "Deleting"} $count") {
            var done = 0
            var failed = 0
            files.forEachIndexed { i, file ->
                currentCoroutineContext().ensureActive()
                report(Progress(i, files.size, i.toLong(), files.size.toLong(), file.name))
                try {
                    if (!(toBin && !trash.contains(file.path) && trash.put(file.path))) Operations.fs.delete(file.path)
                    done++
                } catch (_: Exception) {
                    failed++
                }
            }
            val verb = if (toBin) "Moved to recycle bin:" else "Deleted"
            "$verb ${if (done == 1) "1 item" else "$done items"}" + if (failed > 0) ", $failed failed" else ""
        }
    }

    private fun readVolumes(): List<Volume> {
        val app = getApplication<Application>()
        val volumes = ArrayList<Volume>()
        volumes += volume("Internal storage", root, removable = false) ?: Volume("Internal storage", root.absolutePath, 0, 0, false)
        // Each extra volume shows up as an app folder on it: .../Android/data/<package>/files.
        app.getExternalFilesDirs(null).drop(1).filterNotNull().forEach { dir ->
            val path = dir.absolutePath.substringBefore("/Android/", "")
            if (path.isNotEmpty() && path != root.absolutePath) {
                volume(if (volumes.size == 1) "SD card" else "Storage ${volumes.size}", File(path), removable = true)?.let { volumes += it }
            }
        }
        return volumes
    }

    private fun volume(label: String, dir: File, removable: Boolean): Volume? = try {
        val stat = StatFs(dir.absolutePath)
        Volume(label, dir.absolutePath, stat.totalBytes, stat.availableBytes, removable)
    } catch (_: Exception) {
        null
    }
}

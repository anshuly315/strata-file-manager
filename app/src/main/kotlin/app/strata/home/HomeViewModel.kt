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
data class Volume(
    val label: String,
    val path: String,
    val total: Long,
    val free: Long,
    val removable: Boolean,
    /** Android's id for the volume (e.g. "1A2B-3C4D"), for removable ones. */
    val uuid: String? = null,
    /**
     * True when Android doesn't let apps read the drive by its path (common for USB drives): it then opens
     * through Android's folder chooser, which gives Strata access to it.
     */
    val needsPicker: Boolean = false,
) {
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

    /** Drives and cards coming and going: the list of volumes is read again. */
    private val mounts = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context, intent: android.content.Intent) {
            stale = true
            viewModelScope.launch {
                // Android finishes mounting a moment after it says so.
                kotlinx.coroutines.delay(800)
                val volumes = withContext(Dispatchers.IO) { readVolumes() }
                _state.update { it.copy(volumes = volumes) }
            }
        }
    }

    init {
        val filter = android.content.IntentFilter().apply {
            addAction(android.content.Intent.ACTION_MEDIA_MOUNTED)
            addAction(android.content.Intent.ACTION_MEDIA_UNMOUNTED)
            addAction(android.content.Intent.ACTION_MEDIA_EJECT)
            addAction(android.content.Intent.ACTION_MEDIA_REMOVED)
            addAction(android.content.Intent.ACTION_MEDIA_BAD_REMOVAL)
            addDataScheme("file")
        }
        androidx.core.content.ContextCompat.registerReceiver(app, mounts, filter, androidx.core.content.ContextCompat.RECEIVER_EXPORTED)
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
                val roots = volumes.filter { !it.needsPicker }.map { File(it.path) }
                StorageScanner.scan(
                    roots = roots,
                    // Other apps' private folders can't be read without elevated access.
                    skip = roots.flatMap { listOf(File(it, "Android/data").absolutePath, File(it, "Android/obb").absolutePath) }.toSet(),
                    downloads = roots.map { File(it, Environment.DIRECTORY_DOWNLOADS) },
                    isCancelled = { !isActive },
                )
            }
            if (isActive) {
                _state.update { it.copy(scan = scan, scanning = false) }
                // One snapshot a day, for the analyser's "over time" chart.
                withContext(Dispatchers.IO) { StorageHistory.record(getApplication(), scan) }
                withContext(Dispatchers.IO) { app.strata.widget.WidgetData.keepRecent(getApplication(), scan.recent.map { it.path }) }
            }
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
        val touches = files.map { it.path } + (if (toBin) listOf(Paths.join(root.absolutePath, BrowserViewModel.TRASH_DIR)) else emptyList())
        Operations.enqueue(getApplication(), "${if (toBin) "Moving to recycle bin" else "Deleting"} $count", touches = touches) {
            var done = 0
            var failed = 0
            val binned = ArrayList<app.strata.vfs.ChangeStep>()
            files.forEachIndexed { i, file ->
                currentCoroutineContext().ensureActive()
                report(Progress(i, files.size, i.toLong(), files.size.toLong(), file.name))
                try {
                    val number = if (toBin && !trash.contains(file.path)) trash.bin(file.path) else null
                    if (number == null) Operations.fs.delete(file.path) else binned += app.strata.vfs.ChangeStep(file.path, number)
                    done++
                } catch (_: Exception) {
                    failed++
                }
            }
            val verb = if (toBin) "Moved to recycle bin:" else "Deleted"
            val said = "$verb ${if (done == 1) "1 item" else "$done items"}" + if (failed > 0) ", $failed failed" else ""
            app.strata.ops.ChangeLog.add(app.strata.vfs.ChangeKind.BINNED, binned, said, lost = done - binned.size)
        }
    }

    override fun onCleared() {
        runCatching { getApplication<Application>().unregisterReceiver(mounts) }
        super.onCleared()
    }

    private fun readVolumes(): List<Volume> {
        val app = getApplication<Application>()
        val volumes = ArrayList<Volume>()
        volumes += volume("Internal storage", root, removable = false) ?: Volume("Internal storage", root.absolutePath, 0, 0, false)
        val seen = HashSet<String>().apply { add(root.absolutePath) }
        // Every card and drive Android has mounted, USB drives included.
        val manager = app.getSystemService(android.os.storage.StorageManager::class.java)
        manager?.storageVolumes?.forEach { v ->
            if (v.isPrimary) return@forEach
            val state = v.state
            if (state != Environment.MEDIA_MOUNTED && state != Environment.MEDIA_MOUNTED_READ_ONLY) return@forEach
            val dir = volumeDir(v)
            val label = runCatching { v.getDescription(app) }.getOrNull()?.takeIf { it.isNotBlank() } ?: if (volumes.size == 1) "SD card" else "Storage ${volumes.size}"
            val readable = dir != null && dir.canRead() && dir.list() != null
            if (dir != null && !seen.add(dir.absolutePath)) return@forEach
            val found = if (readable) volume(label, dir!!, removable = true)?.copy(uuid = v.uuid) else null
            volumes += found ?: Volume(label, dir?.absolutePath ?: "usb:${v.uuid ?: volumes.size}", 0, 0, true, uuid = v.uuid, needsPicker = true)
        }
        // Older ways of finding a card, for phones whose storage list leaves it out.
        app.getExternalFilesDirs(null).drop(1).filterNotNull().forEach { dir ->
            val path = dir.absolutePath.substringBefore("/Android/", "")
            if (path.isNotEmpty() && seen.add(path)) {
                volume(if (volumes.size == 1) "SD card" else "Storage ${volumes.size}", File(path), removable = true)?.let { volumes += it }
            }
        }
        return volumes
    }

    /** Where a volume is mounted, or null when Android doesn't say. */
    private fun volumeDir(v: android.os.storage.StorageVolume): File? {
        if (android.os.Build.VERSION.SDK_INT >= 30) return v.directory
        return runCatching { v.javaClass.getMethod("getPathFile").invoke(v) as? File }.getOrNull()
            ?: v.uuid?.let { File("/storage/$it") }?.takeIf { it.exists() }
    }

    /** The chooser that opens straight at a drive Strata can't read by path, or null if the drive has gone. */
    fun pickerFor(volume: Volume): android.content.Intent? {
        val manager = getApplication<Application>().getSystemService(android.os.storage.StorageManager::class.java) ?: return null
        val v = manager.storageVolumes.firstOrNull { it.uuid != null && it.uuid == volume.uuid } ?: return null
        return if (android.os.Build.VERSION.SDK_INT >= 29) v.createOpenDocumentTreeIntent() else null
    }

    private fun volume(label: String, dir: File, removable: Boolean): Volume? = try {
        val stat = StatFs(dir.absolutePath)
        Volume(label, dir.absolutePath, stat.totalBytes, stat.availableBytes, removable)
    } catch (_: Exception) {
        null
    }
}

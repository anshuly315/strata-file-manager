package app.strata.browser

import app.strata.net.OfflineFiles
import kotlinx.coroutines.isActive
import app.strata.settings.AppSettings
import app.strata.vfs.FileSystemException
import app.strata.vfs.RenamePlan
import app.strata.vfs.BatchRename
import app.strata.vfs.AesCrypt
import app.strata.vfs.Archives
import app.strata.vfs.DamagedFileException
import app.strata.vfs.FileParts
import app.strata.vfs.WrongPasswordException
import app.strata.tools.extractArchive
import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.os.Environment
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.strata.Prefs
import app.strata.ViewMode
import app.strata.GRID_DEFAULT
import app.strata.GRID_COLUMNS
import app.strata.GRID_FILLS
import app.strata.GRID_FILL_DEFAULT
import app.strata.LIST_SCALES
import app.strata.elevated.Elevated
import app.strata.elevated.RoutingFileSystem
import app.strata.ops.ChangeLog
import app.strata.widget.ListWidget
import app.strata.ops.Operations
import app.strata.vfs.FileEntry
import app.strata.vfs.ListOptions
import app.strata.vfs.NamePattern
import app.strata.vfs.SortKey
import app.strata.vfs.Paths
import app.strata.net.Net
import app.strata.vfs.Progress
import app.strata.vfs.SearchQuery
import app.strata.vfs.PlainSearch
import app.strata.vfs.TrashItem
import app.strata.vfs.putFile
import app.strata.vfs.tidy
import app.strata.vfs.arrange
import app.strata.vfs.search
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import app.strata.vfs.FolderSync
import app.strata.vfs.SyncMode
import app.strata.vfs.SyncPlan
import kotlinx.coroutines.withContext
import java.io.File

data class Clipboard(val paths: List<String>, val cut: Boolean)

/** A recursive search shown in place of a tab's folder listing. */
data class DeepSearch(
    val text: String,
    /** Index into [SIZE_FILTERS]. */
    val size: Int = 0,
    /** Index into [AGE_FILTERS]. */
    val age: Int = 0,
    /** True when the text is looked for inside files rather than in their names. */
    val inside: Boolean = false,
    /** Set when this is not a search but a list kept by Strata, such as "Favourites". */
    val title: String? = null,
    val results: List<FileEntry> = emptyList(),
    val running: Boolean = true,
    /** What was understood of a search in everyday words, e.g. ["Videos", "Last week"]; empty for a plain name search. */
    val understood: List<String> = emptyList(),
    /** The finer choices from the Options dialog. */
    val options: SearchOptions = SearchOptions(),
)

/** A search's finer choices, as MiXplorer offers them. */
data class SearchOptions(
    /** Labels from [SEARCH_KINDS]; empty means every kind. */
    val kinds: Set<String> = emptySet(),
    val regex: Boolean = false,
    val matchCase: Boolean = false,
    val foldersOnly: Boolean = false,
    /** Null follows "Show hidden files". */
    val hidden: Boolean? = null,
    /** From the top of the storage rather than the open folder. */
    val everywhere: Boolean = false,
    val skipNoSearch: Boolean = true,
    /** Sizes in MB and ages in days; null leaves that end open. They override the quick chips. */
    val minMb: Long? = null,
    val maxMb: Long? = null,
    val newerDays: Int? = null,
    val olderDays: Int? = null,
    /** Also look at the names inside archives. */
    val insideArchives: Boolean = false,
) {
    /** How many choices differ from a plain search, for the chip's count. */
    val count: Int get() = listOf(kinds.isNotEmpty(), regex, matchCase, foldersOnly, hidden != null, everywhere, !skipNoSearch,
        minMb != null || maxMb != null, newerDays != null || olderDays != null, insideArchives).count { it }
}

val SEARCH_KINDS: List<Pair<String, Set<String>>> = listOf(
    "Pictures" to app.strata.vfs.FileTypes.images,
    "Videos" to app.strata.vfs.FileTypes.videos,
    "Audio" to app.strata.vfs.FileTypes.audio,
    "Documents" to app.strata.vfs.FileTypes.documents,
    "PDFs" to setOf("pdf"),
    "Archives" to app.strata.vfs.FileTypes.archives,
    "Apps" to app.strata.vfs.FileTypes.apps,
    "Code" to app.strata.vfs.FileTypes.code,
)

val SIZE_FILTERS: List<Pair<String, Long?>> = listOf(
    "Any size" to null, "Over 1 MB" to (1L shl 20), "Over 100 MB" to (100L shl 20), "Over 1 GB" to (1L shl 30),
)
val AGE_FILTERS: List<Pair<String, Int?>> = listOf(
    "Any time" to null, "Last 24 hours" to 1, "Last 7 days" to 7, "Last 30 days" to 30,
)

/** A set of tabs saved under a name, to bring back later in one tap. */
/** Folders opened since Strata started, for marking them in lists when Settings asks for it. */
object Visited {
    private val paths = androidx.compose.runtime.mutableStateMapOf<String, Boolean>()
    fun add(path: String) { if (app.strata.settings.AppSettings.markVisited) paths[path] = true }
    operator fun contains(path: String) = path in paths
    fun clear() = paths.clear()
}

data class Workspace(val name: String, val paths: List<String>)

/** A folder's own sort order and view, kept apart from the general choice. */
data class FolderLook(val sortKey: SortKey, val descending: Boolean, val viewMode: ViewMode)

data class TabState(
    val id: Long,
    val path: String,
    val entries: List<FileEntry> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null,
    val filter: String = "",
    val selection: Set<String> = emptySet(),
    val search: DeepSearch? = null,
    /** Goes up by one each time the list is asked to go back to its top. */
    val toTop: Int = 0,
    /** Folders visited before this one, oldest first, for Back in history. */
    val past: List<String> = emptyList(),
    /** Folders left by going back, nearest first, for Forward. */
    val ahead: List<String> = emptyList(),
    /** How much of [past] was there when the tab was last entered from Home: Back by history stops at it. */
    val entered: Int = 0,
    /** Kept at the front, left out of "Close others", and opened again the next time Strata starts. */
    val pinned: Boolean = false,
) {
    val selecting: Boolean get() = selection.isNotEmpty()
    /** What the list shows: search results while searching, otherwise the folder. */
    val shown: List<FileEntry> get() = search?.results ?: entries
}

data class BrowserState(
    val root: String,
    val tabs: List<TabState>,
    val activeId: Long,
    /** The tab in the second pane when the screen is wide enough for two. */
    val companionId: Long? = null,
    val options: ListOptions = ListOptions(),
    val viewMode: ViewMode = ViewMode.LIST,
    /** Sizes set by pinching: an index into GRID_COLUMNS, GRID_FILLS and LIST_SCALES. */
    val gridSize: Int = GRID_DEFAULT,
    /** The same with the screen on its side. */
    val gridSizeWide: Int = GRID_DEFAULT,
    val gridFill: Int = GRID_FILL_DEFAULT,
    val listSize: Int = 0,
    /** Folders that keep a sort order and view of their own, by path. */
    val folderLooks: Map<String, FolderLook> = emptyMap(),
    /** Looks that folders ask for in their own .strata file; the person's own choice comes first. */
    val dotLooks: Map<String, FolderLook> = emptyMap(),
    val clipboard: Clipboard? = null,
    val workspaces: List<Workspace> = emptyList(),
    /** Searches kept under a name ("smart folders"), in the order they were saved. */
    val smart: List<SavedSearch> = emptyList(),
    /** Files and folders marked as favourites, by path, oldest first. */
    val favourites: List<String> = emptyList(),
    /** Tagged paths, each with its tag colours as bits (see TAG_COLOURS). */
    val tags: Map<String, Int> = emptyMap(),
    /** Sets copied or cut earlier and not pasted yet, newest first. The paste bar can bring one back. */
    val shelf: List<Clipboard> = emptyList(),
    val bookmarks: List<String> = emptyList(),
    /** Bookmarks put in named groups: path to group. */
    val bookmarkGroups: Map<String, String> = emptyMap(),
    val recents: List<String> = emptyList(),
    val useTrash: Boolean = true,
    val panes: app.strata.ui.PaneChoice = app.strata.ui.PaneChoice.AUTO,
    val message: String? = null,
    /** The message offers Undo for this change. */
    val messageUndo: app.strata.vfs.Change? = null,
) {
    val active: TabState get() = tabs.firstOrNull { it.id == activeId } ?: tabs.first()
    fun canGoUp(tab: TabState): Boolean = Paths.normalize(tab.path) != "/"

    /** The folder's own look, if it was given one. Search results always use the general choice. */
    fun lookOf(tab: TabState): FolderLook? =
        if (tab.search != null) null else Paths.normalize(tab.path).let { folderLooks[it] ?: dotLooks[it] }
    fun optionsFor(tab: TabState): ListOptions =
        lookOf(tab)?.let { options.copy(sortKey = it.sortKey, descending = it.descending) } ?: options
    fun viewFor(tab: TabState): ViewMode = lookOf(tab)?.viewMode ?: viewMode
}

class BrowserViewModel(app: Application, private val kept: androidx.lifecycle.SavedStateHandle) : AndroidViewModel(app) {
    private val prefs = Prefs(app)
    private val fs = Operations.fs
    private val root: String = Environment.getExternalStorageDirectory().absolutePath
    val trash = Bins.trash(getApplication())

    private val raw = mutableMapOf<Long, List<FileEntry>>()

    /** What a folder held when it was left, and as it was sorted then. */
    private class Left(val raw: List<FileEntry>, val entries: List<FileEntry>, val options: ListOptions)

    /** Folders left lately, so that Back can show one at once while it is read again. Forgotten when files change. */
    private val left = LinkedHashMap<String, Left>()

    private fun keepLeft(tab: TabState) {
        val files = raw[tab.id] ?: return
        if (tab.loading || tab.error != null || tab.filter.isNotEmpty()) return
        left.remove(tab.path)
        left[tab.path] = Left(files, tab.entries, _state.value.optionsFor(tab))
        while (left.size > KEPT_LEFT) left.remove(left.keys.first())
    }

    /**
     * Items hidden in Strata only, by path: ones that can't take a dot in front of their name (Android's own
     * folder, or anything the phone won't let be renamed). They stay as they are for every other app.
     */
    private val keptHidden: MutableSet<String> by lazy { prefsOf("hidden").getStringSet("paths", emptySet()).orEmpty().toMutableSet() }
    private fun saveKeptHidden() = prefsOf("hidden").edit().putStringSet("paths", keptHidden.toSet()).apply()
    private fun marked(list: List<FileEntry>) =
        if (keptHidden.isEmpty()) list else list.map { if (!it.isHidden && it.path in keptHidden) it.copy(isHidden = true) else it }
    private val searchJobs = mutableMapOf<Long, Job>()
    private var nextId = 1L

    /**
     * The tabs to start with: the pinned ones at the front, then a tab at the phone's storage. When Android closed
     * Strata in the background to free memory, the folders that were open then come back instead.
     */
    private val startTabs: List<TabState> = run {
        val pinned = prefs.pinnedTabs.mapIndexed { i, p -> TabState(id = -1L - i, path = p, pinned = true) }
        val open = kept.get<ArrayList<String>>(KEPT_TABS).orEmpty()
        if (open.isEmpty()) pinned + TabState(id = 0, path = root)
        else pinned + open.mapIndexed { i, p -> TabState(id = if (i == 0) 0 else nextId++, path = p) }
    }

    private val _state = MutableStateFlow(
        BrowserState(
            root = root,
            // Pinned tabs come back at the front, then a tab at the phone's storage to start in.
            tabs = startTabs,
            activeId = startTabs.getOrNull(kept.get<Int>(KEPT_ACTIVE) ?: -1)?.id ?: 0,
            options = prefs.listOptions.copy(pinned = prefs.pinned.toSet(), hide = prefs.hidePatterns, shuffleSeed = System.nanoTime()),
            viewMode = prefs.viewMode,
            gridSize = prefs.gridSize,
            gridSizeWide = prefs.gridSizeWide,
            gridFill = prefs.gridFill,
            listSize = prefs.listSize,
            folderLooks = prefs.folderLooks,
            workspaces = prefs.workspaces,
            smart = readSmart(),
            favourites = prefs.favourites,
            tags = prefs.tags,
            bookmarks = prefs.bookmarks,
            bookmarkGroups = prefs.bookmarkGroups,
            recents = prefs.recents,
            useTrash = prefs.useTrash,
            panes = prefs.panes,
        ),
    )
    val state: StateFlow<BrowserState> = _state.asStateFlow()

    init {
        _state.value.tabs.forEach { load(it.id) }
        viewModelScope.launch {
            // Remembered for the case that Android closes Strata while it is in the background.
            _state.map { s -> s.tabs.filter { !it.pinned }.map { it.path } to s.tabs.indexOfFirst { it.id == s.activeId } }
                .distinctUntilChanged().collect { (paths, active) ->
                    kept[KEPT_TABS] = ArrayList(paths)
                    kept[KEPT_ACTIVE] = active
                }
        }
        SearchIndex.start(getApplication(), root)
        viewModelScope.launch {
            Operations.finished.collect { message ->
                _state.update { it.copy(message = message, messageUndo = ChangeLog.about(message)) }
                refreshAll()
            }
        }
        viewModelScope.launch {
            // Folders served by the helper appear or lock again when it connects or stops.
            Elevated.state.map { it.mode }.distinctUntilChanged().drop(1).collect { refreshAll() }
        }
        viewModelScope.launch {
            try {
                AppSettings.tidyBin(trash)
            } catch (_: Exception) {
            }
        }
    }

    // ---- Tabs ----

    fun focus(tabId: Long) {
        _state.update { s ->
            when {
                s.activeId == tabId || s.tabs.none { it.id == tabId } -> s
                s.companionId == tabId -> s.copy(activeId = tabId, companionId = s.activeId)
                else -> s.copy(activeId = tabId)
            }
        }
    }

    fun newTab(path: String? = null) {
        val id = nextId++
        _state.update { s ->
            val tab = TabState(id = id, path = Paths.real(path ?: s.active.path, storageRoot))
            val at = s.tabs.indexOfFirst { it.id == s.activeId } + 1
            s.copy(tabs = s.tabs.toMutableList().apply { add(at, tab) }, activeId = id, companionId = s.companionId ?: s.activeId)
        }
        load(id)
    }

    /** Sends a tab's list back to its top, as after a tap on the open tab or a double tap on the path. */
    fun scrollToTop(tabId: Long) = updateTab(tabId) { it.copy(toTop = it.toTop + 1) }

    /** Tabs closed since Strata started, newest last, to bring back. */
    private val closed = ArrayDeque<Pair<Int, TabState>>()
    val canReopen: Boolean get() = closed.isNotEmpty()

    /** Opens the tab closed last again, in its old place with its history. */
    fun reopenTab() {
        val (at, old) = closed.removeLastOrNull() ?: return
        val id = nextId++
        _state.update { s ->
            val front = s.tabs.count { it.pinned }
            val tab = TabState(id = id, path = old.path, past = old.past, ahead = old.ahead)
            s.copy(tabs = s.tabs.toMutableList().apply { add(at.coerceIn(front, size), tab) }, activeId = id, companionId = s.companionId ?: s.activeId)
        }
        load(id)
    }

    /** Pins a tab to the front of the strip, or lets it go again. */
    fun pinTab(tabId: Long) {
        _state.update { s ->
            val tab = s.tabs.firstOrNull { it.id == tabId } ?: return@update s
            val rest = s.tabs.filter { it.id != tabId }
            val at = rest.count { it.pinned }
            s.copy(tabs = rest.toMutableList().apply { add(at, tab.copy(pinned = !tab.pinned)) })
        }
        savePins()
    }

    private fun savePins() { prefs.pinnedTabs = _state.value.tabs.filter { it.pinned }.map { it.path }.distinct() }

    /** Closes the tabs to one side of [tabId]; pinned ones stay. */
    fun closeTabsBeside(tabId: Long, right: Boolean) {
        val tabs = _state.value.tabs
        val i = tabs.indexOfFirst { it.id == tabId }.takeIf { it >= 0 } ?: return
        val going = (if (right) tabs.drop(i + 1) else tabs.take(i)).filter { !it.pinned }.map { it.id }
        if (_state.value.activeId in going) focus(tabId)
        going.forEach(::closeTab)
    }

    /** Moves a tab [by] places along the strip (negative is left). */
    fun moveTab(tabId: Long, by: Int) {
        _state.update { s ->
            val i = s.tabs.indexOfFirst { it.id == tabId }
            val front = s.tabs.count { it.pinned }
            // Pinned tabs stay together at the front, the others after them.
            val j = (i + by).let { if (i >= 0 && s.tabs[i].pinned) it.coerceIn(0, front - 1) else it.coerceIn(front, s.tabs.lastIndex.coerceAtLeast(front)) }
            if (i < 0 || i == j) s else s.copy(tabs = s.tabs.toMutableList().apply { add(j, removeAt(i)) })
        }
    }

    /** Swaps the two panes on a wide screen: the panes follow the tabs' order, so the two tabs change places. */
    fun swapPanes() {
        _state.update { s ->
            val a = s.tabs.indexOfFirst { it.id == s.activeId }
            val b = s.tabs.indexOfFirst { it.id == s.companionId }
            if (a < 0 || b < 0 || a == b) s else s.copy(tabs = s.tabs.toMutableList().apply { val t = this[a]; this[a] = this[b]; this[b] = t })
        }
    }

    /** Closes every tab but [tabId] and the pinned ones. */
    fun closeOtherTabs(tabId: Long) {
        val others = _state.value.tabs.filter { it.id != tabId && !it.pinned }.map { it.id }
        focus(tabId)
        others.forEach(::closeTab)
    }

    /**
     * Copies what another app dropped on a pane into the pane's folder: files it shares by address, or its
     * text as a new text file. [done] runs once everything is read, to give back the right to read them.
     */
    fun receiveFromApp(tabId: Long, uris: List<android.net.Uri>, text: String?, done: () -> Unit) {
        val folder = _state.value.tabs.firstOrNull { it.id == tabId }?.takeIf { it.search == null }?.path
        if (folder == null) {
            done()
            return
        }
        val app = getApplication<Application>()
        val resolver = app.contentResolver
        val title = if (uris.isEmpty()) "Saving dropped text" else if (uris.size == 1) "Copying a dropped file" else "Copying ${uris.size} dropped files"
        Operations.enqueue(app, title) {
            try {
                val context = currentCoroutineContext()
                var saved = 0
                val failed = mutableListOf<Pair<String, String>>()
                if (uris.isEmpty() && !text.isNullOrEmpty()) {
                    val name = freeName(folder, "Dropped text.txt")
                    withContext(Dispatchers.IO) { fs.openOutput(Paths.join(folder, name)).use { it.write(text.toByteArray()) } }
                    saved++
                }
                for ((i, uri) in uris.withIndex()) {
                    context.ensureActive()
                    val offered = runCatching {
                        resolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                            if (c.moveToFirst()) c.getString(0) else null
                        }
                    }.getOrNull()
                    // Names from another app are only names: never a path that climbs out of the folder.
                    val plain = (offered ?: uri.lastPathSegment ?: "Dropped file").substringAfterLast('/').trim()
                        .takeIf { it.isNotEmpty() && it != "." && it != ".." } ?: "Dropped file"
                    report(Progress(i, uris.size, i.toLong(), uris.size.toLong(), plain))
                    val target = Paths.join(folder, freeName(folder, plain))
                    try {
                        withContext(Dispatchers.IO) {
                            val input = resolver.openInputStream(uri) ?: throw java.io.IOException("The other app gave nothing to read")
                            input.use { inp -> fs.putFile(target) { out, _ -> inp.copyTo(out) } }
                        }
                        saved++
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                        failed += plain to (e.message ?: "Couldn't copy it")
                    }
                }
                summary("Saved", saved, 0, failed)
            } finally {
                done()
            }
        }
    }

    /** Moves a bookmark from one place in the list to another, as when it is dragged in the drawer. */
    fun moveBookmark(from: Int, to: Int) {
        val list = _state.value.bookmarks.toMutableList()
        if (from !in list.indices || to !in list.indices || from == to) return
        list.add(to, list.removeAt(from))
        prefs.bookmarks = list
        _state.update { it.copy(bookmarks = list) }
    }

    fun closeTab(tabId: Long) {
        searchJobs.remove(tabId)?.cancel()
        raw.remove(tabId)
        val before = _state.value.tabs
        if (before.size > 1) before.indexOfFirst { it.id == tabId }.takeIf { it >= 0 }?.let { i ->
            closed.addLast(i to before[i].copy(entries = emptyList(), selection = emptySet(), search = null))
            while (closed.size > 10) closed.removeFirst()
        }
        _state.update { s ->
            if (s.tabs.size <= 1) return@update s
            val index = s.tabs.indexOfFirst { it.id == tabId }
            val tabs = s.tabs.filter { it.id != tabId }
            var active = s.activeId
            var companion = s.companionId
            if (companion == tabId) companion = null
            if (active == tabId) {
                active = companion ?: tabs[index.coerceAtMost(tabs.lastIndex)].id
                if (companion == active) companion = null
            }
            s.copy(tabs = tabs, activeId = active, companionId = companion)
        }
        if (before.any { it.id == tabId && it.pinned }) savePins()
    }

    /** Keeps the selected cloud files on this phone, or stops keeping them when all of them already are. */
    fun toggleOffline() {
        val ctx = getApplication<Application>()
        val files = selectedFiles()
        if (files.isEmpty()) return
        clearSelection()
        if (files.all { OfflineFiles.isKept(it.path) }) {
            files.forEach { OfflineFiles.forget(ctx, it.path) }
            showMessage(if (files.size == 1) "${files[0].name} is no longer kept on this phone" else "${files.size} files are no longer kept on this phone")
            return
        }
        val toFetch = files.filter { !OfflineFiles.isKept(it.path) }
        Operations.enqueue(ctx, "Keeping ${if (toFetch.size == 1) toFetch[0].name else "${toFetch.size} files"} on this phone") {
            toFetch.forEachIndexed { i, file ->
                report(Progress(i, toFetch.size, i.toLong(), toFetch.size.toLong(), file.name))
                OfflineFiles.keep(ctx, file)
            }
            if (toFetch.size == 1) "${toFetch[0].name} opens without a connection now" else "${toFetch.size} files open without a connection now"
        }
    }

    /** Marks the selection as favourites, or unmarks it if all of it already is. */
    fun toggleFavourites() {
        val s = _state.value
        val paths = s.active.selection.toList()
        if (paths.isEmpty()) return
        val all = if (s.favourites.containsAll(paths)) s.favourites - paths.toSet() else (s.favourites - paths.toSet() + paths).takeLast(MAX_FAVOURITES)
        val added = all.size > s.favourites.size || !s.favourites.containsAll(paths)
        prefs.favourites = all
        _state.update { it.copy(favourites = all, message = if (added) "Added to favourites" else "Removed from favourites") }
        clearSelection()
        // The favourites list itself shows the change at once.
        if (s.active.search?.title == FAVOURITES) showFavourites()
    }

    /** Shows the favourites in the open tab, in place of its folder. Ones that no longer exist are forgotten. */
    fun showFavourites() = showKept(FAVOURITES, newestFirst = true, { it.favourites }) { gone ->
        val kept = _state.value.favourites - gone
        prefs.favourites = kept
        _state.update { it.copy(favourites = kept) }
    }

    /** Gives every selected item tag [colour], or takes it from them all. The list of that tag follows at once. */
    fun setTag(colour: Int, on: Boolean) {
        val s = _state.value
        val paths = s.active.selection
        if (paths.isEmpty()) return
        val bit = 1 shl colour
        val tags = s.tags.toMutableMap()
        for (path in paths) {
            val bits = (tags[path] ?: 0).let { if (on) it or bit else it and bit.inv() }
            if (bits == 0) tags.remove(path) else tags[path] = bits
        }
        prefs.tags = tags
        _state.update { it.copy(tags = tags) }
        s.active.search?.title?.let { title -> TAG_COLOURS.indices.firstOrNull { tagTitle(it) == title }?.let(::showTag) }
    }

    /** Shows everything with tag [colour] in the open tab. Tagged items that no longer exist are forgotten. */
    fun showTag(colour: Int) {
        val bit = 1 shl colour
        showKept(tagTitle(colour), newestFirst = false, { s -> s.tags.filterValues { it and bit != 0 }.keys.sorted() }) { gone ->
            val tags = _state.value.tags - gone
            prefs.tags = tags
            _state.update { it.copy(tags = tags) }
        }
    }

    /**
     * Shows a list Strata keeps, such as the favourites or a tag, in the open tab in place of its folder.
     * [forget] gets the paths that are surely gone: not ones on a server that is switched off or behind the helper.
     */
    private fun showKept(title: String, newestFirst: Boolean, paths: (BrowserState) -> List<String>, forget: (Set<String>) -> Unit) {
        val tabId = _state.value.activeId
        searchJobs.remove(tabId)?.cancel()
        updateTab(tabId) { it.copy(search = DeepSearch(text = "", title = title), selection = emptySet(), filter = "") }
        searchJobs[tabId] = viewModelScope.launch {
            val wanted = paths(_state.value)
            val found = wanted.mapNotNull { path -> runCatching { fs.stat(path) }.getOrNull() }
            val gone = wanted.filter { path -> found.none { it.path == path } && !RoutingFileSystem.isRemote(path) && !RoutingFileSystem.needsHelper(path) }
            if (gone.isNotEmpty()) forget(gone.toSet())
            val shown = if (newestFirst) found.reversed() else found
            updateTab(tabId) { t -> if (t.search?.title == title) t.copy(search = t.search?.copy(results = shown, running = false)) else t }
        }
    }

    /** Saves the folders of the open tabs under [name], replacing a workspace of that name. */
    fun saveWorkspace(name: String) {
        val s = _state.value
        val saved = Workspace(name.trim(), s.tabs.map { it.path }.distinct())
        val all = (s.workspaces.filter { !it.name.equals(saved.name, ignoreCase = true) } + saved).takeLast(MAX_WORKSPACES)
        prefs.workspaces = all
        _state.update { it.copy(workspaces = all, message = "Saved ${count(saved.paths.size).replace("item", "tab")} as \"${saved.name}\"") }
    }

    // ---- Smart folders ----

    private fun readSmart(): List<SavedSearch> {
        val p = prefsOf("smart_folders")
        if (!p.getBoolean("seeded", false)) {
            // "Old downloads" looks in the phone's Download folder, wherever the storage is.
            val starters = SavedSearch.STARTERS.map { if (it.where.isEmpty()) it else it.copy(where = Paths.join(root, it.where)) }
            p.edit().putBoolean("seeded", true).putString("list", SavedSearch.writeAll(starters)).apply()
            return starters
        }
        return SavedSearch.readAll(p.getString("list", null))
    }

    private fun writeSmart(all: List<SavedSearch>) = prefsOf("smart_folders").edit().putString("list", SavedSearch.writeAll(all)).apply()

    /** Keeps the search showing in the open tab under [name]; a smart folder of that name is replaced. */
    fun saveSearch(name: String) {
        val s = _state.value
        val search = s.active.search?.takeIf { it.title == null } ?: return
        val saved = SavedSearch(
            name.trim(), search.text, search.size, search.age, search.inside,
            where = if (search.options.everywhere) "" else s.active.path, options = search.options,
        )
        val all = (s.smart.filter { !it.name.equals(saved.name, ignoreCase = true) } + saved).takeLast(MAX_SMART)
        writeSmart(all)
        _state.update { it.copy(smart = all, message = "Saved as the smart folder \"${saved.name}\"") }
    }

    fun deleteSmart(name: String) {
        val all = _state.value.smart.filter { it.name != name }
        writeSmart(all)
        _state.update { it.copy(smart = all) }
    }

    /** Runs a smart folder's search in the open tab, from the folder it was saved in. */
    fun openSmart(name: String) {
        val saved = _state.value.smart.firstOrNull { it.name == name } ?: return
        if (saved.where.isNotEmpty() && Paths.normalize(saved.where) != Paths.normalize(_state.value.active.path)) open(saved.where)
        searchDeep(saved.text, saved.size, saved.age, saved.inside, saved.options.copy(everywhere = saved.where.isEmpty()))
    }

    /** Closes the open tabs and opens the workspace's folders in their place. */
    fun openWorkspace(name: String) {
        val s = _state.value
        val workspace = s.workspaces.firstOrNull { it.name == name } ?: return
        if (workspace.paths.isEmpty()) return
        searchJobs.values.forEach { it.cancel() }
        searchJobs.clear()
        raw.clear()
        val tabs = workspace.paths.map { TabState(id = nextId++, path = Paths.normalize(it)) }
        _state.update {
            // Two panes stay two panes: the second tab goes to the other one.
            it.copy(tabs = tabs, activeId = tabs[0].id, companionId = if (it.companionId != null) tabs.getOrNull(1)?.id else null)
        }
        tabs.forEach { load(it.id) }
    }

    fun deleteWorkspace(name: String) {
        val all = _state.value.workspaces.filter { it.name != name }
        prefs.workspaces = all
        _state.update { it.copy(workspaces = all) }
    }

    /** Makes sure a second tab exists for the second pane. Called when the screen is wide. */
    fun ensureCompanion() {
        val s = _state.value
        if (s.companionId != null && s.tabs.any { it.id == s.companionId } && s.companionId != s.activeId) return
        val other = s.tabs.firstOrNull { it.id != s.activeId }
        if (other != null) {
            _state.update { it.copy(companionId = other.id) }
        } else {
            val id = nextId++
            _state.update { it.copy(tabs = it.tabs + TabState(id = id, path = it.active.path), companionId = id) }
            load(id)
        }
    }

    // ---- Navigation ----

    private val storageRoot: String get() = android.os.Environment.getExternalStorageDirectory().path

    fun open(path: String, tabId: Long = _state.value.activeId) = open(path, tabId, fromHistory = false)

    /** Opens a folder from Home or another screen, so Back by history ends there instead of in older folders. */
    fun enter(path: String) {
        // A pinned tab keeps its folder; what is opened from elsewhere goes to a tab of its own.
        if (_state.value.active.pinned && Paths.real(path, storageRoot) != _state.value.active.path) {
            _state.value.tabs.lastOrNull { !it.pinned }?.let { focus(it.id) } ?: newTab(path)
        }
        open(path)
        updateTab(_state.value.activeId) { it.copy(entered = it.past.size) }
    }

    /** Whether Back goes to the folder visited before, as set in Settings. */
    fun backByHistory(tab: TabState): Boolean = app.strata.settings.AppSettings.backByHistory && tab.past.size > tab.entered

    /** Back through the folders visited in this tab, as in Explorer and Finder (not up to the parent). */
    fun historyBack(tabId: Long = _state.value.activeId) {
        val tab = _state.value.tabs.firstOrNull { it.id == tabId } ?: return
        val to = tab.past.lastOrNull() ?: return
        updateTab(tabId) { it.copy(past = it.past.dropLast(1), ahead = listOf(it.path) + it.ahead) }
        open(to, tabId, fromHistory = true, known = true)
    }

    /** Forward again after [historyBack]. */
    fun historyForward(tabId: Long = _state.value.activeId) {
        val tab = _state.value.tabs.firstOrNull { it.id == tabId } ?: return
        val to = tab.ahead.firstOrNull() ?: return
        updateTab(tabId) { it.copy(past = (it.past + it.path).takeLast(HISTORY), ahead = it.ahead.drop(1)) }
        open(to, tabId, fromHistory = true)
    }

    /** Jumps straight to the folder at [index] of the tab's past, keeping the ones after it for Forward. */
    fun historyJump(index: Int, tabId: Long = _state.value.activeId) {
        val tab = _state.value.tabs.firstOrNull { it.id == tabId } ?: return
        val to = tab.past.getOrNull(index) ?: return
        updateTab(tabId) { it.copy(past = it.past.take(index), ahead = it.past.drop(index + 1) + it.path + it.ahead) }
        open(to, tabId, fromHistory = true)
    }

    /** [known] shows the folder as it was when it was left, until it has been read again: for going back. */
    private fun open(path: String, tabId: Long, fromHistory: Boolean, known: Boolean = false) {
        // "/sdcard/…" is the phone's storage under another name; it opens under its real one.
        val normalized = Paths.real(path, storageRoot)
        searchJobs.remove(tabId)?.cancel()
        val before = _state.value.tabs.firstOrNull { it.id == tabId }
        if (before != null && before.path != normalized) keepLeft(before)
        val again = if (known) left[normalized]?.takeIf { l -> before != null && l.options == _state.value.optionsFor(before.copy(path = normalized, search = null)) } else null
        if (before?.path != normalized) { if (again != null) raw[tabId] = again.raw else raw.remove(tabId) }
        updateTab(tabId) {
            // A different folder starts empty, so the old folder's files never show under the new path.
            val moved = it.path != normalized
            val remembered = if (!moved || fromHistory) it else it.copy(past = (it.past + it.path).takeLast(HISTORY), ahead = emptyList())
            remembered.copy(
                path = normalized, selection = emptySet(), filter = "", search = null,
                entries = if (moved) again?.entries.orEmpty() else it.entries,
                loading = moved || it.loading,
                error = if (moved) null else it.error,
            )
        }
        remember(normalized)
        Visited.add(normalized)
        load(tabId)
    }

    /** Steps back once: clears selection, leaves search, or goes to the parent folder. False if nothing to do. */
    fun back(): Boolean {
        val s = _state.value
        val tab = s.active
        return when {
            tab.selecting -> { clearSelection(); true }
            tab.search != null -> { closeSearch(); true }
            tab.filter.isNotEmpty() -> { setFilter(""); true }
            backByHistory(tab) -> { historyBack(tab.id); true }
            else -> folderAbove(s, tab)?.let { open(it, tab.id, fromHistory = false, known = true); true } ?: false
        }
    }

    /** The folder Back goes to from [tab] when it isn't going by history, or null where the browser starts. */
    private fun folderAbove(s: BrowserState, tab: TabState): String? = when {
        // The list of network connections is a starting point of its own, not a folder under "/".
        Paths.normalize(tab.path) == Net.ROOT -> null
        // The top of a cloud or server goes back to where it was opened from (Home), not to that list.
        // An unlocked folder goes back to where its encrypted one is kept.
        Paths.parent(Paths.normalize(tab.path)) == Net.ROOT && app.strata.net.Unlocked.has(tab.path) ->
            Net.mounts.configFor(tab.path)?.host?.let { Paths.parent(it) } ?: s.root
        Paths.parent(Paths.normalize(tab.path)) == Net.ROOT -> null
        Paths.normalize(tab.path) != Paths.normalize(s.root) && s.canGoUp(tab) -> Paths.parent(tab.path) ?: "/"
        // Above internal storage (e.g. at "/"): back returns to internal storage.
        !Paths.isInside(tab.path, s.root) -> s.root
        else -> null
    }

    /**
     * The folder the next Back leads to, as it was when it was left, for the back swipe to show behind this one. Null when
     * Back does something else first, when nothing is known of that folder (it is never read for this), or when it has a
     * view or sorting of its own, which the two could not both be drawn in.
     */
    fun behind(): TabState? {
        val s = _state.value
        val tab = s.active
        if (tab.selecting || tab.search != null || tab.filter.isNotEmpty()) return null
        val path = Paths.real(if (backByHistory(tab)) tab.past.last() else folderAbove(s, tab) ?: return null, storageRoot)
        val was = left[path] ?: return null
        val there = tab.copy(path = path, entries = was.entries, loading = false, error = null)
        return there.takeIf { was.options == s.optionsFor(it) && was.options == s.optionsFor(tab) && s.viewFor(it) == s.viewFor(tab) }
    }

    fun up(tabId: Long = _state.value.activeId) {
        val tab = _state.value.tabs.firstOrNull { it.id == tabId } ?: return
        Paths.parent(tab.path)?.let { open(it, tabId) }
    }

    fun refresh(tabId: Long = _state.value.activeId) = load(tabId)

    private fun refreshAll() {
        left.clear()
        _state.value.tabs.forEach { load(it.id) }
    }

    private fun load(tabId: Long) {
        val tab = _state.value.tabs.firstOrNull { it.id == tabId } ?: return
        val path = tab.path
        updateTab(tabId) { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val list = marked(fs.list(path))
                raw[tabId] = list
                readDotLook(path)
                val s = _state.value
                updateTab(tabId) {
                    if (it.path == path) it.copy(loading = false, entries = list.arrange(s.optionsFor(it).copy(filter = it.filter))) else it
                }
            } catch (e: Exception) {
                raw[tabId] = emptyList()
                updateTab(tabId) { if (it.path == path) it.copy(loading = false, entries = emptyList(), error = e.message) else it }
            }
        }
    }

    /** Takes the view and sort that the folder's .strata file asks for, if it has one. */
    private suspend fun readDotLook(path: String) {
        val key = Paths.normalize(path)
        val dot = withContext(Dispatchers.IO) { runCatching { FolderDots.read(path) }.getOrNull() }
        val s = _state.value
        val look = if (dot == null || (dot.view == null && dot.sortKey == null)) null else FolderLook(
            sortKey = dot.sortKey ?: s.options.sortKey,
            descending = dot.descending ?: s.options.descending,
            viewMode = dot.view ?: s.viewMode,
        )
        if (s.dotLooks[key] != look) {
            _state.update { it.copy(dotLooks = if (look == null) it.dotLooks - key else it.dotLooks + (key to look)) }
        }
    }

    // ---- View ----

    /** Sorts every tab again after a change to the options or to a folder's own look. */
    private fun BrowserState.rearranged(): BrowserState =
        copy(tabs = tabs.map { it.copy(entries = raw[it.id].orEmpty().arrange(optionsFor(it).copy(filter = it.filter))) })

    fun setOptions(options: ListOptions) {
        val s = _state.value
        val own = s.lookOf(s.active)
        if (own == null) {
            prefs.listOptions = options
            _state.update { it.copy(options = options).rearranged() }
        } else {
            // Sort key and direction belong to this folder; the other switches stay general.
            val general = s.options.copy(foldersFirst = options.foldersFirst, showHidden = options.showHidden, grouped = options.grouped, shuffleSeed = options.shuffleSeed)
            val looks = s.folderLooks + (Paths.normalize(s.active.path) to own.copy(sortKey = options.sortKey, descending = options.descending))
            prefs.listOptions = general
            prefs.folderLooks = looks
            _state.update { it.copy(options = general, folderLooks = looks).rearranged() }
        }
    }

    fun setViewMode(mode: ViewMode) {
        val s = _state.value
        val own = s.lookOf(s.active)
        if (own == null) {
            prefs.viewMode = mode
            _state.update { it.copy(viewMode = mode) }
        } else {
            val looks = s.folderLooks + (Paths.normalize(s.active.path) to own.copy(viewMode = mode))
            prefs.folderLooks = looks
            _state.update { it.copy(folderLooks = looks) }
        }
    }

    /** Gives the open folder a sort order and view of its own, starting from what it shows now, or takes them away. */
    fun setOwnLook(on: Boolean) {
        val s = _state.value
        if (s.active.search != null) return
        val path = Paths.normalize(s.active.path)
        val options = s.optionsFor(s.active)
        val looks = if (on) {
            // Only the newest folders are kept, so the list can't grow without end.
            (s.folderLooks - path).entries.toList().takeLast(MAX_FOLDER_LOOKS - 1).associate { it.key to it.value } +
                (path to FolderLook(options.sortKey, options.descending, s.viewFor(s.active)))
        } else {
            s.folderLooks - path
        }
        prefs.folderLooks = looks
        _state.update { it.copy(folderLooks = looks).rearranged() }
    }

    fun setFilter(text: String) {
        val id = _state.value.activeId
        val s = _state.value
        updateTab(id) { it.copy(filter = text, entries = raw[id].orEmpty().arrange(s.optionsFor(it).copy(filter = text))) }
    }

    // ---- Search in subfolders ----

    /** Searches typed lately, newest first. */
    val searchHistory = androidx.compose.runtime.mutableStateListOf<String>().apply {
        addAll(prefsOf("search_history").getString("list", "").orEmpty().split('\n').filter { it.isNotBlank() })
    }

    private fun prefsOf(name: String) = getApplication<Application>().getSharedPreferences(name, android.content.Context.MODE_PRIVATE)

    private fun rememberSearch(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        searchHistory.remove(t)
        searchHistory.add(0, t)
        while (searchHistory.size > MAX_HISTORY) searchHistory.removeAt(searchHistory.lastIndex)
        prefsOf("search_history").edit().putString("list", searchHistory.joinToString("\n")).apply()
    }

    fun forgetSearches() {
        searchHistory.clear()
        prefsOf("search_history").edit().clear().apply()
    }

    fun searchDeep(text: String, size: Int = 0, age: Int = 0, inside: Boolean = false, options: SearchOptions = SearchOptions()) {
        val s = _state.value
        val tabId = s.activeId
        val tab = s.active
        searchJobs.remove(tabId)?.cancel()
        rememberSearch(text)
        val now = System.currentTimeMillis()
        val chipSize = SIZE_FILTERS[size].second
        val chipAge = AGE_FILTERS[age].second?.let { now - it * 86_400_000L }
        // Words such as "big videos from last week" are read for kinds, sizes, times and folders; not a regular expression.
        val plain = if (inside || options.regex) null else PlainSearch.parse(text)?.takeIf { it.understood }
        updateTab(tabId) {
            it.copy(search = DeepSearch(text, size, age, inside, understood = plain?.let { p -> p.labels + p.words.map { "\"$it\"" } }.orEmpty(), options = options), selection = emptySet())
        }
        val base = plain?.toQuery(s.options.showHidden)?.let { q ->
            q.copy(minSize = chipSize ?: q.minSize, modifiedAfter = chipAge ?: q.modifiedAfter)
        } ?: SearchQuery(
            name = if (inside) "" else text,
            contains = if (inside) text else "",
            minSize = chipSize,
            modifiedAfter = chipAge,
            includeHidden = s.options.showHidden,
        )
        val kindEndings = options.kinds.flatMap { k -> SEARCH_KINDS.firstOrNull { it.first == k }?.second.orEmpty() }.toSet()
        val query = base.copy(
            regex = options.regex,
            matchCase = options.matchCase,
            respectNoSearch = options.skipNoSearch,
            insideArchives = options.insideArchives,
            includeHidden = options.hidden ?: base.includeHidden,
            foldersOnly = options.foldersOnly || base.foldersOnly,
            extensions = if (kindEndings.isNotEmpty()) (base.extensions?.intersect(kindEndings)?.ifEmpty { kindEndings } ?: kindEndings) else base.extensions,
            minSize = options.minMb?.let { it shl 20 } ?: base.minSize,
            maxSize = options.maxMb?.let { it shl 20 } ?: base.maxSize,
            modifiedAfter = options.newerDays?.let { now - it * 86_400_000L } ?: base.modifiedAfter,
            modifiedBefore = options.olderDays?.let { now - it * 86_400_000L } ?: base.modifiedBefore,
        )
        if (query.badPattern) {
            updateTab(tabId) { t -> t.copy(search = t.search?.copy(running = false)) }
            showMessage("That isn't a valid regular expression")
            return
        }
        val from = if (options.everywhere) s.root else tab.path
        searchJobs[tabId] = viewModelScope.launch {
            // The index answers name, kind, size and date searches at once; the walk below then checks
            // the answer against the storage as it is now, and its result is the one that stays.
            val index = SearchIndex.usable(from)?.takeIf { query.contains.isEmpty() && !query.insideArchives }
            val quick = index?.let { withContext(Dispatchers.Default) { it.search(from, query, skip = { p -> trash.contains(p) }).take(MAX_RESULTS).toList() } }
            if (quick != null) {
                currentCoroutineContext().ensureActive()
                updateTab(tabId) { t -> t.copy(search = t.search?.copy(results = quick)) }
            }
            val found = ArrayList<FileEntry>()
            var lastPublish = 0L
            fs.search(from, query, skip = { trash.contains(it) }).take(MAX_RESULTS).collect { entry ->
                found += entry
                val now = System.nanoTime()
                // With the index's answer already showing, the half-done walk is not shown over it.
                if (quick == null && now - lastPublish > 150_000_000L) {
                    lastPublish = now
                    val snapshot = found.toList()
                    updateTab(tabId) { t -> t.copy(search = t.search?.copy(results = snapshot)) }
                }
            }
            currentCoroutineContext().ensureActive()
            val done = found.toList()
            updateTab(tabId) { t -> t.copy(search = t.search?.copy(results = done, running = false)) }
        }
    }

    fun closeSearch() {
        val id = _state.value.activeId
        searchJobs.remove(id)?.cancel()
        updateTab(id) { it.copy(search = null, selection = emptySet()) }
    }

    // ---- Selection and clipboard ----

    fun toggle(entry: FileEntry) = updateTab(_state.value.activeId) {
        it.copy(selection = if (entry.path in it.selection) it.selection - entry.path else it.selection + entry.path)
    }

    /** Replaces a tab's selection, as when dragging over files or swiping one. */
    fun setSelection(tabId: Long, paths: Set<String>) = updateTab(tabId) { it.copy(selection = paths) }

    /**
     * One step bigger (+1) or smaller (-1), as from a pinch. In a grid a sideways pinch changes how many
     * columns there are, and an up-and-down one ([vertical]) how much of its cell each icon fills. A list
     * goes compact, normal, large, extra large either way. True if anything changed.
     */
    /**
     * A pinch, as MiXplorer has it: sideways makes everything bigger or smaller ([resize]), up and down only
     * the names. A gallery has no names, so there either way changes how many pictures are across.
     */
    fun pinch(step: Int, vertical: Boolean, wide: Boolean = false): Boolean {
        val s = _state.value
        return if (vertical && s.viewFor(s.active) != ViewMode.GALLERY) ViewTuning.stepText(getApplication(), step)
        else resize(step, false, wide)
    }

    /** [wide]: the screen is on its side, which keeps a number of columns of its own. */
    fun resize(step: Int, vertical: Boolean = false, wide: Boolean = false): Boolean {
        val s = _state.value
        when (s.viewFor(s.active)) {
            // A gallery's squares are always full, so either pinch changes how many there are across.
            ViewMode.GRID, ViewMode.GALLERY -> if (vertical && s.viewFor(s.active) == ViewMode.GRID) {
                val next = (s.gridFill + step).coerceIn(0, GRID_FILLS.lastIndex)
                if (next == s.gridFill) return false
                prefs.gridFill = next
                _state.update { it.copy(gridFill = next) }
            } else {
                val now = if (wide) s.gridSizeWide else s.gridSize
                val next = (now + step).coerceIn(0, GRID_COLUMNS.lastIndex)
                if (next == now) {
                    // Smaller than the smallest grid is the list at its biggest, as a pinch goes on in Poweramp.
                    if (step > 0 || s.viewFor(s.active) != ViewMode.GRID) return false
                    prefs.listSize = LIST_SCALES.lastIndex
                    _state.update { it.copy(listSize = LIST_SCALES.lastIndex) }
                    setViewMode(ViewMode.LIST)
                    return true
                }
                if (wide) {
                    prefs.gridSizeWide = next
                    _state.update { it.copy(gridSizeWide = next) }
                } else {
                    prefs.gridSize = next
                    // The other way up follows until it has a number of its own.
                    _state.update { it.copy(gridSize = next, gridSizeWide = prefs.gridSizeWide) }
                }
            }
            // Details stays a table: a pinch makes its rows bigger or smaller, never another view.
            ViewMode.DETAILS -> {
                val next = (s.listSize + step).coerceIn(0, LIST_SCALES.lastIndex)
                if (next == s.listSize) return false
                prefs.listSize = next
                _state.update { it.copy(listSize = next) }
            }
            // Minimal is the smallest list there is; a pinch outwards goes to Compact.
            ViewMode.MINIMAL -> {
                if (step < 0) return false
                setViewMode(ViewMode.COMPACT)
            }
            ViewMode.WRAPPED -> {
                val next = (s.listSize + step).coerceIn(0, LIST_SCALES.lastIndex)
                if (next == s.listSize) return false
                prefs.listSize = next
                _state.update { it.copy(listSize = next) }
            }
            ViewMode.COMPACT -> {
                if (step < 0) {
                    setViewMode(ViewMode.MINIMAL)
                    return true
                }
                prefs.listSize = 0
                _state.update { it.copy(listSize = 0) }
                setViewMode(ViewMode.LIST)
            }
            ViewMode.LIST -> {
                val next = s.listSize + step
                when {
                    next < 0 -> setViewMode(ViewMode.COMPACT)
                    // Bigger than the biggest list is the grid at its smallest.
                    next > LIST_SCALES.lastIndex -> {
                        if (wide) prefs.gridSizeWide = 0 else prefs.gridSize = 0
                        _state.update { if (wide) it.copy(gridSizeWide = 0) else it.copy(gridSize = 0, gridSizeWide = prefs.gridSizeWide) }
                        setViewMode(ViewMode.GRID)
                    }
                    else -> {
                        prefs.listSize = next
                        _state.update { it.copy(listSize = next) }
                    }
                }
            }
        }
        return true
    }

    fun selectAll() = updateTab(_state.value.activeId) { t -> t.copy(selection = t.shown.map { it.path }.toSet()) }

    /** Selects what wasn't selected, and the other way round. */
    fun invertSelection() = updateTab(_state.value.activeId) { t ->
        t.copy(selection = t.shown.map { it.path }.filter { it !in t.selection }.toSet())
    }

    /** Adds every shown item whose name fits [pattern] to the selection. Returns how many fit. */
    fun selectMatching(pattern: String): Int {
        val wanted = NamePattern(pattern)
        if (wanted.isEmpty) return 0
        val tab = _state.value.active
        val found = tab.shown.filter { wanted.matches(it.name) }.map { it.path }
        if (found.isNotEmpty()) updateTab(tab.id) { it.copy(selection = it.selection + found) }
        return found.size
    }

    fun clearSelection() = updateTab(_state.value.activeId) { it.copy(selection = emptySet()) }

    /** Selects everything from the first selected item to the last, as shown. False when fewer than two are selected. */
    fun selectBetween(): Boolean {
        val tab = _state.value.active
        val at = tab.shown.indices.filter { tab.shown[it].path in tab.selection }
        if (at.size < 2) return false
        updateTab(tab.id) { t -> t.copy(selection = t.selection + t.shown.subList(at.first(), at.last() + 1).map { it.path }) }
        return true
    }

    /** Adds every shown item of the same kind as a selected one: folders for a folder, the same ending for a file. */
    fun selectSameType(): Int {
        val tab = _state.value.active
        val picked = tab.shown.filter { it.path in tab.selection }
        val folders = picked.any { it.isDirectory }
        val endings = picked.filter { !it.isDirectory }.map { it.extension.lowercase() }.toSet()
        val more = tab.shown.filter { it.path !in tab.selection && (if (it.isDirectory) folders else it.extension.lowercase() in endings) }.map { it.path }
        if (more.isNotEmpty()) updateTab(tab.id) { it.copy(selection = it.selection + more) }
        return more.size
    }

    /** Selects every file shown and no folder. */
    fun selectFilesOnly(): Int {
        val files = _state.value.active.shown.filter { !it.isDirectory }.map { it.path }.toSet()
        if (files.isNotEmpty()) updateTab(_state.value.activeId) { it.copy(selection = files) }
        return files.size
    }

    /** Pins the selected items to the top of their folder, or unpins them when all are pinned already. */
    fun togglePinned() {
        val s = _state.value
        val paths = s.active.selection
        if (paths.isEmpty()) return
        val now = s.options.pinned
        val all = if (now.containsAll(paths)) now - paths else (now.toList() - paths + paths).takeLast(MAX_PINNED).toSet()
        prefs.pinned = all.toList()
        val pinnedNow = !now.containsAll(paths)
        _state.update { it.copy(options = it.options.copy(pinned = all), message = if (pinnedNow) "Pinned to the top" else "Unpinned").rearranged() }
        clearSelection()
    }

    /** Sets the names and patterns left out of every list while hidden files are not shown. */
    fun setHidePatterns(patterns: List<String>) {
        val clean = patterns.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(100)
        prefs.hidePatterns = clean
        _state.update { it.copy(options = it.options.copy(hide = clean)).rearranged() }
    }

    /** Sets when the selected items say they were last changed. */
    fun changeDate(time: Long) {
        val paths = _state.value.active.selection.toList()
        if (paths.isEmpty()) return
        clearSelection()
        simple {
            var done = 0
            val failed = mutableListOf<Pair<String, String>>()
            for (path in paths) {
                try {
                    fs.setLastModified(path, time)
                    // Some places take the request and change nothing; only count what really changed.
                    val after = fs.stat(path)?.lastModified ?: 0
                    if (kotlin.math.abs(after - time) < 2000) done++ else failed += path to "this place keeps its own dates"
                } catch (e: Exception) {
                    failed += path to (e.message ?: "couldn't change it")
                }
            }
            _state.update { it.copy(message = summary("Changed the date of", done, 0, failed)) }
        }
    }

    /**
     * Sorts the open folder's loose files into subfolders. With a selection only those files are
     * moved. Folders are never moved, and a file is left where it is when its place is taken.
     */
    fun organise(by: app.strata.vfs.OrganiseBy) {
        val tab = _state.value.active
        if (tab.search != null) return
        val folder = tab.path
        val files = (if (tab.selecting) tab.entries.filter { it.path in tab.selection } else tab.entries).filter { !it.isDirectory }
        if (files.isEmpty()) { showMessage("There are no loose files here to organise"); return }
        val plan = app.strata.vfs.Organise.plan(files, by)
        clearSelection()
        Operations.enqueue(getApplication(), "Organising ${count(files.size)}", touches = listOf(folder)) {
            var done = 0
            var skipped = 0
            var i = 0
            val failed = mutableListOf<Pair<String, String>>()
            val moved = ArrayList<app.strata.vfs.ChangeStep>()
            for ((name, group) in plan) {
                val target = Paths.join(folder, name)
                try {
                    val there = fs.stat(target)
                    if (there == null) fs.createDirectory(folder, name) else if (!there.isDirectory) throw IllegalStateException("$name is a file here")
                } catch (e: Exception) {
                    group.forEach { failed += it.path to (e.message ?: "Couldn't make $name") }
                    i += group.size
                    continue
                }
                for (file in group) {
                    currentCoroutineContext().ensureActive()
                    report(Progress(i, files.size, i.toLong(), files.size.toLong(), file.name))
                    i++
                    try {
                        val to = Paths.join(target, file.name)
                        if (fs.stat(to) != null) { skipped++; continue }
                        if (fs.moveFast(file.path, to)) { done++; moved += app.strata.vfs.ChangeStep(file.path, to) } else failed += file.path to "can't be moved here without a copy"
                    } catch (e: Exception) {
                        failed += file.path to (e.message ?: "Move failed")
                    }
                }
            }
            app.strata.ops.ChangeLog.add(app.strata.vfs.ChangeKind.MOVED, moved, summary("Organised", done, skipped, failed))
        }
    }

    fun copySelection(cut: Boolean) {
        val paths = _state.value.active.selection.toList()
        if (paths.isEmpty()) return
        val fresh = Clipboard(paths, cut)
        _state.update { s ->
            // What was waiting to be pasted moves to the shelf instead of being forgotten.
            val shelf = (listOfNotNull(s.clipboard) + s.shelf).filter { it != fresh }.take(MAX_SHELF)
            s.copy(clipboard = fresh, shelf = shelf)
        }
        clearSelection()
    }

    /** Drops the set that is up for pasting. The next one on the shelf, if any, takes its place. */
    fun clearClipboard() = _state.update { it.copy(clipboard = it.shelf.firstOrNull(), shelf = it.shelf.drop(1)) }

    /** Makes the shelf's set at [index] the one to paste; the current one goes onto the shelf. */
    fun useShelf(index: Int) = _state.update { s ->
        val chosen = s.shelf.getOrNull(index) ?: return@update s
        s.copy(clipboard = chosen, shelf = listOfNotNull(s.clipboard) + s.shelf.filterIndexed { i, _ -> i != index })
    }

    fun clearShelf() = _state.update { it.copy(clipboard = null, shelf = emptyList()) }

    /**
     * Compares the two panes by name and size, and selects in each what the other one lacks or holds
     * in a different size. Folders are compared by name only. Returns null without a second pane.
     */
    private val folderSync = FolderSync()

    /** The two folders a sync works on: the open pane's and the other pane's. Null without two folder panes. */
    fun syncPair(): Pair<String, String>? {
        val s = _state.value
        val mine = s.active
        val other = s.tabs.firstOrNull { it.id == s.companionId && it.id != mine.id } ?: return null
        if (mine.search != null || other.search != null) return null
        if (Paths.isInside(mine.path, other.path) || Paths.isInside(other.path, mine.path)) return null
        return mine.path to other.path
    }

    /** Works out what syncing the two panes' folders would do, without changing anything. */
    fun planSync(mode: SyncMode, done: (SyncPlan?, String?) -> Unit) {
        val (here, there) = syncPair() ?: return done(null, "Open two different folders side by side to sync them")
        viewModelScope.launch {
            try {
                val plan = withContext(Dispatchers.IO) { folderSync.plan(fs, here, fs, there, mode) }
                done(plan, null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                done(null, "Couldn't compare the folders: ${e.message}")
            }
        }
    }

    fun runSync(plan: SyncPlan) {
        if (plan.isEmpty) return showMessage("The folders already match")
        Operations.enqueue(getApplication(), "Syncing folders") {
            val result = withContext(Dispatchers.IO) { folderSync.run(plan, report) }
            buildString {
                append("Synced: ")
                append(listOfNotNull(
                    plan.copies.takeIf { it > 0 }?.let { "$it copied" },
                    plan.deletes.takeIf { it > 0 }?.let { "$it deleted" },
                ).joinToString(", ").ifEmpty { "folders made" })
                if (result.failed.isNotEmpty()) append(". ${result.failed.size} failed: ${result.failed.first().second}")
            }
        }
    }

    fun selectDifferences(): String? {
        val s = _state.value
        val mine = s.active
        val other = s.tabs.firstOrNull { it.id == s.companionId && it.id != mine.id } ?: return null
        fun differing(from: TabState, against: TabState): Set<String> {
            val there = against.shown.associateBy { it.name }
            return from.shown.filter { entry ->
                val twin = there[entry.name]
                twin == null || twin.isDirectory != entry.isDirectory || (!entry.isDirectory && twin.size != entry.size)
            }.map { it.path }.toSet()
        }
        val here = differing(mine, other)
        val theirs = differing(other, mine)
        _state.update { st ->
            st.copy(
                tabs = st.tabs.map {
                    when (it.id) {
                        mine.id -> it.copy(selection = here)
                        other.id -> it.copy(selection = theirs)
                        else -> it
                    }
                },
            )
        }
        return if (here.isEmpty() && theirs.isEmpty()) {
            "Both folders hold the same names and sizes"
        } else {
            "Selected what differs: ${here.size} here, ${theirs.size} in the other pane"
        }
    }

    fun showMessage(text: String) = _state.update { it.copy(message = text, messageUndo = null) }

    /** Whether the cloud holding [path] can make a link to share it. */
    fun sharesLinks(path: String): Boolean = runCatching { fs.sharesLinks(path) }.getOrDefault(false)

    /** Asks the cloud for a link to [path]; [done] gets it, or a message says why not. */
    fun makeLink(path: String, done: (app.strata.vfs.ShareLink) -> Unit) {
        showMessage("Making a link…")
        viewModelScope.launch {
            try {
                val link = fs.shareLink(path)
                if (link == null) showMessage("This place can't make links") else done(link)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                showMessage(e.message ?: "Couldn't make a link")
            }
        }
    }

    /** Opens a file in another app. Files behind the helper or on the network are copied to a private cache first. */
    /** Hands a file to another app. [asType] offers it as that kind of file, whatever its ending says. */
    fun openFile(entry: FileEntry, asType: String? = null, choose: Boolean = false) {
        val app = getApplication<Application>()
        if (!fs.needsCopyToOpen(entry.path)) {
            openWithOtherApp(app, entry, asType, choose)?.let(::showMessage)
            return
        }
        // Kept on this phone: opens at once, even with no connection, and is checked for a newer one meanwhile.
        OfflineFiles.localFor(app, entry.path)?.let { copy ->
            openWithOtherApp(app, entry.copy(path = copy.path), asType, choose)?.let(::showMessage)
            viewModelScope.launch {
                if (OfflineFiles.refresh(app, entry.path)) showMessage("A newer ${entry.name} was fetched for next time")
            }
            return
        }
        if (entry.size > MAX_OPEN_COPY) {
            showMessage("${entry.name} is too large to open from here. Copy it to your storage first.")
            return
        }
        if (RoutingFileSystem.isRemote(entry.path)) showMessage("Fetching ${entry.name}…")
        viewModelScope.launch {
            val error = try {
                val copy = withContext(Dispatchers.IO) {
                    val dir = File(app.cacheDir, "opened").apply {
                        deleteRecursively()
                        mkdirs()
                    }
                    File(dir, entry.name).also { target ->
                        fs.openInput(entry.path).use { input -> target.outputStream().use { input.copyTo(it) } }
                    }
                }
                openWithOtherApp(app, entry.copy(path = copy.path), asType, choose)
            } catch (e: Exception) {
                "Couldn't open ${entry.name}: ${e.message}"
            }
            error?.let(::showMessage)
        }
    }

    fun dismissMessage() = _state.update { it.copy(message = null, messageUndo = null) }

    /** Sends the selected files to another app. Folders and files that aren't on the phone itself can't go. */
    fun shareSelection() {
        val tab = _state.value.active
        val picked = tab.shown.filter { it.path in tab.selection }
        val files = picked.filter { !it.isDirectory }
        when {
            files.isEmpty() -> showMessage("A folder can't be shared as it is. Compress it to a zip first.")
            files.any { fs.needsCopyToOpen(it.path) } -> showMessage("Copy these to your storage first, then share them from there.")
            else -> {
                clearSelection()
                val skipped = picked.size - files.size
                val error = shareFiles(getApplication(), files)
                (error ?: if (skipped > 0) "Folders were left out" else null)?.let(::showMessage)
            }
        }
    }

    /** Hands a file to another app when only its path is known, as from one of Strata's own viewers. */
    fun openPathElsewhere(path: String) {
        viewModelScope.launch {
            val entry = try {
                fs.stat(path)
            } catch (_: Exception) {
                null
            }
            openFile(entry ?: FileEntry(path, Paths.name(path), isDirectory = false, size = 0, lastModified = 0))
        }
    }

    // ---- Archives and batch rename ----

    /** Unpacks an archive into a new folder beside it. */
    fun extract(entry: FileEntry) {
        val folder = Paths.parent(entry.path) ?: return
        if (fs.needsCopyToOpen(entry.path)) {
            showMessage("Copy ${entry.name} to your storage first, then extract it there.")
            return
        }
        clearSelection()
        Operations.enqueue(getApplication(), "Extracting ${entry.name}") { extractArchive(File(entry.path), folder) }
    }

    /**
     * Packs the selection into an archive in the folder that is open. A plain zip of files on the phone is
     * packed on every core. With [partBytes] the archive is saved as numbered parts (.001, .002, ...).
     */
    fun compressSelection(name: String, password: String? = null, format: Archives.PackFormat = Archives.PackFormat.ZIP, partBytes: Long = 0) {
        val s = _state.value
        val sources = s.active.selection.toList()
        // Another app or a widget can open a different folder while the window is up, which ends the selection.
        if (sources.isEmpty()) return showMessage("Nothing is selected any more. Select the files again.")
        val packName = withEnding(name, format)
        val folder = s.active.path
        clearSelection()
        Operations.enqueue(getApplication(), "Compressing ${count(sources.size)}") {
            val context = currentCoroutineContext()
            val cache = getApplication<Application>().cacheDir
            // Files the app can read directly can be packed on several threads at once.
            val local = sources.map { File(it) }.takeIf { files -> files.all { it.exists() && it.canRead() } }
            val packed = writeArchive(folder, packName, partBytes) { out ->
                if (format == Archives.PackFormat.ZIP && password == null && local != null) {
                    Archives.zipOnAllCores(local, out, scratch = cache, isCancelled = { !context.isActive }, onProgress = report)
                } else {
                    Archives.pack(fs, sources, format, out, scratch = cache, isCancelled = { !context.isActive }, password = password, onProgress = report)
                }
            }
            "Packed ${if (packed.first == 1) "1 file" else "${packed.first} files"} into $packName" + parts(packed.second)
        }
    }

    /**
     * Packs each selected item into an archive of its own beside it, named after the item: "Photos" becomes
     * Photos.zip, "notes.txt" becomes notes.zip. A name already taken gets " (2)", " (3)"…
     */
    fun compressEach(password: String? = null, format: Archives.PackFormat = Archives.PackFormat.ZIP, partBytes: Long = 0) {
        val s = _state.value
        val sources = s.active.selection.toList()
        // Another app or a widget can open a different folder while the window is up, which ends the selection.
        if (sources.isEmpty()) return showMessage("Nothing is selected any more. Select the files again.")
        val folder = s.active.path
        clearSelection()
        Operations.enqueue(getApplication(), "Compressing ${count(sources.size)}, one archive each") {
            val context = currentCoroutineContext()
            val cache = getApplication<Application>().cacheDir
            var made = 0
            for (source in sources) {
                if (!context.isActive) break
                val isDir = fs.stat(source)?.isDirectory == true
                val base = Paths.name(source).let { if (isDir) it else it.substringBeforeLast('.').ifEmpty { it } }
                var packName = withEnding(base, format)
                var n = 2
                while (fs.stat(Paths.join(folder, packName)) != null || (partBytes > 0 && fs.stat(Paths.join(folder, app.strata.vfs.FileParts.partName(packName, 1))) != null)) {
                    packName = withEnding("$base ($n)", format)
                    n++
                }
                writeArchive(folder, packName, partBytes) { out ->
                    Archives.pack(fs, listOf(source), format, out, scratch = cache, isCancelled = { !context.isActive }, password = password, onProgress = report)
                }
                made++
            }
            "Made $made ${if (made == 1) "archive" else "archives"}, one for each item"
        }
    }

    /** Writes [entry], an archive, as a new archive of [format] beside it. Nothing is unpacked to storage. */
    fun convertArchive(entry: FileEntry, name: String, format: Archives.PackFormat, newPassword: String?, sourcePassword: String?, partBytes: Long) {
        val folder = Paths.parent(entry.path) ?: return
        if (fs.needsCopyToOpen(entry.path)) {
            showMessage("Copy ${entry.name} to your storage first, then convert it there.")
            return
        }
        val packName = withEnding(name, format)
        clearSelection()
        Operations.enqueue(getApplication(), "Converting ${entry.name}") {
            val context = currentCoroutineContext()
            val packed = try {
                writeArchive(folder, packName, partBytes) { out ->
                    Archives.convert(
                        File(entry.path), format, out, scratch = getApplication<Application>().cacheDir,
                        password = sourcePassword, newPassword = newPassword,
                        isCancelled = { !context.isActive }, onProgress = report,
                    )
                }
            } catch (e: app.strata.vfs.PasswordNeededException) {
                throw FileSystemException("${entry.name} is protected. Convert it again and enter its password.")
            } catch (e: app.strata.vfs.WrongPasswordException) {
                throw FileSystemException("That password doesn't open ${entry.name}.")
            }
            "Converted ${if (packed.first == 1) "1 file" else "${packed.first} files"} into $packName" + parts(packed.second)
        }
    }

    private fun withEnding(name: String, format: Archives.PackFormat): String {
        val ending = ".${format.ending}"
        return name.trim().let { if (it.endsWith(ending, ignoreCase = true)) it else "$it$ending" }
    }

    private fun parts(count: Int): String = if (count > 1) ", in $count parts" else ""

    /**
     * Runs [write] into [packName] in [folder], or into its numbered parts when [partBytes] is set.
     * Gives what [write] returned and how many parts there are. Leaves nothing behind if it fails.
     */
    private suspend fun writeArchive(folder: String, packName: String, partBytes: Long, write: suspend (java.io.OutputStream) -> Int): Pair<Int, Int> {
        val whole = Paths.join(folder, packName)
        val partPath = { n: Int -> Paths.join(folder, app.strata.vfs.FileParts.partName(packName, n)) }
        if (fs.stat(whole) != null) throw FileSystemException("$packName already exists")
        if (partBytes > 0 && fs.stat(partPath(1)) != null) throw FileSystemException("${app.strata.vfs.FileParts.partName(packName, 1)} already exists")
        var written = 0
        try {
            return withContext(Dispatchers.IO) {
                if (partBytes <= 0) {
                    var packed = 0
                    // Under its own name only once it is whole: an empty or half archive looks like a finished one.
                    fs.putFile(whole) { out, _ -> packed = write(out) }
                    packed to 1
                } else {
                    val out = app.strata.vfs.FileParts.Output(partBytes) { n -> written = n; fs.openOutput(partPath(n)) }
                    val result = out.use { write(it) }
                    result to out.parts
                }
            }
        } catch (e: Exception) {
            // Don't leave half an archive behind.
            if (partBytes > 0) for (n in 1..written) tidy { fs.delete(partPath(n)) }
            throw e
        }
    }

    // ---- Lock with a password, split, shred ----

    /** A name that isn't taken in [folder]: the name itself, or with " (2)" and so on before its ending. */
    private suspend fun freeName(folder: String, name: String): String {
        val taken = fs.list(folder).map { it.name.lowercase() }.toSet()
        if (name.lowercase() !in taken) return name
        val dot = name.lastIndexOf('.')
        val stem = if (dot > 0) name.substring(0, dot) else name
        val ending = if (dot > 0) name.substring(dot) else ""
        var n = 2
        while ("$stem ($n)$ending".lowercase() in taken) n++
        return "$stem ($n)$ending"
    }

    private fun selectedFiles(): List<FileEntry> {
        val tab = _state.value.active
        return tab.shown.filter { it.path in tab.selection && !it.isDirectory }
    }

    /**
     * Writes a locked copy (".aes", the open AES Crypt format) of each selected file beside it.
     * With [removeOriginals] the unlocked file is deleted once its locked copy is complete.
     */
    fun lockSelection(password: String, removeOriginals: Boolean) {
        val files = selectedFiles()
        if (files.isEmpty()) return
        clearSelection()
        Operations.enqueue(getApplication(), if (files.size == 1) "Locking ${files[0].name}" else "Locking ${files.size} files") {
            val context = currentCoroutineContext()
            val total = files.sumOf { it.size }
            var before = 0L
            var done = 0
            for (file in files) {
                context.ensureActive()
                val folder = Paths.parent(file.path) ?: continue
                val target = Paths.join(folder, freeName(folder, "${file.name}.${AesCrypt.ENDING}"))
                withContext(Dispatchers.IO) {
                    var read = 0L
                    // Under its own name only once it is whole, so half a locked file is never left behind.
                    fs.putFile(target) { out, _ ->
                        val output = out.buffered()
                        fs.openInput(file.path).use { input ->
                            AesCrypt.encrypt(input, output, password, isCancelled = { !context.isActive }) { bytes ->
                                read = bytes
                                report(Progress(done, files.size, before + bytes, total, file.name))
                            }
                        }
                        output.flush()
                    }
                    if (removeOriginals) {
                        // The original goes only after its locked copy has been opened again from start to end.
                        val back = fs.openInput(target).buffered().use { locked -> AesCrypt.lengthInside(locked, password) { !context.isActive } }
                        if (read < file.size || back != read) throw FileSystemException("${file.name} didn't come out whole when it was checked, so the original was kept")
                    }
                }
                if (removeOriginals) fs.delete(file.path)
                before += file.size
                done++
            }
            if (done == 1) "Locked 1 file" else "Locked $done files"
        }
    }

    /** Opens each selected ".aes" file with [password], writing what it holds beside it. */
    fun openLockedSelection(password: String) = openLocked(selectedFiles().filter { AesCrypt.isLocked(it.name) }, password)

    fun openLocked(files: List<FileEntry>, password: String) {
        if (files.isEmpty()) return
        clearSelection()
        Operations.enqueue(getApplication(), if (files.size == 1) "Opening ${files[0].name}" else "Opening ${files.size} locked files") {
            val context = currentCoroutineContext()
            val total = files.sumOf { it.size }
            var before = 0L
            var done = 0
            for (file in files) {
                context.ensureActive()
                val folder = Paths.parent(file.path) ?: continue
                val target = Paths.join(folder, freeName(folder, AesCrypt.openedName(file.name)))
                try {
                    withContext(Dispatchers.IO) {
                        fs.putFile(target) { out, _ ->
                            val output = out.buffered()
                            fs.openInput(file.path).buffered().use { input ->
                                AesCrypt.decrypt(input, output, password, isCancelled = { !context.isActive }) { bytes ->
                                    report(Progress(done, files.size, before + bytes, total, file.name))
                                }
                            }
                            output.flush()
                        }
                    }
                } catch (e: Exception) {
                    throw when (e) {
                        is WrongPasswordException -> FileSystemException("That password doesn't open ${file.name}")
                        is DamagedFileException -> FileSystemException("${file.name}: ${e.message}")
                        else -> e
                    }
                }
                before += file.size
                done++
            }
            if (done == 1) "Opened 1 locked file" else "Opened $done locked files"
        }
    }

    /** Writes a copy of each selected file that only the owners of [keys] can open (".age") beside it. */
    fun lockFor(keys: List<String>, names: String) = eachBeside("Locking", { "$it.${app.strata.net.Age.ENDING}" }, { n -> "Locked ${if (n == 1) "1 file" else "$n files"} for $names" }) { input, output, stopped, onBytes ->
        app.strata.net.Age.encrypt(input, output, keys, stopped, onBytes)
    }

    /** Opens each selected ".age" file with this phone's own key. */
    fun openForMe(files: List<FileEntry> = selectedFiles()) = eachBeside("Unlocking", app.strata.net.Age::openedName, { n -> if (n == 1) "Unlocked 1 file" else "Unlocked $n files" }, files) { input, output, stopped, onBytes ->
        app.strata.net.Age.decrypt(input, output, app.strata.net.PeopleKeys.secret(getApplication()), stopped, onBytes)
    }

    /** Makes a changed copy of each selected file beside it. What is half made when something goes wrong is removed. */
    private fun eachBeside(
        doing: String, named: (String) -> String, said: (Int) -> String, files: List<FileEntry> = selectedFiles(),
        work: (java.io.InputStream, java.io.OutputStream, () -> Boolean, (Long) -> Unit) -> Unit,
    ) {
        if (files.isEmpty()) return
        clearSelection()
        Operations.enqueue(getApplication(), "$doing ${if (files.size == 1) files[0].name else "${files.size} files"}") {
            val context = currentCoroutineContext()
            val total = files.sumOf { it.size }
            var before = 0L
            files.forEachIndexed { done, file ->
                context.ensureActive()
                val folder = Paths.parent(file.path) ?: return@forEachIndexed
                val target = Paths.join(folder, freeName(folder, named(file.name)))
                try {
                    withContext(Dispatchers.IO) {
                        fs.putFile(target) { out, _ ->
                            val output = out.buffered()
                            fs.openInput(file.path).buffered().use { input -> work(input, output, { !context.isActive }) { report(Progress(done, files.size, before + it, total, file.name)) } }
                            output.flush()
                        }
                    }
                } catch (e: Exception) {
                    throw if (e is java.io.IOException && context.isActive) FileSystemException("${file.name}: ${e.message}") else e
                }
                before += file.size
            }
            said(files.size)
        }
    }

    /** Cuts the selected file into parts of [partBytes] (".001", ".002", ...) beside it. The file itself stays. */
    fun splitSelection(partBytes: Long) {
        val file = selectedFiles().singleOrNull() ?: return
        val folder = Paths.parent(file.path) ?: return
        clearSelection()
        Operations.enqueue(getApplication(), "Splitting ${file.name}") {
            val context = currentCoroutineContext()
            val expected = FileParts.partCount(file.size, partBytes)
            if (expected > 999) throw FileSystemException("That would make $expected parts. Choose a bigger part size (999 parts at most).")
            for (n in 1..expected) {
                if (fs.stat(Paths.join(folder, FileParts.partName(file.name, n))) != null) {
                    throw FileSystemException("${FileParts.partName(file.name, n)} already exists here")
                }
            }
            val written = ArrayList<String>()
            try {
                val parts = withContext(Dispatchers.IO) {
                    fs.openInput(file.path).buffered().use { input ->
                        FileParts.split(
                            input, partBytes,
                            isCancelled = { !context.isActive },
                            onBytes = { bytes -> report(Progress(written.size, expected, bytes, file.size, file.name)) },
                        ) { n ->
                            val part = Paths.join(folder, FileParts.partName(file.name, n))
                            written += part
                            fs.openOutput(part)
                        }
                    }
                }
                "Split ${file.name} into ${if (parts == 1) "1 part" else "$parts parts"}"
            } catch (e: Exception) {
                written.forEach { tidy { fs.delete(it) } }
                throw e
            }
        }
    }

    /**
     * Joins [paths] into one PDF called [name] in the folder of the first, pages in the order given.
     * The files themselves stay. Locked PDFs can't be joined and say so.
     */
    fun joinPdfs(paths: List<String>, name: String) {
        val folder = Paths.parent(paths.firstOrNull() ?: return) ?: return
        clearSelection()
        val app = getApplication<Application>()
        Operations.enqueue(app, "Joining ${paths.size} PDFs") {
            val context = currentCoroutineContext()
            val target = Paths.join(folder, freeName(folder, if (name.endsWith(".pdf", ignoreCase = true)) name else "$name.pdf"))
            try {
                withContext(Dispatchers.IO) {
                    com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(app)
                    // Pages are kept in temporary files rather than memory, so long PDFs don't run the phone out of it.
                    val memory = com.tom_roush.pdfbox.io.MemoryUsageSetting.setupTempFileOnly().setTempDir(app.cacheDir)
                    com.tom_roush.pdfbox.pdmodel.PDDocument(memory).use { joined ->
                        val merger = com.tom_roush.pdfbox.multipdf.PDFMergerUtility()
                        paths.forEachIndexed { i, path ->
                            if (!context.isActive) throw kotlinx.coroutines.CancellationException()
                            report(Progress(i, paths.size, i.toLong(), paths.size.toLong(), Paths.name(path)))
                            try {
                                com.tom_roush.pdfbox.pdmodel.PDDocument.load(java.io.File(path), memory).use { part -> merger.appendDocument(joined, part) }
                            } catch (e: com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException) {
                                throw FileSystemException("${Paths.name(path)} is locked with a password, so it can't be joined")
                            } catch (e: java.io.IOException) {
                                throw FileSystemException("${Paths.name(path)} can't be read as a PDF: ${e.message ?: "damaged"}")
                            }
                        }
                        report(Progress(paths.size, paths.size, paths.size.toLong(), paths.size.toLong(), Paths.name(target)))
                        fs.putFile(target) { out, _ ->
                            val output = out.buffered()
                            joined.save(output)
                            output.flush()
                        }
                    }
                }
                "Joined ${paths.size} PDFs into ${Paths.name(target)}"
            } catch (e: OutOfMemoryError) {
                throw FileSystemException("These PDFs are too big together for this phone's memory")
            }
        }
    }

    /** Puts the parts that follow the selected ".001" file together again, under the name without the number. */
    fun joinSelection() {
        val first = selectedFiles().singleOrNull()?.takeIf { FileParts.isFirstPart(it.name) } ?: return
        val folder = Paths.parent(first.path) ?: return
        clearSelection()
        Operations.enqueue(getApplication(), "Joining ${FileParts.joinedName(first.name)}") {
            val context = currentCoroutineContext()
            val base = FileParts.joinedName(first.name)
            val parts = ArrayList<FileEntry>()
            while (true) {
                parts += fs.stat(Paths.join(folder, FileParts.partName(base, parts.size + 1))) ?: break
            }
            val total = parts.sumOf { it.size }
            val target = Paths.join(folder, freeName(folder, base))
            withContext(Dispatchers.IO) {
                fs.putFile(target) { out, _ ->
                    val output = out.buffered()
                    FileParts.join(
                        output,
                        isCancelled = { !context.isActive },
                        onBytes = { bytes -> report(Progress(0, 1, bytes, total, base)) },
                    ) { n -> parts.getOrNull(n - 1)?.let { fs.openInput(it.path) } }
                    output.flush()
                }
            }
            "Joined ${if (parts.size == 1) "1 part" else "${parts.size} parts"} into ${Paths.name(target)}"
        }
    }

    /**
     * Overwrites the selected files with random bytes, then deletes them, so the recycle bin and
     * simple undelete tools can't bring them back. Only for files on the phone's own storage.
     */
    fun shredSelection() {
        val files = selectedFiles().filter { !fs.needsCopyToOpen(it.path) }
        if (files.isEmpty()) return
        clearSelection()
        Operations.enqueue(getApplication(), if (files.size == 1) "Shredding ${files[0].name}" else "Shredding ${files.size} files") {
            val context = currentCoroutineContext()
            val total = files.sumOf { it.size }
            var before = 0L
            var done = 0
            val failed = mutableListOf<Pair<String, String>>()
            for (file in files) {
                context.ensureActive()
                try {
                    withContext(Dispatchers.IO) {
                        val random = java.security.SecureRandom()
                        val buffer = ByteArray(256 * 1024)
                        java.io.RandomAccessFile(File(file.path), "rws").use { raf ->
                            var left = raf.length()
                            var written = 0L
                            while (left > 0) {
                                context.ensureActive()
                                random.nextBytes(buffer)
                                val n = minOf(left, buffer.size.toLong()).toInt()
                                raf.write(buffer, 0, n)
                                left -= n
                                written += n
                                report(Progress(done, files.size, before + written, total, file.name))
                            }
                        }
                    }
                    fs.delete(file.path)
                    done++
                } catch (e: java.io.IOException) {
                    failed += file.path to (e.message ?: "Couldn't overwrite it")
                }
                before += file.size
            }
            summary("Shredded", done, 0, failed)
        }
    }

    /**
     * Writes a smaller copy of each selected picture beside it, with its longest side at most [maxSide] pixels.
     * The originals stay. Photos keep the way they were turned; PNGs stay PNG, everything else becomes JPEG.
     */
    fun resizePictures(maxSide: Int) {
        val files = selectedFiles().filter { it.extension in RESIZABLE && !fs.needsCopyToOpen(it.path) }
        if (files.isEmpty()) return
        clearSelection()
        Operations.enqueue(getApplication(), if (files.size == 1) "Resizing ${files[0].name}" else "Resizing ${files.size} pictures") {
            val context = currentCoroutineContext()
            var done = 0
            val failed = mutableListOf<Pair<String, String>>()
            for (file in files) {
                context.ensureActive()
                report(Progress(done, files.size, done.toLong(), files.size.toLong(), file.name))
                val folder = Paths.parent(file.path) ?: continue
                val png = file.extension == "png"
                val target = Paths.join(folder, freeName(folder, "${file.name.substringBeforeLast('.')} (${maxSide}px).${if (png) "png" else "jpg"}"))
                try {
                    withContext(Dispatchers.IO) {
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeFile(file.path, bounds)
                        val longest = maxOf(bounds.outWidth, bounds.outHeight)
                        if (longest <= 0) throw java.io.IOException("Android can't read this picture")
                        // Decode at a half, a quarter... first, so a huge photo never has to fit in memory whole.
                        var sample = 1
                        while (longest / (sample * 2) >= maxSide) sample *= 2
                        var picture = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
                            ?: throw java.io.IOException("Android can't read this picture")
                        val scale = maxSide.toFloat() / maxOf(picture.width, picture.height)
                        val turn = when (runCatching { ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }.getOrDefault(1)) {
                            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                            else -> 0f
                        }
                        if (scale < 1f || turn != 0f) {
                            val matrix = Matrix()
                            if (scale < 1f) matrix.postScale(scale, scale)
                            if (turn != 0f) matrix.postRotate(turn)
                            picture = Bitmap.createBitmap(picture, 0, 0, picture.width, picture.height, matrix, true)
                        }
                        File(target).outputStream().use { out ->
                            picture.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 88, out)
                        }
                    }
                    done++
                } catch (e: java.io.IOException) {
                    runCatching { File(target).delete() }
                    failed += file.path to (e.message ?: "Couldn't resize it")
                } catch (e: OutOfMemoryError) {
                    runCatching { File(target).delete() }
                    failed += file.path to "The picture is too big for this phone's memory"
                }
            }
            summary("Resized", done, 0, failed)
        }
    }

    fun batchRename(plan: RenamePlan) {
        clearSelection()
        simple {
            val done = BatchRename.apply(fs, plan)
            changed(app.strata.vfs.ChangeKind.RENAMED, plan.steps.filter { it.changes }.map { app.strata.vfs.ChangeStep(it.entry.path, Paths.join(Paths.parent(it.entry.path) ?: "/", it.newName)) }, "Renamed ${count(done)}")
        }
    }

    /** Remembers a change made without a job, and tells about it with Undo beside it. */
    private fun changed(kind: app.strata.vfs.ChangeKind, steps: List<app.strata.vfs.ChangeStep>, said: String) {
        app.strata.ops.ChangeLog.add(kind, steps, said)
        _state.update { it.copy(message = said, messageUndo = app.strata.ops.ChangeLog.about(said)) }
    }

    fun undo(change: app.strata.vfs.Change) = app.strata.ops.ChangeLog.undo(getApplication(), change)

    // ---- Operations ----

    fun paste() {
        val s = _state.value
        val clip = s.clipboard ?: return
        val target = s.active.path
        val n = clip.paths.size
        val sources = clip.paths.map { fs to it }
        // A moved set is used up; the next one on the shelf takes its place.
        if (clip.cut) _state.update { it.copy(clipboard = it.shelf.firstOrNull(), shelf = it.shelf.drop(1)) }
        Operations.transfer(getApplication(), clip.paths, target, move = clip.cut)
    }

    /**
     * Leaves a link to each copied item in the open folder instead of a copy. Shared storage refuses
     * links, so this works in folders like /data (with root) and in the app's own space.
     */
    fun pasteAsLinks() {
        val s = _state.value
        val clip = s.clipboard ?: return
        val target = s.active.path
        viewModelScope.launch {
            var made = 0
            var problem: String? = null
            for (path in clip.paths) {
                try {
                    app.strata.shell.Shell.symlink(Paths.real(path), Paths.join(Paths.real(target), Paths.name(path)))
                    made++
                } catch (e: Exception) {
                    problem = e.message ?: "Couldn't make the link"
                    break
                }
            }
            showMessage(
                when {
                    problem == null -> if (made == 1) "Made a link to ${Paths.name(clip.paths[0])}" else "Made $made links"
                    made == 0 -> problem
                    else -> "Made $made links, then: $problem"
                },
            )
            refresh()
        }
    }

    /** Copies or moves the selection straight into the other pane's folder. */
    fun sendToOtherPane(move: Boolean) {
        val s = _state.value
        val other = s.tabs.firstOrNull { it.id == s.companionId } ?: return
        dropInto(s.active.selection.toList(), other.path, move)
    }

    /** Copies or moves [paths] into the folder [target], as when files carried by a finger are let go there. */
    fun dropInto(paths: List<String>, target: String, move: Boolean) {
        if (paths.isEmpty()) return
        val sources = paths.map { fs to it }
        clearSelection()
        Operations.transfer(getApplication(), paths, target, move)
    }

    fun deleteSelection(permanently: Boolean) {
        val paths = _state.value.active.selection.toList()
        clearSelection()
        deletePaths(paths, permanently)
    }

    /** Downloads [link] into the open folder; queued like any transfer. */
    fun downloadLink(link: String) {
        val folder = _state.value.active.path
        Operations.enqueue(getApplication(), "Downloading") {
            withContext(Dispatchers.IO) { app.strata.net.LinkDownload.fetch(link, fs, folder, report) }.let { name -> "Downloaded $name" + if (name.endsWith(".html")) ": the link led to a web page" else "" }
        }
    }

    /** Writes a checksum file for the selection beside it. */
    fun writeChecksums() {
        val folder = _state.value.active.path
        val sources = _state.value.active.selection.toList()
        clearSelection()
        val base = if (sources.size == 1) Paths.name(sources[0]) else Paths.name(folder).ifEmpty { "files" }
        Operations.enqueue(getApplication(), "Working out checksums") {
            val text = withContext(Dispatchers.IO) { app.strata.vfs.ChecksumFiles.make(fs, sources, report) }
            var name = "$base.sha256"
            var n = 2
            while (fs.stat(Paths.join(folder, name)) != null) name = Paths.numbered("$base.sha256", n++, false)
            withContext(Dispatchers.IO) { fs.openOutput(Paths.join(folder, name)).use { it.write(text.toByteArray()) } }
            "Wrote $name"
        }
    }

    /** Checks the files the checksum file at [path] lists. */
    fun checkChecksums(path: String) {
        clearSelection()
        Operations.enqueue(getApplication(), "Checking ${Paths.name(path)}") {
            val r = withContext(Dispatchers.IO) { app.strata.vfs.ChecksumFiles.check(fs, path, report) }
            fun some(names: List<String>) = names.take(3).joinToString(", ") + if (names.size > 3) " and ${names.size - 3} more" else ""
            if (r.allGood) (if (r.total == 1) "The file is unchanged" else "All ${r.total} files are unchanged") else listOfNotNull(
                "${r.good} of ${r.total} unchanged", r.wrong.takeIf { it.isNotEmpty() }?.let { "changed: ${some(it)}" }, r.missing.takeIf { it.isNotEmpty() }?.let { "not there: ${some(it)}" },
            ).joinToString("; ")
        }
    }

    /**
     * Moves [paths] to the recycle bin when it is on; queued. Something the bin can't take stays where it is and is
     * reported. Only with the bin off, with [permanently], or in places without a bin are they deleted for good.
     */
    fun deletePaths(paths: List<String>, permanently: Boolean = false) {
        // The recycle bin lives on shared storage, so files behind the helper or on the network are deleted outright.
        val toBin = !permanently && _state.value.useTrash && paths.none { RoutingFileSystem.skipsTrash(it) }
        // Deletes run beside copies of other files; two that use the recycle bin take turns.
        val touches = if (toBin) paths + Bins.folders(getApplication()) else paths
        Operations.enqueue(getApplication(), "${if (toBin) "Moving to recycle bin" else "Deleting"} ${count(paths.size)}", touches = touches) {
            var done = 0
            val failed = mutableListOf<Pair<String, String>>()
            val binned = ArrayList<app.strata.vfs.ChangeStep>()
            paths.forEachIndexed { i, path ->
                currentCoroutineContext().ensureActive()
                report(Progress(i, paths.size, i.toLong(), paths.size.toLong(), Paths.name(path)))
                try {
                    if (toBin && !trash.contains(path)) {
                        binned += app.strata.vfs.ChangeStep(path, trash.bin(path) ?: throw FileSystemException(if (fs.stat(path) == null) "It is no longer there" else Bins.REFUSED))
                    } else {
                        fs.delete(path)
                    }
                    done++
                } catch (e: Exception) {
                    failed += path to (e.message ?: "Delete failed")
                }
            }
            if (toBin) runCatching { app.strata.settings.AppSettings.tidyBin(trash) }
            app.strata.ops.ChangeLog.add(app.strata.vfs.ChangeKind.BINNED, binned, summary(if (toBin) "Moved to recycle bin:" else "Deleted", done, 0, failed), lost = done - binned.size)
        }
    }

    fun setPanes(value: app.strata.ui.PaneChoice) {
        prefs.panes = value
        _state.update { it.copy(panes = value) }
    }

    fun setUseTrash(value: Boolean) {
        prefs.useTrash = value
        _state.update { it.copy(useTrash = value) }
    }

    fun createFolder(name: String) = simple {
        val made = fs.createDirectory(_state.value.active.path, name.trim())
        app.strata.ops.ChangeLog.add(app.strata.vfs.ChangeKind.CREATED, listOf(app.strata.vfs.ChangeStep("", made.path)), "New folder ${made.name}")
    }

    fun createFile(name: String) = simple {
        val made = fs.createFile(_state.value.active.path, name.trim())
        app.strata.ops.ChangeLog.add(app.strata.vfs.ChangeKind.CREATED, listOf(app.strata.vfs.ChangeStep("", made.path)), "New file ${made.name}")
    }

    fun rename(path: String, newName: String) = simple {
        val was = Paths.name(path)
        val now = fs.rename(path, newName.trim())
        clearSelection()
        if (now.name != was) changed(app.strata.vfs.ChangeKind.RENAMED, listOf(app.strata.vfs.ChangeStep(path, now.path)), "Renamed $was to ${now.name}")
    }

    /**
     * Hides the selected files and folders the way Android and other file managers do, by putting a dot in
     * front of their names, or shows them again by taking it away. A name already taken is left alone.
     */
    fun setHidden(hide: Boolean) = simple {
        val tab = _state.value.active
        val picked = tab.selection.toList()
        var done = 0
        var clashed = 0
        var kept = 0
        for (path in picked) {
            val name = Paths.name(path)
            if (!hide && keptHidden.remove(path)) { saveKeptHidden(); done++; continue }
            val target = if (hide) {
                if (name.startsWith(".") || path in keptHidden) continue
                // Android's own folder never takes a new name: hide it in Strata only.
                if (name == "Android" && Paths.parent(path) == android.os.Environment.getExternalStorageDirectory().path) {
                    keptHidden += path; saveKeptHidden(); done++; kept++; continue
                }
                ".$name"
            } else {
                if (!name.startsWith(".")) continue
                name.trimStart('.').ifEmpty { continue }
            }
            if (fs.stat(Paths.join(Paths.parent(path) ?: continue, target)) != null) { clashed++; continue }
            if (hide) {
                // A name the phone won't change is hidden in Strata only, instead of failing.
                val renamed = runCatching { fs.rename(path, target) }.isSuccess
                if (!renamed) { keptHidden += path; saveKeptHidden(); kept++ }
            } else {
                fs.rename(path, target)
            }
            done++
        }
        clearSelection()
        val what = if (done == 1) "1 item" else "$done items"
        val note = when {
            done == 0 && clashed > 0 -> "Nothing changed: the names are taken"
            hide && !_state.value.options.showHidden -> "Hid $what. To see hidden files, turn on Hidden files in the sort menu."
            hide -> "Hid $what. They stay in view while Hidden files is on."
            else -> "$what shown again"
        } + if (kept > 0) " Hidden in Strata only: other apps still show ${if (kept == 1) "it" else "them"}." else ""
        _state.update { it.copy(message = if (clashed > 0 && done > 0) "$note ($clashed left: name taken)" else note) }
    }

    /** Saves [text] as a new text file in the open folder, under a name that isn't taken yet. */
    fun createTextFile(text: String) {
        val tab = _state.value.active
        if (tab.search != null) return
        simple {
            val taken = fs.list(tab.path).map { it.name.lowercase() }.toSet()
            var name = "Pasted text.txt"
            var n = 2
            while (name.lowercase() in taken) name = "Pasted text (${n++}).txt"
            val entry = fs.createFile(tab.path, name)
            withContext(Dispatchers.IO) { fs.openOutput(entry.path).use { it.write(text.toByteArray()) } }
            _state.update { it.copy(message = "Saved the clipboard as $name") }
        }
    }

    private fun simple(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: Exception) {
                _state.update { it.copy(message = e.message ?: "Something went wrong") }
            }
            refreshAll()
        }
    }

    // ---- Recycle bin ----

    private val _trashItems = MutableStateFlow<List<TrashItem>>(emptyList())
    val trashItems: StateFlow<List<TrashItem>> = _trashItems.asStateFlow()

    fun loadTrash() {
        viewModelScope.launch { _trashItems.value = runCatching { trash.list() }.getOrDefault(emptyList()) }
    }

    fun restore(items: List<TrashItem>) = trashAction("Restored ${count(items.size)}") { items.forEach { trash.restore(it) } }

    fun deleteForever(items: List<TrashItem>) = trashAction("Deleted ${count(items.size)}") { items.forEach { trash.delete(it) } }

    fun emptyTrash() = trashAction("Recycle bin emptied") { trash.empty() }

    private fun trashAction(done: String, block: suspend () -> Unit) {
        viewModelScope.launch {
            val message = try {
                block()
                done
            } catch (e: Exception) {
                e.message ?: "Something went wrong"
            }
            _state.update { it.copy(message = message) }
            _trashItems.value = runCatching { trash.list() }.getOrDefault(emptyList())
            refreshAll()
        }
    }

    // ---- Bookmarks and recents ----

    fun toggleBookmark(path: String) {
        val p = Paths.normalize(path)
        val list = _state.value.bookmarks.let { if (p in it) it - p else it + p }
        prefs.bookmarks = list
        ListWidget.refreshAll(getApplication())
        _state.update { it.copy(bookmarks = list) }
        if (p !in list && p in _state.value.bookmarkGroups) setBookmarkGroup(p, null)
    }

    /** Puts the bookmark at [path] in [group], or takes it out of any group with null. */
    fun setBookmarkGroup(path: String, group: String?) {
        val p = Paths.normalize(path)
        val groups = _state.value.bookmarkGroups.toMutableMap().apply {
            val name = group?.trim()
            if (name.isNullOrEmpty()) remove(p) else put(p, name)
        }
        prefs.bookmarkGroups = groups
        _state.update { it.copy(bookmarkGroups = groups) }
    }

    private fun remember(path: String) {
        if (path == Paths.normalize(root)) return
        val list = (listOf(path) + _state.value.recents.filter { it != path }).take(MAX_RECENTS)
        prefs.recents = list
        _state.update { it.copy(recents = list) }
    }

    // ---- Helpers ----

    private fun updateTab(tabId: Long, change: (TabState) -> TabState) {
        _state.update { s -> s.copy(tabs = s.tabs.map { if (it.id == tabId) change(it) else it }) }
    }

    private fun count(n: Int) = if (n == 1) "1 item" else "$n items"

    private fun summary(verb: String, done: Int, skipped: Int, failed: List<Pair<String, String>>): String {
        val parts = mutableListOf("$verb ${count(done)}")
        if (skipped > 0) parts += "skipped $skipped"
        if (failed.isNotEmpty()) parts += "${failed.size} failed: ${failed.first().second}"
        return parts.joinToString(", ")
    }

    companion object {
        /** Folders kept per tab for Back and Forward. */
        const val HISTORY = 50
        /** Folders kept in memory after they were left, for going back to them. */
        private const val KEPT_LEFT = 12
        const val TRASH_DIR = Bins.FOLDER
        private const val KEPT_TABS = "tabs"
        private const val KEPT_ACTIVE = "active"
        const val MAX_PINNED = 500
        const val MAX_SMART = 30
        private const val MAX_RESULTS = 2000
        private const val MAX_HISTORY = 15
        private const val MAX_RECENTS = 8
        private const val MAX_FOLDER_LOOKS = 200
        private const val MAX_SHELF = 6
        private const val MAX_FAVOURITES = 300
        const val FAVOURITES = "Favourites"
        /** Pictures a smaller copy can be made of. */
        val RESIZABLE = setOf("jpg", "jpeg", "png", "webp", "heic", "heif")
        private const val MAX_WORKSPACES = 12
        /** Largest helper-only file copied to the cache just to open it. */
        private const val MAX_OPEN_COPY = 512L * 1024 * 1024
    }
}

package app.strata

import android.content.Context
import app.strata.browser.FolderLook
import app.strata.browser.Workspace
import app.strata.vfs.ListOptions
import app.strata.vfs.SortKey

/** How a folder is shown. Details and Gallery follow MiXplorer's Columned and Gallery views. */
enum class ViewMode(val label: String) {
    LIST("List"), COMPACT("Compact"), DETAILS("Details"), GRID("Grid"), GALLERY("Gallery"),
    /** Names only, in the thinnest rows: the most files on a screen. As MiXplorer's Minimal. */
    MINIMAL("Minimal"),
    /** A list whose long names run on to more lines instead of being cut. As MiXplorer's Wrapped. */
    WRAPPED("Wrapped"),
}

/**
 * How many columns a grid has on a phone held upright (a pane about 400 dp wide), from many small tiles
 * to one large one. Pinching sideways steps through them, and each step changes the number of columns;
 * a wider pane gets more columns in proportion.
 */
val GRID_COLUMNS = listOf(6, 5, 4, 3, 2, 1)
const val GRID_DEFAULT = 2

/** How much of its cell an icon fills. Pinching up and down steps through them. */
val GRID_FILLS = listOf(0.56f, 0.72f, 0.88f)
const val GRID_FILL_DEFAULT = 1

/** The columns of a grid at [step] of [GRID_COLUMNS] in a pane [widthDp] wide. */
fun gridColumns(step: Int, widthDp: Float): Int {
    val base = GRID_COLUMNS[step.coerceIn(0, GRID_COLUMNS.lastIndex)]
    return Math.round(base * widthDp / 400f).coerceAtLeast(1)
}

/** How much bigger list rows can be made by pinching: normal, large, extra large. */
val LIST_SCALES = listOf(1f, 1.22f, 1.5f)

/** Small settings kept between launches. */
class Prefs(context: Context) {
    private val p = context.getSharedPreferences("browser", Context.MODE_PRIVATE)

    var viewMode: ViewMode
        get() = runCatching { ViewMode.valueOf(p.getString("viewMode", null) ?: "LIST") }.getOrDefault(ViewMode.LIST)
        set(value) = p.edit().putString("viewMode", value.name).apply()

    /** How many columns the grid has: an index into [GRID_COLUMNS]. */
    var gridSize: Int
        get() {
            if (!p.contains("gridCols")) {
                // The older setting was a tile width; the nearest column step takes over from it.
                val old = if (p.contains("gridSize")) p.getInt("gridSize", 2) else return GRID_DEFAULT
                return listOf(1, 2, 3, 4, 4, 5).getOrElse(old) { GRID_DEFAULT }
            }
            return p.getInt("gridCols", GRID_DEFAULT).coerceIn(0, GRID_COLUMNS.lastIndex)
        }
        set(value) = p.edit().putInt("gridCols", value).apply()

    /** The same with the screen on its side. Until it is set by itself it follows the upright one. */
    var gridSizeWide: Int
        get() = p.getInt("gridColsWide", gridSize).coerceIn(0, GRID_COLUMNS.lastIndex)
        set(value) = p.edit().putInt("gridColsWide", value).apply()

    /** Folders whose tabs are pinned: they open again each time Strata starts. */
    var pinnedTabs: List<String>
        get() = readList("pinnedTabs")
        set(value) = writeList("pinnedTabs", value)

    /** How much of its cell a grid icon fills: an index into [GRID_FILLS]. */
    var gridFill: Int
        get() = p.getInt("gridFill", GRID_FILL_DEFAULT).coerceIn(0, GRID_FILLS.lastIndex)
        set(value) = p.edit().putInt("gridFill", value).apply()

    /** How big list rows are: an index into [LIST_SCALES]. */
    var listSize: Int
        get() = p.getInt("listSize", 0).coerceIn(0, LIST_SCALES.lastIndex)
        set(value) = p.edit().putInt("listSize", value).apply()

    var listOptions: ListOptions
        get() = ListOptions(
            sortKey = runCatching { SortKey.valueOf(p.getString("sortKey", null) ?: "NAME") }.getOrDefault(SortKey.NAME),
            descending = p.getBoolean("descending", false),
            foldersFirst = p.getBoolean("foldersFirst", true),
            showHidden = p.getBoolean("showHidden", false),
            grouped = p.getBoolean("grouped", false),
        )
        set(value) = p.edit()
            .putString("sortKey", value.sortKey.name)
            .putBoolean("descending", value.descending)
            .putBoolean("foldersFirst", value.foldersFirst)
            .putBoolean("showHidden", value.showHidden)
            .putBoolean("grouped", value.grouped)
            .apply()

    /** When the browser shows two panes. */
    var panes: app.strata.ui.PaneChoice
        get() = runCatching { app.strata.ui.PaneChoice.valueOf(p.getString("panes", null) ?: "AUTO") }
            .getOrDefault(app.strata.ui.PaneChoice.AUTO)
        set(value) = p.edit().putString("panes", value.name).apply()

    var useTrash: Boolean
        get() = p.getBoolean("useTrash", true)
        set(value) = p.edit().putBoolean("useTrash", value).apply()

    var bookmarks: List<String>
        get() = readList("bookmarks")
        set(value) = writeList("bookmarks", value)

    /** The named group each bookmark sits in; a bookmark without one is left out. */
    var bookmarkGroups: Map<String, String>
        get() = readList("bookmarkGroups").mapNotNull { line ->
            line.split('\u0001').takeIf { it.size == 2 && it[1].isNotBlank() }?.let { it[0] to it[1] }
        }.toMap()
        set(value) = writeList("bookmarkGroups", value.map { (path, group) -> "$path\u0001$group" })

    var recents: List<String>
        get() = readList("recents")
        set(value) = writeList("recents", value)

    /** Folders with a sort order and view of their own, oldest first. */
    var folderLooks: Map<String, FolderLook>
        get() = readList("folderLooks").mapNotNull { line ->
            val parts = line.split('\u0001')
            runCatching { parts[0] to FolderLook(SortKey.valueOf(parts[1]), parts[2] == "1", ViewMode.valueOf(parts[3])) }.getOrNull()
        }.toMap()
        set(value) = writeList(
            "folderLooks",
            value.map { (path, look) -> listOf(path, look.sortKey.name, if (look.descending) "1" else "0", look.viewMode.name).joinToString("\u0001") },
        )

    /** Tagged paths, each with its tag colours as bits. */
    var tags: Map<String, Int>
        get() = readList("tags").mapNotNull { line ->
            val parts = line.split('\u0001')
            parts.getOrNull(1)?.toIntOrNull()?.let { parts[0] to it }
        }.toMap()
        set(value) = writeList("tags", value.filterValues { it != 0 }.map { (path, bits) -> "$path\u0001$bits" })

    var favourites: List<String>
        get() = readList("favourites")
        set(value) = writeList("favourites", value)

    var workspaces: List<Workspace>
        get() = readList("workspaces").mapNotNull { line ->
            val parts = line.split('\u0001')
            if (parts.size < 2) null else Workspace(parts[0], parts.drop(1))
        }
        set(value) = writeList("workspaces", value.map { (listOf(it.name) + it.paths).joinToString("\u0001") })

    var askedNotifications: Boolean
        get() = p.getBoolean("askedNotifications", false)
        set(value) = p.edit().putBoolean("askedNotifications", value).apply()

    // Paths can't contain a NUL, so it is a safe separator.
    /** Paths pinned to the top of their folders. */
    var pinned: List<String>
        get() = readList("pinned")
        set(value) = writeList("pinned", value)

    /** Names and patterns left out of every list unless hidden files are shown. */
    var hidePatterns: List<String>
        get() = readList("hidePatterns")
        set(value) = writeList("hidePatterns", value)

    private fun readList(key: String): List<String> =
        p.getString(key, null)?.split('\u0000')?.filter { it.isNotEmpty() } ?: emptyList()

    private fun writeList(key: String, value: List<String>) =
        p.edit().putString(key, value.joinToString("\u0000")).apply()
}

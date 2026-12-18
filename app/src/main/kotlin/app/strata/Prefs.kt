package app.strata

import android.content.Context
import app.strata.browser.FolderLook
import app.strata.browser.Workspace
import app.strata.vfs.ListOptions
import app.strata.vfs.SortKey

enum class ViewMode { LIST, COMPACT, GRID }

/** The widths a grid tile can have, in dp, from many small tiles to a few large ones. Pinching steps through them. */
val GRID_TILES = listOf(68, 84, 104, 132, 168, 220)
const val GRID_DEFAULT = 2

/** How much bigger list rows can be made by pinching: normal, large, extra large. */
val LIST_SCALES = listOf(1f, 1.22f, 1.5f)

/** Small settings kept between launches. */
class Prefs(context: Context) {
    private val p = context.getSharedPreferences("browser", Context.MODE_PRIVATE)

    var viewMode: ViewMode
        get() = runCatching { ViewMode.valueOf(p.getString("viewMode", null) ?: "LIST") }.getOrDefault(ViewMode.LIST)
        set(value) = p.edit().putString("viewMode", value.name).apply()

    /** How big grid tiles are: an index into [GRID_TILES]. */
    var gridSize: Int
        get() = p.getInt("gridSize", GRID_DEFAULT).coerceIn(0, GRID_TILES.lastIndex)
        set(value) = p.edit().putInt("gridSize", value).apply()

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
        )
        set(value) = p.edit()
            .putString("sortKey", value.sortKey.name)
            .putBoolean("descending", value.descending)
            .putBoolean("foldersFirst", value.foldersFirst)
            .putBoolean("showHidden", value.showHidden)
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
    private fun readList(key: String): List<String> =
        p.getString(key, null)?.split('\u0000')?.filter { it.isNotEmpty() } ?: emptyList()

    private fun writeList(key: String, value: List<String>) =
        p.edit().putString(key, value.joinToString("\u0000")).apply()
}

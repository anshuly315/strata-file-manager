package app.strata.browser

import android.content.Context
import android.util.LruCache
import app.strata.ViewMode
import app.strata.elevated.RoutingFileSystem
import app.strata.vfs.SortKey
import java.io.File

/**
 * Settings a folder carries with it, as MiXplorer does: a small text file named `.strata` placed in
 * the folder. Because the settings live in the folder, they travel with it when it is copied to
 * another phone or a computer, and any app or person can write one.
 *
 * ```
 * # Strata folder settings
 * preview = off          # on / off: show what is inside on the folder's icon
 * icon    = logo.png     # a picture in the folder that becomes the folder's icon
 * cover   = art.jpg      # a picture in the folder shown inside the folder
 * view    = grid         # list / compact / grid
 * sort    = date desc    # name / size / date / type, then asc or desc
 * ```
 *
 * Without a `cover` line, a picture named folder.jpg, cover.jpg or albumart.jpg (also .png, .webp
 * and with a dot in front) is shown inside the folder, as music players and Windows do, and one
 * named icon.png or .icon.png (also .webp, .jpg) becomes the folder's icon, as in MiXplorer.
 */
data class FolderDot(
    val preview: Boolean? = null,
    val cover: File? = null,
    /** A picture that replaces the folder's icon altogether, as MiXplorer's icon files do. */
    val icon: File? = null,
    val view: ViewMode? = null,
    val sortKey: SortKey? = null,
    val descending: Boolean? = null,
    /** True when [icon] was only found by its name (MiXplorer's .foldericon, icon.png), not named in .strata. */
    val iconFound: Boolean = false,
) {
    val isEmpty: Boolean get() = this == FolderDot()
}

object FolderDots {
    const val FILE = ".strata"
    private val COVER_NAMES = listOf("folder", "cover", "albumart", "front").flatMap { base ->
        listOf("jpg", "jpeg", "png", "webp").flatMap { ext -> listOf("$base.$ext", ".$base.$ext") }
    }

    /** A picture with one of these names in a folder becomes the folder's icon. */
    private val ICON_NAMES = listOf("icon", "folder-icon", "foldericon").flatMap { base ->
        listOf("png", "webp", "jpg", "jpeg").flatMap { ext -> listOf(".$base.$ext", "$base.$ext") }
    } + listOf(".foldericon", "foldericon") // MiXplorer's own name: a picture with no extension.

    private val cache = LruCache<String, FolderDot>(512)

    /** The folder's own icon picture, if it should show: one found only by its name shows when the person turned that on. */
    fun shownIcon(dot: FolderDot?): File? = dot?.icon?.takeIf { !dot.iconFound || ViewTuning.folderIconFiles }

    fun supports(path: String): Boolean = !RoutingFileSystem.needsHelper(path) && !RoutingFileSystem.isRemote(path)

    /** The settings of the folder at [path]. Reads the disk, so call it off the main thread. */
    fun read(path: String, lastModified: Long = File(path).lastModified()): FolderDot {
        if (!supports(path)) return FolderDot()
        val dotFile = File(path, FILE)
        val key = "$path|$lastModified|${dotFile.lastModified()}"
        cache.get(key)?.let { return it }
        val lines = runCatching { if (dotFile.isFile && dotFile.length() < 16_384) dotFile.readLines() else emptyList() }.getOrDefault(emptyList())
        val values = lines.mapNotNull { line ->
            val text = line.substringBefore('#').trim()
            val eq = text.indexOf('=').takeIf { it > 0 } ?: return@mapNotNull null
            text.substring(0, eq).trim().lowercase() to text.substring(eq + 1).trim()
        }.toMap()
        val preview = when (values["preview"]?.lowercase()) {
            "on", "yes", "true", "1" -> true
            "off", "no", "false", "0" -> false
            // MiXplorer's empty .nopreview file turns the folder's pictures off.
            else -> if (File(path, ".nopreview").exists()) false else null
        }
        val cover = values["cover"]?.let { name -> File(path, name).takeIf { it.isFile && it.parentFile?.canonicalPath == File(path).canonicalPath } }
            ?: COVER_NAMES.asSequence().map { File(path, it) }.firstOrNull { it.isFile }
        val named = values["icon"]?.let { name -> File(path, name).takeIf { it.isFile && it.parentFile?.canonicalPath == File(path).canonicalPath } }
        val icon = named ?: ICON_NAMES.asSequence().map { File(path, it) }.firstOrNull { it.isFile }
        val view = when (values["view"]?.lowercase()) {
            "list" -> ViewMode.LIST
            "compact" -> ViewMode.COMPACT
            "details", "columns", "table" -> ViewMode.DETAILS
            "grid", "icons" -> ViewMode.GRID
            "gallery", "photos" -> ViewMode.GALLERY
            "minimal", "names" -> ViewMode.MINIMAL
            "wrapped", "wrap" -> ViewMode.WRAPPED
            else -> null
        }
        val sortWords = values["sort"]?.lowercase()?.split(' ', ',')?.filter { it.isNotBlank() }.orEmpty()
        val sortKey = when (sortWords.firstOrNull()) {
            "name" -> SortKey.NAME
            "size" -> SortKey.SIZE
            "date", "modified", "time" -> SortKey.DATE
            "type", "kind", "extension" -> SortKey.TYPE
            "shuffle", "shuffled", "random" -> SortKey.SHUFFLE
            else -> null
        }
        val descending = when (sortWords.getOrNull(1)) {
            "desc", "descending", "down" -> true
            "asc", "ascending", "up" -> false
            else -> null
        }
        return FolderDot(preview, cover, icon, view, sortKey, descending, iconFound = named == null && icon != null).also { cache.put(key, it) }
    }

    /** Whether previews of what is inside are on for the folder at [path], by the user's choice, then its dot file. */
    fun previewOn(context: Context, path: String, dot: FolderDot): Boolean =
        PreviewChoice.of(context, path) ?: dot.preview ?: PreviewChoice.everywhere(context)
}

/** The user's own choice of preview for single folders, and for folders that have none. */
object PreviewChoice {
    private const val PREFS = "folderpreview"
    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** True or false when the folder at [path] was set to show or hide its preview, else null. */
    fun of(context: Context, path: String): Boolean? =
        prefs(context).let { if (it.contains(path)) it.getBoolean(path, true) else null }

    fun set(context: Context, paths: List<String>, on: Boolean?) {
        prefs(context).edit().apply { for (p in paths) if (on == null) remove(p) else putBoolean(p, on) }.apply()
        app.strata.skin.FolderLooks.touch()
    }

    /** Whether folders the user has not chosen for show a preview. On unless turned off. */
    fun everywhere(context: Context): Boolean = prefs(context).getBoolean(KEY_ALL, true)
    fun setEverywhere(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_ALL, on).apply()
        app.strata.skin.FolderLooks.touch()
    }

    private const val KEY_ALL = "\u0000all"
}

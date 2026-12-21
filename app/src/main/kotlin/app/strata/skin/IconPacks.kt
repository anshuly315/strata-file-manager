package app.strata.skin

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import app.strata.vfs.FileEntry
import app.strata.vfs.FileTypes
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Every picture an icon pack draws. The [asset] is the file name under assets/iconpacks/<pack>/.
 * Buttons ([button]) are single-colour masks that take the colour of the text around them; the rest are
 * full-colour pictures. A pack may lack a few pictures; callers then fall back (see [fallback]).
 */
enum class IconRole(val asset: String, val button: Boolean = false) {
    // Folders
    FOLDER("folder"), FOLDER_OPEN("folder_open"), FOLDER_DOWNLOAD("folder_download"),
    FOLDER_DOCUMENTS("folder_documents"), FOLDER_PICTURES("folder_pictures"), FOLDER_CAMERA("folder_camera"),
    FOLDER_MUSIC("folder_music"), FOLDER_VIDEOS("folder_videos"), FOLDER_ANDROID("folder_android"),
    FOLDER_CODE("folder_code"), FOLDER_PUBLIC("folder_public"), FOLDER_TEMPLATES("folder_templates"),
    FOLDER_RECENT("folder_recent"), FOLDER_FAVORITES("folder_favorites"), FOLDER_LOCKED("folder_locked"),
    FOLDER_REMOTE("folder_remote"), FOLDER_CLOUD("folder_cloud"), HOME("home"), TRASH("trash"), TRASH_FULL("trash_full"),

    // Storage and network
    INTERNAL("internal"), SD_CARD("sdcard"), USB("usb"), ROOT("root"), SERVER("server"), COMPUTER("computer"),
    PHONE("phone"), CLOUD("cloud"),

    // Files
    FILE("file"), TEXT("text"), IMAGE("image"), VIDEO("video"), AUDIO("audio"), PDF("pdf"), WORD("word"),
    SHEET("sheet"), SLIDES("slides"), ARCHIVE("archive"), APK("apk"), CODE("code"), HTML("html"), JSON("json"),
    MARKDOWN("markdown"), FONT("font"), EBOOK("ebook"), DISK("disk"), EXEC("exec"), DATABASE("database"),
    TORRENT("torrent"), CERT("cert"),

    // Buttons
    COPY("a_copy", true), CUT("a_cut", true), PASTE("a_paste", true), DELETE("a_delete", true),
    RENAME("a_rename", true), SHARE("a_share", true), NEW_FOLDER("a_newfolder", true), NEW_FILE("a_newfile", true),
    SEARCH("a_search", true), SORT("a_sort", true), SELECT_ALL("a_selectall", true), INFO("a_info", true),
    COMPRESS("a_compress", true), EXTRACT("a_extract", true), OPEN_WITH("a_open", true), BOOKMARK("a_bookmark", true),
    REFRESH("a_refresh", true), MORE("a_more", true), BACK("a_back", true), UP("a_up", true), CLOSE("a_close", true),
    GRID("a_grid", true), LIST("a_list", true), HIDDEN("a_hidden", true), LOCK("a_lock", true),
    SETTINGS("a_settings", true), MENU("a_menu", true), UNDO("a_undo", true), SAVE("a_save", true), CLEAN("a_clean", true),
    ;

    /** What to show when a pack has no picture for this role: a plainer picture of the same kind. */
    val fallback: IconRole?
        get() = when {
            name.startsWith("FOLDER_") || this == HOME -> FOLDER
            this == TRASH_FULL -> TRASH
            this == CLOUD -> FOLDER_CLOUD
            this == SD_CARD || this == USB || this == ROOT -> INTERNAL
            this == MARKDOWN || this == EBOOK -> TEXT
            this == HTML || this == JSON || this == EXEC -> CODE
            !button && this != FILE && this != FOLDER -> FILE
            else -> null
        }
}

/** Loads pack pictures from the app's assets, once each. */
object IconPacks {
    private val cache = object : LruCache<String, Any>(160) {}
    private val missing = Any()

    /** The picture for [role] in [pack], or its [IconRole.fallback], or null if the pack has neither. */
    /** [exact]: only this role's own picture, not the more general one it would fall back to. */
    fun load(context: Context, pack: String, role: IconRole, exact: Boolean = false): ImageBitmap? {
        var r: IconRole? = role
        while (r != null) {
            val key = "$pack/${r.asset}"
            val role2 = r
            val hit = cache.get(key) ?: run {
                val bitmap = runCatching {
                    if (pack == "custom" || pack.startsWith("custom:")) {
                        CustomIconPacks.file(context, role2, pack.substringAfter(':', "").ifEmpty { null })?.inputStream()?.use { BitmapFactory.decodeStream(it) }?.asImageBitmap()
                    } else {
                        context.assets.open("iconpacks/$key.webp").use { BitmapFactory.decodeStream(it) }?.asImageBitmap()
                    }
                }.getOrNull()
                (bitmap ?: missing).also { cache.put(key, it) }
            }
            if (hit is ImageBitmap) return hit
            r = if (exact) null else r.fallback
        }
        return null
    }

    /** False for a pack this build doesn't carry (Windows 11 is only in builds made with it). */
    fun available(context: Context, set: IconSet): Boolean {
        val pack = set.pack ?: return true
        if (pack == "custom") return true
        return availability.getOrPut(pack) { runCatching { context.assets.list("iconpacks/$pack")?.isNotEmpty() == true }.getOrDefault(false) }
    }
    private val availability = HashMap<String, Boolean>()

    /** Forgets loaded pictures, after the person's own pack changes. */
    fun clear() = cache.evictAll()

    /** The colour each pack's plain folder is drawn in, for recolouring it to the person's folder colour. */
    fun folderColor(pack: String): Color = when (pack) {
        "bigsur" -> Color(0xFF5AB4F0)
        "eleven" -> Color(0xFFFFC75C)
        "elevenflat" -> Color(0xFFFFD575)
        "windows" -> Color(0xFFFFD45E)
        "yaru" -> Color(0xFFE95420)
        "papirus" -> Color(0xFF5294E2)
        "material" -> Color(0xFF42A5F5)
        else -> Color.Unspecified
    }
}

/** The pack picture for [role], or null when [set] is not a pack. */
@Composable
fun rememberPackIcon(set: IconSet, role: IconRole, exact: Boolean = false): ImageBitmap? {
    val base = set.pack ?: return null
    val context = LocalContext.current
    // A skin made from a MiXplorer theme names its own imported pack, and maybe another for dark mode.
    val active = LocalSkin.current
    val own = if (base == "custom") {
        (if (active.colors.isDark) active.skin.layout.iconPackDark ?: active.skin.layout.iconPack else active.skin.layout.iconPack ?: active.skin.layout.iconPackDark)
    } else null
    // "asset:<folder>" is a pack built into the app (a bundled theme's own icons).
    val pack = when {
        own == null -> base
        own.startsWith("asset:") -> own.removePrefix("asset:")
        else -> "custom:$own"
    }
    val version = if (base == "custom") CustomIconPacks.version else 0
    return remember(pack, role, version, exact) { IconPacks.load(context, pack, role, exact) }
}

/**
 * A button icon in the skin's icon pack, tinted like the text around it, or [fallback] when the skin
 * uses the Material drawings or the pack lacks this button.
 */
@Composable
fun PackIcon(
    role: IconRole,
    fallback: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    val picture = rememberPackIcon(LocalSkin.current.skin.layout.iconSet, role)
    if (picture != null && role.button) {
        Icon(picture, contentDescription, modifier, tint)
    } else if (picture != null) {
        Image(picture, contentDescription, modifier)
    } else {
        Icon(fallback, contentDescription, modifier, tint)
    }
}

/**
 * Turns a pack's folder from its own colour toward [to] by rotating hue and matching saturation, so the
 * shading of the picture is kept. Null when no change is needed.
 */
fun folderRecolour(pack: String, to: Color?): ColorFilter? {
    if (to == null || to == Color.Unspecified) return null
    val from = IconPacks.folderColor(pack)
    if (from == Color.Unspecified) return null
    val (h1, s1) = hueSat(from)
    val (h2, s2) = hueSat(to)
    // A grey choice drains the colour; otherwise turn the hue and scale the saturation.
    val sat = if (s1 > 0.01f) (s2 / s1).coerceIn(0f, 2f) else 1f
    if (kotlin.math.abs(h2 - h1) < 1f && kotlin.math.abs(sat - 1f) < 0.02f) return null
    val m = ColorMatrix().apply { setToSaturation(sat) }
    m.timesAssign(hueRotation(h2 - h1))
    return ColorFilter.colorMatrix(m)
}

/** Draws a full-colour picture in shades of [tint], for skins that give every file type one colour. */
fun monochrome(tint: Color): ColorFilter {
    val k = 1.25f
    val (r, g, b) = Triple(tint.red * k, tint.green * k, tint.blue * k)
    return ColorFilter.colorMatrix(
        ColorMatrix(
            floatArrayOf(
                0.299f * r, 0.587f * r, 0.114f * r, 0f, 0f,
                0.299f * g, 0.587f * g, 0.114f * g, 0f, 0f,
                0.299f * b, 0.587f * b, 0.114f * b, 0f, 0f,
                0f, 0f, 0f, 1f, 0f,
            ),
        ),
    )
}

private fun hueSat(c: Color): Pair<Float, Float> {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(android.graphics.Color.argb(255, (c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt()), hsv)
    return hsv[0] to hsv[1]
}

/** The standard luminance-keeping hue rotation, [degrees] around the colour wheel. */
private fun hueRotation(degrees: Float): ColorMatrix {
    val a = degrees * PI.toFloat() / 180f
    val c = cos(a)
    val s = sin(a)
    val lr = 0.213f
    val lg = 0.715f
    val lb = 0.072f
    return ColorMatrix(
        floatArrayOf(
            lr + c * (1 - lr) + s * (-lr), lg + c * (-lg) + s * (-lg), lb + c * (-lb) + s * (1 - lb), 0f, 0f,
            lr + c * (-lr) + s * 0.143f, lg + c * (1 - lg) + s * 0.140f, lb + c * (-lb) + s * (-0.283f), 0f, 0f,
            lr + c * (-lr) + s * (-(1 - lr)), lg + c * (-lg) + s * lg, lb + c * (1 - lb) + s * lb, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        ),
    )
}

/** Folder names that get their own picture, lower case. */
private val specialFolders: Map<String, IconRole> = mapOf(
    "download" to IconRole.FOLDER_DOWNLOAD, "downloads" to IconRole.FOLDER_DOWNLOAD,
    "documents" to IconRole.FOLDER_DOCUMENTS, "document" to IconRole.FOLDER_DOCUMENTS,
    "pictures" to IconRole.FOLDER_PICTURES, "screenshots" to IconRole.FOLDER_PICTURES, "images" to IconRole.FOLDER_PICTURES,
    "dcim" to IconRole.FOLDER_CAMERA, "camera" to IconRole.FOLDER_CAMERA,
    "music" to IconRole.FOLDER_MUSIC, "ringtones" to IconRole.FOLDER_MUSIC, "notifications" to IconRole.FOLDER_MUSIC,
    "alarms" to IconRole.FOLDER_MUSIC, "podcasts" to IconRole.FOLDER_MUSIC, "audiobooks" to IconRole.FOLDER_MUSIC, "recordings" to IconRole.FOLDER_MUSIC,
    "movies" to IconRole.FOLDER_VIDEOS, "videos" to IconRole.FOLDER_VIDEOS, "video" to IconRole.FOLDER_VIDEOS,
    "android" to IconRole.FOLDER_ANDROID,
    "projects" to IconRole.FOLDER_CODE, "repos" to IconRole.FOLDER_CODE, "src" to IconRole.FOLDER_CODE, "code" to IconRole.FOLDER_CODE, ".git" to IconRole.FOLDER_CODE,
    "public" to IconRole.FOLDER_PUBLIC, "shared" to IconRole.FOLDER_PUBLIC,
    "templates" to IconRole.FOLDER_TEMPLATES,
    "recent" to IconRole.FOLDER_RECENT,
    "favorites" to IconRole.FOLDER_FAVORITES, "favourites" to IconRole.FOLDER_FAVORITES, "bookmarks" to IconRole.FOLDER_FAVORITES,
    "private" to IconRole.FOLDER_LOCKED, "secure" to IconRole.FOLDER_LOCKED, "vault" to IconRole.FOLDER_LOCKED,
    "cloud" to IconRole.FOLDER_CLOUD, "drive" to IconRole.FOLDER_CLOUD, "dropbox" to IconRole.FOLDER_CLOUD, "onedrive" to IconRole.FOLDER_CLOUD,
    ".trash" to IconRole.TRASH, "trash" to IconRole.TRASH, "recycle bin" to IconRole.TRASH, ".recycle" to IconRole.TRASH,
)

private val textExts = setOf("txt", "log", "nfo", "cfg", "conf", "ini", "properties", "env", "rtf")
private val wordExts = setOf("doc", "docx", "odt", "pages", "wpd")
private val sheetExts = setOf("xls", "xlsx", "ods", "csv", "tsv", "numbers")
private val slidesExts = setOf("ppt", "pptx", "odp", "key")
private val htmlExts = setOf("html", "htm", "xhtml", "mht", "mhtml")
private val jsonExts = setOf("json", "xml", "yaml", "yml", "toml", "plist")
private val fontExts = setOf("ttf", "otf", "woff", "woff2", "ttc", "fnt")
private val ebookExts = setOf("epub", "mobi", "azw", "azw3", "fb2", "djvu", "cbz", "cbr")
private val diskExts = setOf("iso", "img", "dmg", "vhd", "vmdk", "bin")
private val execExts = setOf("sh", "bash", "bat", "cmd", "ps1", "exe", "msi", "so", "elf", "run", "appimage", "deb", "rpm")
private val dbExts = setOf("db", "sqlite", "sqlite3", "realm", "mdb", "accdb")
private val certExts = setOf("pem", "crt", "cer", "der", "p12", "pfx", "key", "pub", "asc", "gpg", "jks", "keystore")

/** The pack picture that fits this file or folder. */
fun FileEntry.iconRole(): IconRole {
    if (isDirectory) return specialFolders[name.lowercase()] ?: IconRole.FOLDER
    return when (extension) {
        "pdf" -> IconRole.PDF
        "md", "markdown" -> IconRole.MARKDOWN
        "torrent" -> IconRole.TORRENT
        in textExts -> IconRole.TEXT
        in wordExts -> IconRole.WORD
        in sheetExts -> IconRole.SHEET
        in slidesExts -> IconRole.SLIDES
        in htmlExts -> IconRole.HTML
        in jsonExts -> IconRole.JSON
        in fontExts -> IconRole.FONT
        in ebookExts -> IconRole.EBOOK
        in diskExts -> IconRole.DISK
        in execExts -> IconRole.EXEC
        in dbExts -> IconRole.DATABASE
        in certExts -> IconRole.CERT
        in FileTypes.images -> IconRole.IMAGE
        in FileTypes.videos -> IconRole.VIDEO
        in FileTypes.audio -> IconRole.AUDIO
        in FileTypes.archives -> IconRole.ARCHIVE
        in FileTypes.apps -> IconRole.APK
        in FileTypes.code -> IconRole.CODE
        in FileTypes.documents -> IconRole.TEXT
        else -> IconRole.FILE
    }
}

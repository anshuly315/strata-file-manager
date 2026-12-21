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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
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
                    }?.let { if (role2.button) it else EvenSize.even(it) }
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

/** The pack the skin draws with right now (its dark-mode pack in dark mode), or null for none. */
@Composable
fun currentPack(set: IconSet = LocalSkin.current.skin.layout.iconSet): String? {
    val base = set.pack ?: return null
    // A skin made from a MiXplorer theme names its own imported pack, and maybe another for dark mode.
    val active = LocalSkin.current
    val own = if (base == "custom") {
        (if (active.colors.isDark) active.skin.layout.iconPackDark ?: active.skin.layout.iconPack else active.skin.layout.iconPack ?: active.skin.layout.iconPackDark)
    } else null
    // "asset:<folder>" is a pack built into the app (a bundled theme's own icons).
    return when {
        own == null -> base
        own.startsWith("asset:") -> own.removePrefix("asset:")
        else -> "custom:$own"
    }
}

/** The pack picture for [role], or null when [set] is not a pack. */
@Composable
fun rememberPackIcon(set: IconSet, role: IconRole, exact: Boolean = false): ImageBitmap? {
    val pack = currentPack(set) ?: return null
    val base = set.pack
    val context = LocalContext.current
    val active = LocalSkin.current
    val version = if (base == "custom") CustomIconPacks.version else 0
    val page = active.colors.background.toArgb()
    val ink = active.colors.accent.toArgb()
    return remember(pack, role, version, exact, page, ink) {
        IconPacks.load(context, pack, role, exact)?.let { IconFit.fitFor(pack, it, page, ink) }
    }
}

/**
 * Makes a pack picture readable on the page it lands on. Packs drawn for a dark page (white glyphs, a pale
 * glass folder, Dracula's white bin) vanish on a light one, and the reverse. A picture that barely stands
 * out is redrawn in the skin's accent; one that already reads is left exactly as drawn.
 */
object IconFit {
    private val cache = LruCache<String, ImageBitmap>(96)

    /**
     * Only packs made for another page get refitted: MiXplorer themes' packs (drawn for dark pages) and the
     * person's own. The built-in packs (Big Sur's white pages, Windows) are drawn for the page they're on.
     */
    fun fitFor(pack: String, picture: ImageBitmap, page: Int, ink: Int): ImageBitmap =
        if (pack.startsWith("mit-") || pack.startsWith("custom")) fit(picture, page, ink) else picture

    fun fit(picture: ImageBitmap, page: Int, ink: Int): ImageBitmap {
        val key = "${System.identityHashCode(picture)}/$page/$ink"
        cache.get(key)?.let { return it }
        // Only one-colour pictures are redrawn: a many-coloured one (Ayu's popcorn) keeps its colours,
        // which carry it even where its outline is pale.
        val out = if (contrast(picture, page) >= 1.6 || colourful(picture)) picture else tinted(picture, ink)
        cache.put(key, out)
        return out
    }

    /** How far the picture's visible pixels, on average, stand out from [page] (WCAG contrast). */
    private fun contrast(picture: ImageBitmap, page: Int): Double {
        val small = android.graphics.Bitmap.createScaledBitmap(picture.asAndroidBitmap(), 32, 32, true)
        var weight = 0.0
        var lum = 0.0
        for (y in 0 until 32) for (x in 0 until 32) {
            val c = small.getPixel(x, y)
            val a = (c ushr 24) / 255.0
            if (a < 0.08) continue
            weight += a
            lum += a * androidx.core.graphics.ColorUtils.calculateLuminance(c or (0xFF shl 24))
        }
        if (weight < 1.0) return 21.0
        // Half-see-through pixels show the page through them, so they count as part page.
        val cover = (weight / 1024.0 * 4).coerceAtMost(1.0)
        val mean = lum / weight
        val pageLum = androidx.core.graphics.ColorUtils.calculateLuminance(page or (0xFF shl 24))
        val seen = mean * cover + pageLum * (1 - cover)
        return (maxOf(seen, pageLum) + 0.05) / (minOf(seen, pageLum) + 0.05)
    }

    /** Whether a fair share of the picture's visible pixels are strongly coloured. */
    private fun colourful(picture: ImageBitmap): Boolean {
        val small = android.graphics.Bitmap.createScaledBitmap(picture.asAndroidBitmap(), 32, 32, true)
        var seen = 0
        var vivid = 0
        val hsl = FloatArray(3)
        for (y in 0 until 32) for (x in 0 until 32) {
            val c = small.getPixel(x, y)
            if ((c ushr 24) < 40) continue
            seen++
            androidx.core.graphics.ColorUtils.colorToHSL(c, hsl)
            if (hsl[1] > 0.45f && hsl[2] in 0.2f..0.85f) vivid++
        }
        return seen > 0 && vivid * 5 >= seen
    }

    private fun tinted(picture: ImageBitmap, ink: Int): ImageBitmap {
        val source = picture.asAndroidBitmap()
        val out = android.graphics.Bitmap.createBitmap(source.width, source.height, android.graphics.Bitmap.Config.ARGB_8888)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = android.graphics.PorterDuffColorFilter(ink or (0xFF shl 24), android.graphics.PorterDuff.Mode.SRC_IN)
        }
        android.graphics.Canvas(out).drawBitmap(source, 0f, 0f, paint)
        return out.asImageBitmap()
    }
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

/**
 * Makes a pack's pictures the same visual size. Packs draw at different scales (Fluent's folder small in its
 * square, Ayu's filling it), so each picture is trimmed to what it draws and re-centred at a size set by how
 * much of its square it fills: a full square tile is drawn a little smaller than a circle, and a thin glyph
 * a little larger, so they all look alike in weight, as icon guidelines do with their keylines.
 */
object EvenSize {
    fun even(picture: ImageBitmap): ImageBitmap {
        val src = picture.asAndroidBitmap()
        val w = src.width
        val h = src.height
        if (w < 8 || h < 8) return picture
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        var left = w; var top = h; var right = -1; var bottom = -1
        var solid = 0
        for (y in 0 until h) for (x in 0 until w) {
            val a = px[y * w + x] ushr 24
            if (a > 24) {
                if (x < left) left = x
                if (x > right) right = x
                if (y < top) top = y
                if (y > bottom) bottom = y
            }
            if (a > 128) solid++
        }
        if (right < 0) return picture
        val bw = right - left + 1
        val bh = bottom - top + 1
        val side = maxOf(bw, bh)
        val fill = solid.toFloat() / (side.toFloat() * side)
        val share = (0.98f - 0.22f * fill).coerceIn(0.74f, 0.92f)
        val size = maxOf(w, h)
        val out = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
        // Sized by the drawn box's average side, not its longest, so a wide 7z and a tall bin look alike;
        // never wider than the square.
        val scale = minOf(size * share / kotlin.math.sqrt(bw.toFloat() * bh), size * 0.96f / side)
        val dw = bw * scale
        val dh = bh * scale
        val dst = android.graphics.RectF((size - dw) / 2f, (size - dh) / 2f, (size + dw) / 2f, (size + dh) / 2f)
        android.graphics.Canvas(out).drawBitmap(
            src, android.graphics.Rect(left, top, right + 1, bottom + 1), dst,
            android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG),
        )
        return out.asImageBitmap()
    }
}

/**
 * How a pack draws its pictures, read from its own pictures of the kinds of file: as coloured circles with a
 * white symbol (Mix), coloured squares (MZi), rounded tiles (Ayu, Fluent), or bare symbols (Dracula, Glyph).
 * Pictures a pack lacks, the apps on Home and the shortcut badges are drawn this way, in [colours], the
 * pack's own colours, so nothing stands apart from the pack's pictures beside it.
 */
class PackLook(val shape: Shape, val colours: List<Color>, val ink: Color?) {
    enum class Shape { CIRCLE, SQUARE, ROUNDED, GLYPH }

    /** The pack colour nearest in hue to [want], so an app keeps its own colour in the pack's version of it. */
    fun nearest(want: Color): Color {
        if (colours.isEmpty()) return want
        val h = hsl(want)
        if (h[1] < 0.15f) return colours.minByOrNull { hsl(it)[1] } ?: want
        return colours.minByOrNull { c ->
            val o = hsl(c)
            val d = kotlin.math.abs(o[0] - h[0]).let { minOf(it, 360f - it) }
            d + (if (o[1] < 0.2f) 200f else 0f)
        } ?: want
    }

    companion object {
        private val cache = HashMap<String, PackLook?>()
        private val samples = listOf(
            IconRole.IMAGE, IconRole.VIDEO, IconRole.AUDIO, IconRole.TEXT, IconRole.APK,
            IconRole.ARCHIVE, IconRole.TRASH, IconRole.PDF, IconRole.WORD, IconRole.CODE,
        )

        fun hsl(c: Color) = FloatArray(3).also { androidx.core.graphics.ColorUtils.colorToHSL(c.toArgb(), it) }

        fun of(context: Context, pack: String): PackLook? = cache.getOrPut(pack) {
            val pictures = samples.mapNotNull { IconPacks.load(context, pack, it, exact = true) }
            if (pictures.size < 4) null else read(pictures)
        }

        private fun read(pictures: List<ImageBitmap>): PackLook {
            val shapes = HashMap<Shape?, Int>()
            val colours = ArrayList<Color>()
            var oneColour = 0
            for (p in pictures) {
                val small = android.graphics.Bitmap.createScaledBitmap(p.asAndroidBitmap(), 48, 48, true)
                val px = IntArray(48 * 48)
                small.getPixels(px, 0, 48, 0, 0, 48, 48)
                var l = 48; var t = 48; var r = -1; var b = -1
                for (y in 0 until 48) for (x in 0 until 48) if ((px[y * 48 + x] ushr 24) > 128) {
                    if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > b) b = y
                }
                if (r < 0) continue
                val bw = r - l + 1
                val bh = b - t + 1
                var solid = 0
                val hues = HashMap<Int, Int>()
                val sums = HashMap<Int, LongArray>()
                for (y in t..b) for (x in l..r) {
                    val c = px[y * 48 + x]
                    if ((c ushr 24) <= 128) continue
                    solid++
                    val h = FloatArray(3)
                    androidx.core.graphics.ColorUtils.colorToHSL(c, h)
                    // Colours, binned: the main fill of a tile, or a glyph's colour. Near-white symbols on a
                    // tile are left out, so a tile's colour is its fill.
                    if (h[2] > 0.9f) continue
                    val bin = if (h[1] < 0.18f) -1 - (h[2] * 4).toInt() else (h[0] / 20f).toInt()
                    hues[bin] = (hues[bin] ?: 0) + 1
                    val s = sums.getOrPut(bin) { LongArray(4) }
                    s[0] += ((c shr 16) and 0xFF).toLong(); s[1] += ((c shr 8) and 0xFF).toLong(); s[2] += (c and 0xFF).toLong(); s[3]++
                }
                val fill = solid.toFloat() / (bw * bh)
                val square = kotlin.math.abs(bw - bh) <= maxOf(bw, bh) / 8
                fun at(x: Int, y: Int) = (px[y * 48 + x] ushr 24) > 128
                val corners = listOf(at(l, t), at(r, t), at(l, b), at(r, b)).count { it }
                val inset = maxOf(1, maxOf(bw, bh) / 10)
                val nearCorners = listOf(at(l + inset, t + inset), at(r - inset, t + inset), at(l + inset, b - inset), at(r - inset, b - inset)).count { it }
                val shape = when {
                    !square || fill < 0.6f -> null
                    corners >= 3 && fill > 0.9f -> Shape.SQUARE
                    fill in 0.7f..0.84f && corners == 0 && nearCorners <= 1 -> Shape.CIRCLE
                    fill > 0.84f && corners <= 1 -> Shape.ROUNDED
                    else -> null
                }
                shapes[shape] = (shapes[shape] ?: 0) + 1
                val main = hues.maxByOrNull { it.value }
                if (main != null) {
                    if (main.value > solid * 0.8f) oneColour++
                    val s = sums.getValue(main.key)
                    colours += Color(red = (s[0] / s[3]).toInt(), green = (s[1] / s[3]).toInt(), blue = (s[2] / s[3]).toInt())
                }
            }
            val (top, count) = shapes.entries.maxByOrNull { it.value }?.let { it.key to it.value } ?: (null to 0)
            val shape = when {
                top != null && count * 2 >= pictures.size -> top
                // Bare, mostly one-coloured symbols.
                oneColour * 2 >= pictures.size -> Shape.GLYPH
                // Drawings (Fluent, Win Explorer, Ayu): their tiles are rounded squares.
                else -> Shape.ROUNDED
            }
            // Only clear, mid-light colours fill tiles: Ayu's slate APK and 7z backgrounds made heavy dark-grey
            // tiles of everything near their hue.
            val vivid = colours.filter { hsl(it).let { h -> h[1] > 0.3f && h[2] in 0.32f..0.8f } }
            // Bare symbols all in one plain colour (Glass's white): that colour inks them; the page decides it.
            val ink = if (shape == Shape.GLYPH && vivid.size * 3 < colours.size) colours.firstOrNull() else null
            return PackLook(shape, vivid.ifEmpty { colours }.distinctBy { (hsl(it)[0] / 15f).toInt() }, ink)
        }
    }
}

/** The look of the skin's pack, or null when the skin draws no pack (or a pack too small to read one from). */
@Composable
fun rememberPackLook(): PackLook? {
    val pack = currentPack() ?: return null
    val context = LocalContext.current
    val version = if (pack.startsWith("custom")) CustomIconPacks.version else 0
    return remember(pack, version) { PackLook.of(context, pack) }
}

/**
 * A badge drawn in [look]: [symbol] (or the one-colour [mask], an app's themed-icon drawing) in white on a
 * tile of the pack's shape filled with [colour], or alone in that colour when the pack draws bare symbols.
 * Bare symbols that wouldn't read on the page take the skin's accent, as the pack's own pictures do there.
 */
@Composable
fun PackBadge(look: PackLook, colour: Color, size: androidx.compose.ui.unit.Dp, symbol: ImageVector? = null, mask: ImageBitmap? = null, exact: Boolean = false) {
    val active = LocalSkin.current
    val page = active.colors.background
    val tint = if (exact) colour else look.nearest(colour)
    // The same keylines EvenSize gives the pack's pictures.
    val tile = when (look.shape) {
        PackLook.Shape.SQUARE -> 0.76f
        PackLook.Shape.CIRCLE -> 0.81f
        PackLook.Shape.ROUNDED -> 0.78f
        PackLook.Shape.GLYPH -> 0.86f
    }
    val inner = size * tile
    androidx.compose.foundation.layout.Box(Modifier.size(size), contentAlignment = androidx.compose.ui.Alignment.Center) {
        if (look.shape == PackLook.Shape.GLYPH) {
            val base = if (exact) tint else look.ink ?: tint
            val ink = if (contrast(base, page) < 2.2) active.colors.accent else base
            // As large as the pack's own bare symbols beside it (EvenSize draws those at about 0.9).
            Glyph(symbol, mask, ink, size * 1.04f)
        } else {
            val shape = when (look.shape) {
                PackLook.Shape.CIRCLE -> androidx.compose.foundation.shape.CircleShape
                PackLook.Shape.SQUARE -> androidx.compose.foundation.shape.RoundedCornerShape(inner * 0.08f)
                else -> androidx.compose.foundation.shape.RoundedCornerShape(inner * 0.24f)
            }
            val fill = if (look.shape == PackLook.Shape.ROUNDED) {
                androidx.compose.ui.graphics.Brush.linearGradient(listOf(lerp(tint, Color.White, 0.14f), lerp(tint, Color.Black, 0.14f)))
            } else androidx.compose.ui.graphics.SolidColor(tint)
            androidx.compose.foundation.layout.Box(
                Modifier.size(inner).clip(shape).background(fill),
                contentAlignment = androidx.compose.ui.Alignment.Center,
            ) {
                Glyph(symbol, mask, if (tint.luminance() > 0.62f) Color(0xFF2A2A2A) else Color.White, inner * 0.56f)
            }
        }
    }
}

@Composable
private fun Glyph(symbol: ImageVector?, mask: ImageBitmap?, ink: Color, size: androidx.compose.ui.unit.Dp) {
    when {
        mask != null -> Image(mask, contentDescription = null, colorFilter = ColorFilter.tint(ink), modifier = Modifier.size(size * 0.9f))
        symbol != null -> Icon(symbol, contentDescription = null, tint = ink, modifier = Modifier.size(size))
    }
}

private fun contrast(a: Color, b: Color): Double {
    val la = androidx.core.graphics.ColorUtils.calculateLuminance(a.toArgb())
    val lb = androidx.core.graphics.ColorUtils.calculateLuminance(b.toArgb())
    return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
}

/**
 * Trims a one-colour drawing to what it draws, re-centred in a square with a little room round it, so
 * every app's drawing sits at the same size whatever margin the app gave it.
 */
fun trimMask(mask: ImageBitmap): ImageBitmap = EvenSize.even(mask)

/**
 * A pack picture for [role]: the pack's own; for a folder it lacks, its own picture of that kind of file
 * (Pictures shows its Images picture, as the kinds on Home do); else one drawn in the pack's look (see
 * [PackLook]). Returns false, drawing nothing, when the skin has no pack; the caller then draws its badge.
 */
@Composable
fun PackPicture(role: IconRole, symbol: ImageVector?, modifier: Modifier = Modifier, colour: Color? = null): Boolean {
    val set = LocalSkin.current.skin.layout.iconSet
    val kin = when (role) {
        IconRole.FOLDER_PICTURES -> IconRole.IMAGE
        IconRole.FOLDER_VIDEOS -> IconRole.VIDEO
        IconRole.FOLDER_MUSIC -> IconRole.AUDIO
        IconRole.FOLDER_DOCUMENTS -> IconRole.TEXT
        else -> null
    }
    val own = rememberPackIcon(set, role, exact = true) ?: kin?.let { rememberPackIcon(set, it, exact = true) }
    if (own != null) {
        if (role.button) Icon(own, contentDescription = null, modifier = modifier, tint = LocalContentColor.current)
        else Image(own, contentDescription = null, modifier = modifier)
        return true
    }
    val look = rememberPackLook() ?: return false
    if (symbol == null) return false
    val tint = colour ?: when (role) {
        IconRole.FOLDER_DOWNLOAD -> Color(0xFF2E9BEA)
        IconRole.FOLDER_CAMERA -> Color(0xFF30B07A)
        else -> LocalSkin.current.colors.accent
    }
    androidx.compose.foundation.layout.BoxWithConstraints(modifier, contentAlignment = androidx.compose.ui.Alignment.Center) {
        PackBadge(look, tint, minOf(maxWidth, maxHeight), symbol = symbol)
    }
    return true
}


/** The pack [skin] draws with on its [dark] or light side, or null when it draws none. */
fun packFor(skin: Skin, dark: Boolean): String? {
    val base = skin.layout.iconSet.pack ?: return null
    if (base != "custom") return base
    val own = (if (dark) skin.layout.iconPackDark ?: skin.layout.iconPack else skin.layout.iconPack ?: skin.layout.iconPackDark) ?: return null
    return if (own.startsWith("asset:")) own.removePrefix("asset:") else "custom:$own"
}

/** [role]'s own picture in [skin]'s pack (not the active skin's), for the previews in Skins. */
@Composable
fun rememberSkinPackIcon(skin: Skin, dark: Boolean, role: IconRole, page: Color, ink: Color): ImageBitmap? {
    val pack = packFor(skin, dark) ?: return null
    val context = LocalContext.current
    val p = page.toArgb()
    val i = ink.toArgb()
    return remember(pack, role, p, i) { IconPacks.load(context, pack, role, exact = true)?.let { IconFit.fitFor(pack, it, p, i) } }
}

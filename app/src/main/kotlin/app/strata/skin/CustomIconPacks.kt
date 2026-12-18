package app.strata.skin

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Icon packs the person brings: a zip of pictures named after [IconRole.asset] (folder.png, pdf.webp,
 * a_copy.png…), or after MiXplorer's skin names (file_icon_pdf.png…). They live in files/iconpacks/<id>/,
 * and the one in use shows when the skin's icons are set to [IconSet.CUSTOM].
 */
object CustomIconPacks {
    private const val PREFS = "iconpacks"
    private const val ACTIVE = "active"
    private const val MAX_ENTRIES = 400
    private const val MAX_PICTURE_BYTES = 4L * 1024 * 1024
    private const val SIZE = 144

    /** Bumped on every change, so pictures on screen load again. */
    var version by mutableIntStateOf(0)
        private set

    private fun root(context: Context) = File(context.filesDir, "iconpacks").apply { mkdirs() }

    /** Imported packs: id to name. */
    fun list(context: Context): List<Pair<String, String>> =
        root(context).listFiles().orEmpty().filter { it.isDirectory }.sortedBy { it.name }
            .map { it.name to (File(it, "name.txt").takeIf { f -> f.isFile }?.readText()?.trim()?.ifEmpty { null } ?: it.name) }

    fun active(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(ACTIVE, null)
            ?.takeIf { File(root(context), it).isDirectory }

    fun setActive(context: Context, id: String?) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(ACTIVE, id).apply()
        IconPacks.clear()
        version++
    }

    /** Shows pictures again after packs were added. */
    fun refresh() {
        IconPacks.clear()
        version++
    }

    fun delete(context: Context, id: String) {
        File(root(context), id).deleteRecursively()
        if (active(context) == null) setActive(context, list(context).firstOrNull()?.first) else { IconPacks.clear(); version++ }
    }

    /** The picture file for [role] in pack [id], or in the pack chosen last, if there is one. */
    fun file(context: Context, role: IconRole, id: String? = null): File? {
        val use = id?.takeIf { File(root(context), it).isDirectory } ?: active(context) ?: return null
        return File(File(root(context), use), "${role.asset}.webp").takeIf { it.isFile }
    }

    /** Some of MiXplorer's skin picture names, so its icon packs can be brought in too. */
    private val aliases: Map<String, IconRole> = mapOf(
        "icon_folder" to IconRole.FOLDER, "folder" to IconRole.FOLDER, "icon_folder_opened" to IconRole.FOLDER_OPEN,
        "file_icon_default" to IconRole.FILE, "file_icon_apk" to IconRole.APK, "file_icon_archive" to IconRole.ARCHIVE,
        "file_icon_7z" to IconRole.ARCHIVE, "file_icon_rar" to IconRole.ARCHIVE, "file_icon_audio" to IconRole.AUDIO,
        "file_icon_db" to IconRole.DATABASE, "file_icon_doc" to IconRole.WORD, "file_icon_epub" to IconRole.EBOOK,
        "file_icon_excel" to IconRole.SHEET, "file_icon_font" to IconRole.FONT, "file_icon_image" to IconRole.IMAGE,
        "file_icon_key" to IconRole.CERT, "file_icon_markup" to IconRole.HTML, "file_icon_pdf" to IconRole.PDF,
        "file_icon_ppoint" to IconRole.SLIDES, "file_icon_read" to IconRole.TEXT, "file_icon_script" to IconRole.EXEC,
        "file_icon_torrent" to IconRole.TORRENT, "file_icon_video" to IconRole.VIDEO,
        "file_icon_drawer_internal" to IconRole.INTERNAL, "file_icon_drawer_sd" to IconRole.SD_CARD,
        "file_icon_drawer_usb" to IconRole.USB, "file_icon_drawer_root" to IconRole.ROOT,
        "file_icon_drawer_trash" to IconRole.TRASH, "file_icon_drawer_recent" to IconRole.FOLDER_RECENT,
        "file_icon_drawer_smb" to IconRole.SERVER, "file_icon_drawer_ftp" to IconRole.SERVER,
        "file_icon_drawer_webdav" to IconRole.CLOUD,
        "file_icon_drawer_sftp" to IconRole.SERVER, "file_icon_drawer_document" to IconRole.FOLDER_DOCUMENTS,
        "file_icon_drawer_audio" to IconRole.FOLDER_MUSIC, "file_icon_drawer_video" to IconRole.FOLDER_VIDEOS,
        "file_icon_drawer_archive" to IconRole.ARCHIVE, "file_icon_drawer_folder" to IconRole.FOLDER_FAVORITES,
        "file_icon_font_ttf" to IconRole.FONT, "file_icon_ttf" to IconRole.FONT,
    )

    /** MiXplorer draws a few kinds with one picture that Strata keeps apart; that picture fills those too. */
    private val alsoFor: Map<String, List<IconRole>> = mapOf(
        "file_icon_markup" to listOf(IconRole.JSON),
        "file_icon_read" to listOf(IconRole.MARKDOWN),
        "file_icon_script" to listOf(IconRole.CODE),
    )

    private fun roleFor(entryName: String): IconRole? {
        val base = entryName.substringAfterLast('/').substringBeforeLast('.').lowercase()
        return IconRole.entries.firstOrNull { it.asset == base || it.name.lowercase() == base } ?: aliases[base]
    }

    /** Reads a zip of pictures into a new pack and puts it in use. Returns the pack's name and picture count. */
    fun import(context: Context, uri: Uri, fallbackName: String): Pair<String, Int> {
        val input = context.contentResolver.openInputStream(uri) ?: error("The file could not be opened")
        val id = "pack" + System.currentTimeMillis()
        val (name, count) = input.buffered().use { read(context, it, id, fallbackName) }
        setActive(context, id)
        return name to count
    }

    /** Writes the pictures with icon names in a zip into pack [id]. Returns its name and picture count. */
    private fun read(context: Context, input: java.io.InputStream, id: String, fallbackName: String): Pair<String, Int> {
        val dir = File(root(context), id).apply { mkdirs() }
        val written = HashMap<IconRole, Boolean>() // true when written from the picture's own name
        var name = fallbackName
        try {
            ZipInputStream(input).use { zip ->
                var seen = 0
                while (true) {
                    val entry: ZipEntry = zip.nextEntry ?: break
                    if (++seen > MAX_ENTRIES) break
                    if (entry.isDirectory) continue
                    val lower = entry.name.lowercase()
                    if (lower.endsWith("name.txt")) {
                        name = readUpTo(zip, 200).decodeToString().trim().take(40).ifEmpty { name }
                        continue
                    }
                    if (!(lower.endsWith(".png") || lower.endsWith(".webp") || lower.endsWith(".jpg") || lower.endsWith(".jpeg"))) continue
                    if (lower.endsWith(".9.png")) continue
                    val role = roleFor(entry.name) ?: continue
                    val base = entry.name.substringAfterLast('/').substringBeforeLast('.').lowercase()
                    val targets = listOf(role) + alsoFor[base].orEmpty()
                    if (targets.all { written[it] == true }) continue
                    val bytes = readUpTo(zip, MAX_PICTURE_BYTES.toInt() + 1)
                    if (bytes.size > MAX_PICTURE_BYTES) continue
                    val picture = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: continue
                    targets.forEachIndexed { i, target ->
                        // A picture's own name wins over one that only stands in for it.
                        if (written[target] == true || (i > 0 && written.containsKey(target))) return@forEachIndexed
                        val size = if (target.button) 96 else maxOf(picture.width, picture.height).coerceIn(SIZE, 192)
                        val shaped = fit(picture, size, mask = target.button)
                        File(dir, "${target.asset}.webp").outputStream().use { shaped.compress(webp(), 92, it) }
                        written[target] = i == 0
                    }
                }
            }
        } catch (e: Exception) {
            dir.deleteRecursively()
            throw e
        }
        if (written.isEmpty()) {
            dir.deleteRecursively()
            error("No pictures with icon names were found in it")
        }
        File(dir, "name.txt").writeText(name)
        return name to written.size
    }

    /** Writes [pack] (a built-in pack's folder name, or "custom" for the one in use) as a zip, with a list of names. */
    fun export(context: Context, pack: String, name: String, uri: Uri) {
        val out = context.contentResolver.openOutputStream(uri) ?: error("The file could not be written")
        ZipOutputStream(out.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry("name.txt")); zip.write(name.toByteArray()); zip.closeEntry()
            zip.putNextEntry(ZipEntry("README.txt"))
            zip.write(readme().toByteArray())
            zip.closeEntry()
            for (role in IconRole.entries) {
                val bytes = if (pack == "custom") {
                    file(context, role)?.readBytes()
                } else {
                    runCatching { context.assets.open("iconpacks/$pack/${role.asset}.webp").use { it.readBytes() } }.getOrNull()
                } ?: continue
                zip.putNextEntry(ZipEntry("${role.asset}.webp")); zip.write(bytes); zip.closeEntry()
            }
        }
    }

    /** Reads at most [limit] bytes of the current zip entry. */
    private fun readUpTo(input: java.io.InputStream, limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (out.size() < limit) {
            val n = input.read(buffer, 0, minOf(buffer.size, limit - out.size()))
            if (n < 0) break
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }

    private fun readme() = buildString {
        appendLine("Strata icon pack. Replace any picture with your own (PNG, WebP or JPEG, square, 144 px or more),")
        appendLine("keeping its name, then zip the files and import the zip in Strata: Skins > Make it yours > Icons.")
        appendLine("Pictures you leave out fall back to a plainer one. Buttons (a_*) are drawn in one colour from their shape.")
        appendLine("Names also accepted: MiXplorer's file_icon_* names. Only share pictures you are allowed to share.")
        appendLine()
        for (role in IconRole.entries) appendLine("${role.asset}${if (role.button) "   (button)" else ""}")
    }

    @Suppress("DEPRECATION")
    private fun webp() = if (android.os.Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP

    /** Scales [src] into a square of [size], centred; a [mask] keeps only the shape, in white. */
    private fun fit(src: Bitmap, size: Int, mask: Boolean): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val scale = size.toFloat() / maxOf(src.width, src.height)
        val w = src.width * scale
        val h = src.height * scale
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        if (mask) paint.colorFilter = PorterDuffColorFilter(android.graphics.Color.WHITE, PorterDuff.Mode.SRC_IN)
        Canvas(out).drawBitmap(src, null, android.graphics.RectF((size - w) / 2, (size - h) / 2, (size + w) / 2, (size + h) / 2), paint)
        return out
    }
}

/** Import, export and choose the person's own icon packs. Shown under the icon choice. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomIconPackRow(set: IconSet, onUseCustom: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val version = CustomIconPacks.version
    var busy by remember { mutableStateOf(false) }
    val packs = remember(version) { CustomIconPacks.list(context) }
    val active = remember(version) { CustomIconPacks.active(context) }
    fun say(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { CustomIconPacks.import(context, uri, "My icons ${packs.size + 1}") } }
            busy = false
            result.onSuccess { (name, count) -> onUseCustom(); say("Added $name: $count pictures") }
                .onFailure { say("Couldn't add the icon pack: ${it.message}") }
        }
    }
    val exportPack = if (set == IconSet.CUSTOM) "custom" else set.pack ?: "material"
    val exportName = if (set == IconSet.CUSTOM) packs.firstOrNull { it.first == active }?.second ?: "My icons" else set.label
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { CustomIconPacks.export(context, exportPack, exportName, uri) } }
            result.onSuccess { say("Saved $exportName as a zip. Change its pictures and import it back.") }
                .onFailure { say("Couldn't save: ${it.message}") }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Your own icon packs", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        Text(
            "Import a zip of pictures named like folder.png or pdf.png (MiXplorer's file_icon names work too). " +
                "Save a pack as a template to see every name.",
            style = MaterialTheme.typography.bodySmall,
            color = LocalSkin.current.colors.textSecondary,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((id, name) in packs) {
                FilterChip(
                    selected = set == IconSet.CUSTOM && id == active,
                    onClick = { CustomIconPacks.setActive(context, id); onUseCustom() },
                    label = { Text(name) },
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(enabled = !busy, onClick = { importer.launch(arrayOf("application/zip", "application/octet-stream", "application/x-zip-compressed")) }) {
                Text(if (busy) "Adding…" else "Import pack")
            }
            OutlinedButton(onClick = { exporter.launch("${exportName.replace(' ', '-')}-icons.zip") }) {
                Text("Save ${if (set.drawn) exportName else "Material colour"} as template")
            }
            if (set == IconSet.CUSTOM && active != null) {
                TextButton(onClick = { CustomIconPacks.delete(context, active) }) { Text("Remove this pack") }
            }
        }
    }
}

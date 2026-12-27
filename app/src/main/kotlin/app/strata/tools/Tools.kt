package app.strata.tools

import androidx.compose.ui.Modifier
import app.strata.feel.announced
import app.strata.skin.IconRole
import app.strata.skin.PackIcon
import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import app.strata.ops.OperationScope
import app.strata.ops.Operations
import app.strata.skin.LocalSkin
import app.strata.skin.SkinBackdrop
import app.strata.skin.barTitle
import app.strata.skin.skinTopBarColors
import app.strata.vfs.Paths
import app.strata.vfs.Archives
import app.strata.vfs.FileEntry
import app.strata.vfs.TextFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File

/** The screens Strata opens files in itself. Everything else goes to another app. */
enum class BuiltIn { ARCHIVE, EDITOR, APK, PHOTO, VIDEO, PDF, HEX, DATABASE, TABLE, BIGTEXT, TREE, MARKDOWN, FONT, HTML, AUDIO, EPUB, COMIC }

object Tools {
    val apkTypes = setOf("apk", "apks", "xapk", "apkm")
    /** Pictures Android can decode itself. */
    val photoTypes = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "avif")
    /** Videos Android's own player usually plays. */
    val videoTypes = setOf("mp4", "m4v", "mkv", "webm", "3gp", "mov")
    val databaseTypes = setOf("db", "sqlite", "sqlite3", "db3")
    val tableTypes = setOf("csv", "tsv")
    val markdownTypes = setOf("md", "markdown")
    val fontTypes = setOf("ttf", "otf", "ttc")
    /** Files the tree view reads: the editor offers it for these. */
    val treeTypes = setOf("json", "geojson", "webmanifest", "xml", "svg", "plist", "gpx", "kml", "xsd", "xsl", "rss", "atom")
    /** Text files larger than this open in the reader for large files instead of the editor. */
    const val EDITOR_LIMIT = 512L * 1024

    /** Where a tap on [entry] leads inside Strata, or null if it belongs to another app. */
    val htmlTypes = setOf("html", "htm", "xhtml")
    val audioTypes = app.strata.vfs.FileTypes.audio - setOf("mid", "wma")

    /** The feature each viewer belongs to; null for the ones Strata can't do without (archives, the hex viewer). */
    fun featureOf(viewer: BuiltIn): app.strata.settings.Feature? = when (viewer) {
        BuiltIn.PHOTO -> app.strata.settings.Feature.PHOTOS
        BuiltIn.VIDEO -> app.strata.settings.Feature.VIDEOS
        BuiltIn.AUDIO -> app.strata.settings.Feature.MUSIC
        BuiltIn.PDF -> app.strata.settings.Feature.PDF
        BuiltIn.EPUB, BuiltIn.COMIC -> app.strata.settings.Feature.BOOKS
        BuiltIn.EDITOR, BuiltIn.BIGTEXT, BuiltIn.MARKDOWN, BuiltIn.TABLE, BuiltIn.TREE -> app.strata.settings.Feature.TEXT
        BuiltIn.HTML -> app.strata.settings.Feature.WEB
        BuiltIn.DATABASE -> app.strata.settings.Feature.DATABASES
        BuiltIn.FONT -> app.strata.settings.Feature.FONTS
        BuiltIn.APK -> app.strata.settings.Feature.APK
        BuiltIn.ARCHIVE, BuiltIn.HEX -> null
    }

    /** Where a tap on [entry] leads inside Strata; null when it belongs to another app or its viewer is switched off. */
    fun builtInFor(entry: FileEntry): BuiltIn? =
        viewerFor(entry)?.takeIf { viewer -> featureOf(viewer)?.let(app.strata.settings.Features::on) ?: true }

    fun viewerFor(entry: FileEntry): BuiltIn? = when {
        entry.isDirectory -> null
        entry.extension in apkTypes -> BuiltIn.APK
        Archives.canOpen(entry.name) -> BuiltIn.ARCHIVE
        entry.extension == "pdf" -> BuiltIn.PDF
        entry.extension in databaseTypes -> BuiltIn.DATABASE
        entry.extension in fontTypes -> BuiltIn.FONT
        entry.extension in htmlTypes && entry.size <= 32L * 1024 * 1024 -> BuiltIn.HTML
        entry.extension == "epub" -> BuiltIn.EPUB
        entry.extension in app.strata.vfs.Comic.types -> BuiltIn.COMIC
        entry.extension in markdownTypes && entry.size <= 4L * 1024 * 1024 -> BuiltIn.MARKDOWN
        entry.extension in tableTypes -> if (entry.size > 8L * 1024 * 1024) BuiltIn.BIGTEXT else BuiltIn.TABLE
        entry.extension in app.strata.vfs.Playlists.types -> BuiltIn.AUDIO
        entry.extension in TextFiles.editable -> if (entry.size > EDITOR_LIMIT) BuiltIn.BIGTEXT else BuiltIn.EDITOR
        entry.extension in photoTypes -> BuiltIn.PHOTO
        entry.extension in videoTypes -> BuiltIn.VIDEO
        // "mid" and "wma" are left to other apps: Android's own player is unreliable with them.
        entry.extension in audioTypes -> BuiltIn.AUDIO
        else -> null
    }

}

/**
 * The file at [path] as something that can be read in place: the file itself, or a copy in the cache
 * when it sits behind the helper or on a server. Copies are cleared when the app next starts.
 */
suspend fun localCopy(context: Context, path: String, limit: Long = 256L shl 20): File = withContext(Dispatchers.IO) {
    if (!Operations.fs.needsCopyToOpen(path)) return@withContext File(path)
    app.strata.net.OfflineFiles.localFor(context, path)?.let { return@withContext it }
    val entry = Operations.fs.stat(path) ?: throw IllegalArgumentException("${Paths.name(path)} isn't there any more")
    if (entry.size > limit) throw IllegalArgumentException("${entry.name} is too big to fetch for a look")
    val dir = File(File(context.cacheDir, PEEK_DIR), System.nanoTime().toString()).apply { mkdirs() }
    File(dir, entry.name).also { copy ->
        Operations.fs.openInput(path).use { input -> copy.outputStream().use { input.copyTo(it) } }
    }
}

/** The shell every tool screen shares: the skin's backdrop, a title bar with Back, and room for a subtitle and actions. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolScaffold(
    title: String,
    onBack: () -> Unit,
    subtitle: String? = null,
    snackbar: SnackbarHostState? = null,
    /** Whether [subtitle] is news just now ("Page 3 copied"), which TalkBack then says by itself. */
    news: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val colors = LocalSkin.current.colors
    SkinBackdrop {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = colors.text,
            snackbarHost = { if (snackbar != null) SnackbarHost(snackbar) },
            bottomBar = bottomBar,
            topBar = {
                TopAppBar(
                    colors = skinTopBarColors(),
                    navigationIcon = { IconButton(onClick = onBack) { PackIcon(IconRole.BACK, Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
                    title = {
                        Column {
                            Text(barTitle(title), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (subtitle != null) {
                                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.barMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.announced(news))
                            }
                        }
                    },
                    actions = actions,
                )
            },
            content = content,
        )
    }
}

/**
 * Adds [sources] to the folder [inside] the archive [archive], replacing anything there by the same name.
 * The new archive is written beside the old one and only takes its place once it is complete, so a
 * failure or a cancel leaves the original as it was. Runs as a queued operation.
 */
suspend fun OperationScope.addToArchive(
    archive: File,
    sources: List<String>,
    inside: String,
    password: String? = null,
): String {
    val context = currentCoroutineContext()
    return withContext(Dispatchers.IO) {
        val parent = archive.parentFile ?: throw IllegalStateException("${archive.name} has no folder")
        val temp = File(parent, ".${archive.name}.strata-part")
        val added = sources.size
        try {
            temp.outputStream().use { out ->
                Archives.add(
                    archive, app.strata.ops.Operations.fs, sources, inside, out,
                    scratch = parent, password = password, isCancelled = { !context.isActive }, onProgress = report,
                )
            }
            if (!temp.renameTo(archive)) {
                // Some storage won't rename over a file: move the old one aside first.
                val old = File(parent, ".${archive.name}.strata-old")
                if (!archive.renameTo(old) || !temp.renameTo(archive)) {
                    old.renameTo(archive)
                    throw IllegalStateException("Couldn't replace ${archive.name}")
                }
                old.delete()
            }
        } finally {
            temp.delete()
        }
        "Added ${if (added == 1) "1 item" else "$added items"} to ${archive.name}"
    }
}

/**
 * Unpacks [archive] into a new folder in [parent] named after the archive.
 * Runs as a queued operation and returns its closing message.
 */
suspend fun OperationScope.extractArchive(
    archive: File,
    parent: String,
    only: Set<String>? = null,
    totalBytes: Long = 0,
    password: String? = null,
): String {
    val context = currentCoroutineContext()
    return withContext(Dispatchers.IO) {
        val base = Archives.baseName(archive.name)
        var target = File(parent, base)
        var n = 2
        // Never unpack over something that is already there.
        while (target.exists()) target = File(parent, "$base (${n++})")
        val count = try {
            Archives.extract(archive, target, only, totalBytes, isCancelled = { !context.isActive }, password = password, onProgress = report)
        } catch (e: Exception) {
            // A protected archive opened without its password leaves only an empty folder: take it away again.
            if (target.walkTopDown().none { it.isFile }) target.deleteRecursively()
            throw e
        }
        "Extracted ${if (count == 1) "1 file" else "$count files"} into ${target.name}"
    }
}

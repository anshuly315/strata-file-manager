package app.strata.browser

import android.content.Context
import android.content.Intent
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import app.strata.skin.IconSet
import app.strata.vfs.FileEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/*
 * Small marks on a folder that say what it is, as MiXplorer and Refile put on theirs:
 *
 * - the icon of the app a folder belongs to, in its corner: a folder named after an installed app
 *   ("Telegram", "WhatsApp") or after its package ("com.whatsapp", as under Android/data);
 * - a symbol on the folder for what it mostly holds: pictures, videos, music, documents, archives
 *   or apps.
 */

/** What a folder mostly holds and which app it belongs to. Found once per folder, off the main thread. */
data class FolderFacts(val mostly: FileKind? = null, val appPackage: String? = null)

object FolderBadges {
    private val facts = LruCache<String, FolderFacts>(512)
    private val icons = LruCache<String, ImageBitmap>(64)
    private val mutex = Mutex()
    private var byLabel: Map<String, String>? = null
    private var packages: Set<String> = emptySet()

    /** Folder names that are places, not apps, even when an app has the same name ("Music", "Files"). */
    private val PLAIN = setOf(
        "android", "download", "downloads", "documents", "pictures", "music", "movies", "dcim", "camera", "alarms",
        "notifications", "ringtones", "podcasts", "audiobooks", "recordings", "screenshots", "files", "data", "media",
        "obb", "backup", "backups", "books", "videos", "video", "photos", "images", "notes", "contacts", "calendar",
        "clock", "settings", "gallery", "phone", "messages", "cache", "log", "logs", "bluetooth",
    )
    private val MARKED = setOf(FileKind.IMAGE, FileKind.VIDEO, FileKind.AUDIO, FileKind.DOCUMENT, FileKind.ARCHIVE, FileKind.APP)

    private suspend fun apps(context: Context): Map<String, String> = mutex.withLock {
        byLabel ?: run {
            val pm = context.packageManager
            val launchers = runCatching {
                pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            }.getOrDefault(emptyList())
            val map = HashMap<String, String>()
            for (info in launchers) {
                val pkg = info.activityInfo?.packageName ?: continue
                val label = runCatching { info.loadLabel(pm).toString() }.getOrNull()?.trim()?.lowercase() ?: continue
                if (label.length >= 3) map.putIfAbsent(label, pkg)
                // "KLWP Live Wallpaper Maker" keeps its files in "KLWP".
                label.substringBefore(' ').takeIf { it.length >= 4 && it != label }?.let { map.putIfAbsent("\u0000$it", pkg) }
            }
            packages = runCatching { pm.getInstalledApplications(0).map { it.packageName }.toSet() }.getOrDefault(emptySet())
            map.also { byLabel = it }
        }
    }

    suspend fun of(context: Context, entry: FileEntry): FolderFacts {
        val key = "${entry.path}|${entry.lastModified}"
        facts.get(key)?.let { return it }
        if (!FolderDots.supports(entry.path)) return FolderFacts()
        return withContext(Dispatchers.IO) {
            val name = entry.name.lowercase()
            val labels = apps(context.applicationContext)
            val pkg = when {
                entry.name in packages -> entry.name
                name in PLAIN -> null
                else -> labels[name] ?: labels["\u0000$name"]
            }
            val kinds = runCatching {
                (File(entry.path).list() ?: emptyArray()).asSequence().take(400)
                    .filter { !it.startsWith(".") && it.lastIndexOf('.') > 0 }
                    .map { FileEntry(entry.path + "/" + it, it, false, 0L, 0L).kind() }
                    .groupingBy { it }.eachCount()
            }.getOrDefault(emptyMap())
            val total = kinds.values.sum()
            val top = kinds.maxByOrNull { it.value }
            val mostly = top?.takeIf { it.key in MARKED && it.value >= 3 && it.value * 10 >= total * 6 }?.key
            FolderFacts(mostly, pkg).also { facts.put(key, it) }
        }
    }

    suspend fun icon(context: Context, pkg: String): ImageBitmap? {
        icons.get(pkg)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching { context.packageManager.getApplicationIcon(pkg).toBitmap(96, 96).asImageBitmap() }.getOrNull()
                ?.also { icons.put(pkg, it) }
        }
    }
}

/**
 * The marks for the folder [entry], drawn over its icon of size [box]. [glyph] is false where the
 * folder shows a picture of its own, which a symbol would cover.
 */
@Composable
internal fun BoxScope.FolderMarks(entry: FileEntry, box: Dp, tint: Color, set: IconSet, glyph: Boolean) {
    if (!ViewTuning.folderBadges || box < 30.dp) return
    val context = LocalContext.current
    val facts by produceState(FolderFacts(), entry.path, entry.lastModified) { value = FolderBadges.of(context, entry) }
    val mostly = facts.mostly
    if (glyph && mostly != null) {
        Icon(
            mostly.icon(set),
            contentDescription = null,
            tint = lerp(tint, Color.Black, 0.42f),
            modifier = Modifier.align(Alignment.Center).offset(y = box * 0.07f).size(box * 0.3f),
        )
    }
    val pkg = facts.appPackage
    if (pkg != null) {
        val picture by produceState<ImageBitmap?>(null, pkg) { value = FolderBadges.icon(context, pkg) }
        picture?.let {
            Image(
                it,
                contentDescription = null,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = box * 0.06f, y = box * 0.04f)
                    .size(box * 0.42f)
                    .clip(RoundedCornerShape(28))
                    .background(Color.Black.copy(alpha = 0.15f), CircleShape)
                    .padding(0.5.dp),
            )
        }
    }
}

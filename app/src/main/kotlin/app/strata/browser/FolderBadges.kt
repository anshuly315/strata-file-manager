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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.luminance
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.Icons
import androidx.compose.ui.graphics.vector.ImageVector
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

/** A colour and a symbol for a folder, by what it is for. */
class FolderType(val argb: Long, val icon: ImageVector) {
    val color: Color get() = Color(argb)
}

/**
 * Folders coloured by what they are for, as Windows, macOS and Ubuntu colour and stamp theirs:
 * Downloads green with an arrow, Pictures blue, Music orange, Videos purple and so on. Known by
 * name first; any other folder takes the colour of what it mostly holds.
 */
object FolderTypes {
    private val BLUE = 0xFF4F9DF5
    private val GREEN = 0xFF3DBE7A
    private val ORANGE = 0xFFF08A4B
    private val PURPLE = 0xFF9B7BE8
    private val SLATE = 0xFF6F8FD8
    private val RED = 0xFFE8695E
    private val TEAL = 0xFF2FB5A8
    private val BROWN = 0xFFB08A63

    private val byName: Map<String, FolderType> = buildMap {
        fun put(type: FolderType, vararg names: String) = names.forEach { put(it, type) }
        put(FolderType(GREEN, Icons.Filled.Download), "download", "downloads")
        put(FolderType(BLUE, Icons.Filled.Image), "pictures", "photos", "images", "wallpapers")
        put(FolderType(BLUE, Icons.Filled.PhotoCamera), "dcim", "camera")
        put(FolderType(BLUE, Icons.Filled.Screenshot), "screenshots", "screenshot")
        put(FolderType(ORANGE, Icons.Filled.MusicNote), "music", "audio", "songs", "podcasts", "audiobooks")
        put(FolderType(PURPLE, Icons.Filled.Movie), "movies", "videos", "video", "films")
        put(FolderType(SLATE, Icons.Filled.Description), "documents", "my documents", "docs")
        put(FolderType(RED, Icons.Filled.Mic), "recordings", "recorder", "sounds", "voice recorder")
        put(FolderType(TEAL, Icons.Filled.Notifications), "ringtones", "alarms", "notifications")
        put(FolderType(0xFF3DDC84, Icons.Filled.Android), "android")
        put(FolderType(BROWN, Icons.AutoMirrored.Filled.MenuBook), "books", "ebooks")
        put(FolderType(0xFF5C7CFA, Icons.Filled.Bluetooth), "bluetooth")
        put(FolderType(SLATE, Icons.Filled.Backup), "backup", "backups")
    }

    private fun byKind(kind: FileKind, set: IconSet): FolderType? = when (kind) {
        FileKind.IMAGE -> BLUE
        FileKind.VIDEO -> PURPLE
        FileKind.AUDIO -> ORANGE
        FileKind.DOCUMENT -> SLATE
        FileKind.APP -> 0xFF3DDC84
        FileKind.ARCHIVE -> BROWN
        else -> null
    }?.let { FolderType(it, kind.icon(set)) }

    /** The type of the folder [name] that mostly holds [mostly], or null for a plain folder. */
    fun of(name: String, mostly: FileKind?, set: IconSet): FolderType? =
        byName[name.lowercase()] ?: mostly?.let { byKind(it, set) }
}

/**
 * The marks for the folder: [symbol] on its front and the icon of the app it belongs to in its
 * corner, drawn over its icon of size [box] and colour [tint].
 */
@Composable
internal fun BoxScope.FolderMarks(facts: FolderFacts, box: Dp, tint: Color, symbol: ImageVector?) {
    if (box < 24.dp) return
    val context = LocalContext.current
    if (symbol != null) FolderStamp(symbol, box, tint)
    val pkg = facts.appPackage
    if (pkg != null) {
        val picture by produceState<ImageBitmap?>(null, pkg) { value = FolderBadges.icon(context, pkg) }
        picture?.let {
            // The app's own icon in the corner, kept inside the folder's square so it is never cut off.
            Image(
                it,
                contentDescription = null,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(box * 0.46f)
                    .shadow(2.dp, RoundedCornerShape(30), clip = false)
                    .clip(RoundedCornerShape(30)),
            )
        }
    }
}

/**
 * A large symbol pressed into a folder's front, as phone file managers mark their special folders:
 * white on a strong colour, a deeper shade of the folder on a pale one.
 */
@Composable
internal fun BoxScope.FolderStamp(symbol: ImageVector, box: Dp, tint: Color) {
    val light = tint.luminance() > 0.62f
    val ink = if (light) lerp(tint, Color.Black, 0.5f) else Color.White
    val size = box * 0.42f
    val drop = Modifier.offset(y = box * 0.075f)
    if (!light) {
        Icon(
            symbol, contentDescription = null, tint = Color.Black.copy(alpha = 0.18f),
            modifier = Modifier.align(Alignment.Center).then(drop).offset(y = box * 0.012f).size(size),
        )
    }
    Icon(symbol, contentDescription = null, tint = ink, modifier = Modifier.align(Alignment.Center).then(drop).size(size))
}

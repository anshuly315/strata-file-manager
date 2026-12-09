package app.strata.browser

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import app.strata.vfs.Paths
import app.strata.vfs.FileEntry
import java.io.File

/**
 * Opens a file in whichever installed app handles its type. Returns an error message, or null.
 * [asType] offers it as that kind of file instead, whatever its ending says.
 */
fun openWithOtherApp(context: Context, entry: FileEntry, asType: String? = null): String? {
    val mime = asType ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(entry.extension) ?: "*/*"
    return try {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", File(entry.path))
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(Intent.createChooser(intent, entry.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        null
    } catch (_: ActivityNotFoundException) {
        "No app can open ${entry.name}"
    } catch (e: Exception) {
        "Couldn't open ${entry.name}: ${e.message}"
    }
}

/** Hands files to another app to send or post. Returns an error message, or null. */
fun shareFiles(context: Context, entries: List<FileEntry>): String? {
    if (entries.isEmpty()) return "Nothing to share"
    return try {
        val uris = ArrayList(entries.map { FileProvider.getUriForFile(context, "${context.packageName}.files", File(it.path)) })
        val types = entries.map { MimeTypeMap.getSingleton().getMimeTypeFromExtension(it.extension) ?: "*/*" }.distinct()
        // One kind of file keeps its type; a mix shares its family ("image/*") or anything.
        val type = types.singleOrNull() ?: types.map { it.substringBefore('/') }.distinct().singleOrNull()?.let { "$it/*" } ?: "*/*"
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        }
        intent.type = type
        // The clip carries the read permission for every file, not just the first.
        intent.clipData = android.content.ClipData.newRawUri(null, uris[0]).apply {
            for (uri in uris.drop(1)) addItem(android.content.ClipData.Item(uri))
        }
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val title = if (entries.size == 1) entries[0].name else "${entries.size} files"
        context.startActivity(Intent.createChooser(intent, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        null
    } catch (_: ActivityNotFoundException) {
        "No app can share these"
    } catch (e: Exception) {
        "Couldn't share: ${e.message}"
    }
}

/** Puts [text] on the phone's clipboard. Returns what to tell the person. */
fun copyText(context: Context, label: String, text: String): String {
    val clipboard = context.getSystemService(android.content.ClipboardManager::class.java) ?: return "The clipboard isn't available"
    clipboard.setPrimaryClip(android.content.ClipData.newPlainText(label, text))
    val lines = text.count { it == '\n' } + 1
    return if (lines > 1) "$lines ${label.lowercase()}s copied" else "$label copied"
}

/** The extra a home-screen shortcut carries: the folder to open. */
const val EXTRA_FOLDER = "app.strata.folder"

/** Asks the launcher to put a shortcut to the folder at [path] on the home screen. Returns what to tell the person. */
fun pinFolder(context: Context, path: String): String {
    if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) return "This launcher doesn't take shortcuts"
    val name = Paths.name(path).ifEmpty { "Device" }
    return try {
        val intent = Intent(context, app.strata.MainActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .putExtra(EXTRA_FOLDER, path)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val shortcut = ShortcutInfoCompat.Builder(context, "folder:$path")
            .setShortLabel(name)
            .setLongLabel(name)
            .setIcon(IconCompat.createWithResource(context, app.strata.R.mipmap.ic_launcher))
            .setIntent(intent)
            .build()
        if (ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)) "Asked the launcher to add \"$name\"" else "The launcher refused the shortcut"
    } catch (e: Exception) {
        "Couldn't add the shortcut: ${e.message}"
    }
}

/** The text on the phone's clipboard, or null if it holds none. */
fun clipboardText(context: Context): String? = try {
    val clip = context.getSystemService(android.content.ClipboardManager::class.java)?.primaryClip
    if (clip == null || clip.itemCount == 0) null else clip.getItemAt(0).coerceToText(context)?.toString()
} catch (_: Exception) {
    null
}

/** Offers the picture at [path] to the apps that can set a wallpaper or a contact photo. Returns an error message, or null. */
fun setPictureAs(context: Context, path: String): String? = try {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", File(path))
    val intent = Intent(Intent.ACTION_ATTACH_DATA)
        .setDataAndType(uri, "image/*")
        .putExtra("mimeType", "image/*")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(intent, "Use picture as").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    null
} catch (_: ActivityNotFoundException) {
    "No app here can use a picture as wallpaper"
} catch (e: Exception) {
    "Couldn't hand the picture over: ${e.message}"
}

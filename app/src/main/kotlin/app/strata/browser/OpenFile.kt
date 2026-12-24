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
fun openWithOtherApp(context: Context, entry: FileEntry, asType: String? = null, choose: Boolean = false): String? {
    val mime = asType ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(entry.extension.lowercase()) ?: "*/*"
    return try {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", File(entry.path))
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // "Open as" picks a type for this once, so its choice isn't kept for the ending.
        OpenWith.open(context, intent, if (asType == null) entry.extension else "", entry.name, choose = choose || asType != null)
        null
    } catch (_: ActivityNotFoundException) {
        "No app can open ${entry.name}"
    } catch (e: Exception) {
        "Couldn't open ${entry.name}: ${e.message}"
    }
}

/**
 * Hands a file on the phone straight to the phone's own app for [mime], with no list of Strata's in
 * between. Android asks which app only when the owner has not chosen one yet.
 */
fun openInPhoneApp(context: Context, path: String, mime: String): String? = try {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", File(path))
    val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    // Strata opens this kind itself, so it is left out of the choice.
    val others = context.packageManager.queryIntentActivities(intent, 0).filter { it.activityInfo.packageName != context.packageName }
    when {
        others.isEmpty() -> "No other app here opens this kind of file"
        else -> {
            val chosen = context.packageManager.resolveActivity(intent, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo
            when {
                others.size == 1 -> intent.setClassName(others[0].activityInfo.packageName, others[0].activityInfo.name)
                chosen != null && chosen.packageName != context.packageName && chosen.packageName != "android" -> intent.setClassName(chosen.packageName, chosen.name)
            }
            context.startActivity(if (intent.component != null) intent else Intent.createChooser(intent, "Open with").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            null
        }
    }
} catch (_: ActivityNotFoundException) {
    "No other app here opens this kind of file"
} catch (e: Exception) {
    "Couldn't open it: ${e.message}"
}

/** Shows a place in the phone's maps app. */
fun showOnMap(context: Context, latitude: Double, longitude: Double, label: String): String? = try {
    val uri = android.net.Uri.parse("geo:$latitude,$longitude?q=$latitude,$longitude(${android.net.Uri.encode(label)})")
    context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    null
} catch (_: ActivityNotFoundException) {
    "No maps app is installed"
} catch (e: Exception) {
    "Couldn't open the map: ${e.message}"
}

/** The send intent for [entries], with read permission for every file. */
private fun sendIntent(context: Context, entries: List<FileEntry>): Intent {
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
        return intent
}

/** Hands files to another app to send or post. Returns an error message, or null. */
fun shareFiles(context: Context, entries: List<FileEntry>): String? {
    if (entries.isEmpty()) return "Nothing to share"
    return try {
        val intent = sendIntent(context, entries)
        val title = if (entries.size == 1) entries[0].name else "${entries.size} files"
        context.startActivity(Intent.createChooser(intent, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        null
    } catch (_: ActivityNotFoundException) {
        "No app can share these"
    } catch (e: Exception) {
        "Couldn't share: ${e.message}"
    }
}

/**
 * Sends files to phones and PCs nearby with the phone's own Quick Share (Google's, or Samsung's), so
 * nothing new has to be set up. Without either, the usual share sheet opens. Returns an error message, or null.
 */
fun sendNearby(context: Context, entries: List<FileEntry>): String? {
    if (entries.isEmpty()) return "Nothing to send"
    return try {
        val intent = sendIntent(context, entries)
        val pm = context.packageManager
        val targets = pm.queryIntentActivities(intent, 0).map { it.activityInfo }
        val quickShare = targets.firstOrNull { it.packageName == "com.google.android.gms" && "nearby.sharing" in it.name }
            ?: targets.firstOrNull { it.packageName == "com.samsung.android.app.sharelive" }
        if (quickShare != null) {
            intent.setClassName(quickShare.packageName, quickShare.name)
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            null
        } else {
            shareFiles(context, entries)
        }
    } catch (_: ActivityNotFoundException) {
        shareFiles(context, entries)
    } catch (e: Exception) {
        "Couldn't send: ${e.message}"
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

/** A file a widget asks to open; it only counts together with the widgets' own secret in [EXTRA_KEY]. */
const val EXTRA_FILE = "app.strata.file"
const val EXTRA_KEY = "app.strata.key"

/** Asks the launcher to put a shortcut to the folder at [path] on the home screen. Returns what to tell the person. */
fun pinFolder(context: Context, path: String): String {
    if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) return "This launcher doesn't take shortcuts"
    val name = Paths.name(path).ifEmpty { "Device" }
    return try {
        val intent = Intent(context, app.strata.StrataActivity::class.java)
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

/** Marks a drag Strata itself handed to other apps, so its own panes don't take it back. */
object OwnDrag

/** The activity a context belongs to, if any. */
tailrec fun Context.findActivity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Hands files being carried by a finger over to the system, so they can be let go in another app open beside
 * Strata, such as a chat or a mail in split screen. The finger must still be down. Returns an error message, or null.
 */
fun handToOtherApps(view: android.view.View, paths: List<String>): String? {
    val context = view.context
    if (paths.isEmpty()) return "Only files can go to other apps, not folders"
    return try {
        val uris = paths.map { FileProvider.getUriForFile(context, "${context.packageName}.files", File(it)) }
        val label = if (paths.size == 1) Paths.name(paths[0]) else "${paths.size} files"
        val clip = android.content.ClipData.newUri(context.contentResolver, label, uris[0])
        for (uri in uris.drop(1)) clip.addItem(android.content.ClipData.Item(uri))
        val flags = android.view.View.DRAG_FLAG_GLOBAL or android.view.View.DRAG_FLAG_GLOBAL_URI_READ
        if (view.startDragAndDrop(clip, LabelShadow(label, context.resources.displayMetrics.density), OwnDrag, flags)) {
            null
        } else {
            "Android didn't start the drag"
        }
    } catch (e: Exception) {
        "Couldn't hand the files over: ${e.message}"
    }
}

/** The small dark label that follows the finger while files are on their way to another app. */
private class LabelShadow(private val text: String, private val scale: Float) : android.view.View.DragShadowBuilder() {
    private val ink = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        textSize = 15f * scale
    }
    private val fill = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = 0xE6303030.toInt() }
    private val width = (ink.measureText(text).coerceAtMost(260f * scale) + 32f * scale).toInt()
    private val height = (40f * scale).toInt()

    override fun onProvideShadowMetrics(outShadowSize: android.graphics.Point, outShadowTouchPoint: android.graphics.Point) {
        outShadowSize.set(width, height)
        // Held by its lower edge, so the label sits just above the finger.
        outShadowTouchPoint.set(width / 2, height - 1)
    }

    override fun onDrawShadow(canvas: android.graphics.Canvas) {
        canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), height / 2f, height / 2f, fill)
        val shown = android.text.TextUtils.ellipsize(text, android.text.TextPaint(ink), 260f * scale, android.text.TextUtils.TruncateAt.MIDDLE).toString()
        canvas.drawText(shown, 16f * scale, height / 2f + ink.textSize / 3f, ink)
    }
}

const val ACTION_BIN = "app.strata.OPEN_BIN"

/** The menu shown when the app's icon is held: three places people go straight to. */
fun setIconMenu(context: Context) {
    fun entry(id: String, label: String, icon: Int, intent: android.content.Intent) = ShortcutInfoCompat.Builder(context, id)
        .setShortLabel(label).setIcon(androidx.core.graphics.drawable.IconCompat.createWithResource(context, icon))
        .setIntent(intent.setClass(context, app.strata.StrataActivity::class.java)).build()
    val downloads = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS).absolutePath
    runCatching {
        ShortcutManagerCompat.setDynamicShortcuts(context, listOf(
            entry("menu:downloads", "Downloads", app.strata.R.drawable.ic_menu_downloads, android.content.Intent(android.content.Intent.ACTION_VIEW).putExtra(EXTRA_FOLDER, downloads)),
            entry("menu:share", "Share this phone", app.strata.R.drawable.ic_menu_share, android.content.Intent(android.service.quicksettings.TileService.ACTION_QS_TILE_PREFERENCES)),
            entry("menu:bin", "Recycle bin", app.strata.R.drawable.ic_menu_bin, android.content.Intent(ACTION_BIN)),
        ))
    }
}

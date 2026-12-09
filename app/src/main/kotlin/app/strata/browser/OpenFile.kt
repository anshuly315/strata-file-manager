package app.strata.browser

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import app.strata.vfs.FileEntry
import java.io.File

/** Opens a file in whichever installed app handles its type. Returns an error message, or null. */
fun openWithOtherApp(context: Context, entry: FileEntry): String? {
    val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(entry.extension) ?: "*/*"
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

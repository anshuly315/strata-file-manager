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

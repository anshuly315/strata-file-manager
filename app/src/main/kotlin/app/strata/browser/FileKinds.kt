package app.strata.browser

import android.text.format.DateUtils
import android.text.format.Formatter
import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import app.strata.skin.SkinColors
import app.strata.vfs.FileEntry

enum class FileKind { FOLDER, IMAGE, VIDEO, AUDIO, DOCUMENT, ARCHIVE, APP, CODE, OTHER }

private val images = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "avif", "svg", "tiff", "raw", "dng")
private val videos = setOf("mp4", "mkv", "webm", "avi", "mov", "3gp", "m4v", "ts", "flv", "wmv")
private val audio = setOf("mp3", "flac", "ogg", "opus", "wav", "m4a", "aac", "wma", "mid", "amr")
private val documents = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp", "txt", "rtf", "epub", "md", "csv")
private val archives = setOf("zip", "7z", "rar", "tar", "gz", "bz2", "xz", "zst", "tgz", "iso", "jar")
private val apps = setOf("apk", "apks", "xapk", "apkm", "aab")
private val code = setOf(
    "kt", "kts", "java", "py", "js", "ts", "tsx", "jsx", "c", "h", "cpp", "hpp", "cs", "go", "rs", "rb", "php",
    "html", "css", "xml", "json", "yaml", "yml", "toml", "sh", "bat", "sql", "gradle", "lua", "dart", "swift",
)

fun FileEntry.kind(): FileKind = when {
    isDirectory -> FileKind.FOLDER
    extension in images -> FileKind.IMAGE
    extension in videos -> FileKind.VIDEO
    extension in audio -> FileKind.AUDIO
    extension in documents -> FileKind.DOCUMENT
    extension in archives -> FileKind.ARCHIVE
    extension in apps -> FileKind.APP
    extension in code -> FileKind.CODE
    else -> FileKind.OTHER
}

fun FileKind.icon(): ImageVector = when (this) {
    FileKind.FOLDER -> Icons.Filled.Folder
    FileKind.IMAGE -> Icons.Filled.Image
    FileKind.VIDEO -> Icons.Filled.Movie
    FileKind.AUDIO -> Icons.Filled.MusicNote
    FileKind.DOCUMENT -> Icons.Filled.Description
    FileKind.ARCHIVE -> Icons.Filled.FolderZip
    FileKind.APP -> Icons.Filled.Android
    FileKind.CODE -> Icons.Filled.Code
    FileKind.OTHER -> Icons.AutoMirrored.Filled.InsertDriveFile
}

fun FileKind.color(c: SkinColors): Color = when (this) {
    FileKind.FOLDER -> c.folder
    FileKind.IMAGE -> c.kindImage
    FileKind.VIDEO -> c.kindVideo
    FileKind.AUDIO -> c.kindAudio
    FileKind.DOCUMENT -> c.kindDocument
    FileKind.ARCHIVE -> c.kindArchive
    FileKind.APP -> c.kindApp
    FileKind.CODE -> c.kindCode
    FileKind.OTHER -> c.kindOther
}

fun FileEntry.details(context: Context): String {
    val date = DateUtils.formatDateTime(
        context, lastModified,
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_SHOW_YEAR,
    )
    return if (isDirectory) date else "${Formatter.formatShortFileSize(context, size)}  ·  $date"
}

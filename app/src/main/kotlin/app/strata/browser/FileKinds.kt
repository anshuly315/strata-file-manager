package app.strata.browser

import android.text.format.DateUtils
import android.text.format.Formatter
import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.sharp.InsertDriveFile
import androidx.compose.material.icons.automirrored.twotone.InsertDriveFile
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.sharp.Android
import androidx.compose.material.icons.sharp.Code
import androidx.compose.material.icons.sharp.Description
import androidx.compose.material.icons.sharp.Folder
import androidx.compose.material.icons.sharp.FolderZip
import androidx.compose.material.icons.sharp.Image
import androidx.compose.material.icons.sharp.Movie
import androidx.compose.material.icons.sharp.MusicNote
import androidx.compose.material.icons.twotone.Android
import androidx.compose.material.icons.twotone.Code
import androidx.compose.material.icons.twotone.Description
import androidx.compose.material.icons.twotone.Folder
import androidx.compose.material.icons.twotone.FolderZip
import androidx.compose.material.icons.twotone.Image
import androidx.compose.material.icons.twotone.Movie
import androidx.compose.material.icons.twotone.MusicNote
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import app.strata.skin.IconSet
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

/** The icon for a kind of file, in one of the five drawings of the Material icons. */
fun FileKind.icon(set: IconSet = IconSet.FILLED): ImageVector = when (set) {
    IconSet.FILLED -> when (this) {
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
    IconSet.OUTLINED -> when (this) {
        FileKind.FOLDER -> Icons.Outlined.Folder
        FileKind.IMAGE -> Icons.Outlined.Image
        FileKind.VIDEO -> Icons.Outlined.Movie
        FileKind.AUDIO -> Icons.Outlined.MusicNote
        FileKind.DOCUMENT -> Icons.Outlined.Description
        FileKind.ARCHIVE -> Icons.Outlined.FolderZip
        FileKind.APP -> Icons.Outlined.Android
        FileKind.CODE -> Icons.Outlined.Code
        FileKind.OTHER -> Icons.AutoMirrored.Outlined.InsertDriveFile
    }
    IconSet.ROUNDED -> when (this) {
        FileKind.FOLDER -> Icons.Rounded.Folder
        FileKind.IMAGE -> Icons.Rounded.Image
        FileKind.VIDEO -> Icons.Rounded.Movie
        FileKind.AUDIO -> Icons.Rounded.MusicNote
        FileKind.DOCUMENT -> Icons.Rounded.Description
        FileKind.ARCHIVE -> Icons.Rounded.FolderZip
        FileKind.APP -> Icons.Rounded.Android
        FileKind.CODE -> Icons.Rounded.Code
        FileKind.OTHER -> Icons.AutoMirrored.Rounded.InsertDriveFile
    }
    IconSet.SHARP -> when (this) {
        FileKind.FOLDER -> Icons.Sharp.Folder
        FileKind.IMAGE -> Icons.Sharp.Image
        FileKind.VIDEO -> Icons.Sharp.Movie
        FileKind.AUDIO -> Icons.Sharp.MusicNote
        FileKind.DOCUMENT -> Icons.Sharp.Description
        FileKind.ARCHIVE -> Icons.Sharp.FolderZip
        FileKind.APP -> Icons.Sharp.Android
        FileKind.CODE -> Icons.Sharp.Code
        FileKind.OTHER -> Icons.AutoMirrored.Sharp.InsertDriveFile
    }
    IconSet.TWO_TONE -> when (this) {
        FileKind.FOLDER -> Icons.TwoTone.Folder
        FileKind.IMAGE -> Icons.TwoTone.Image
        FileKind.VIDEO -> Icons.TwoTone.Movie
        FileKind.AUDIO -> Icons.TwoTone.MusicNote
        FileKind.DOCUMENT -> Icons.TwoTone.Description
        FileKind.ARCHIVE -> Icons.TwoTone.FolderZip
        FileKind.APP -> Icons.TwoTone.Android
        FileKind.CODE -> Icons.TwoTone.Code
        FileKind.OTHER -> Icons.AutoMirrored.TwoTone.InsertDriveFile
    }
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

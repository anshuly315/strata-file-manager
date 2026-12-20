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
import app.strata.vfs.FileTypes

enum class FileKind { FOLDER, IMAGE, VIDEO, AUDIO, DOCUMENT, ARCHIVE, APP, CODE, OTHER }

fun FileEntry.kind(): FileKind = when {
    isDirectory -> FileKind.FOLDER
    extension in FileTypes.images -> FileKind.IMAGE
    extension in FileTypes.videos -> FileKind.VIDEO
    extension in FileTypes.audio -> FileKind.AUDIO
    extension in FileTypes.documents -> FileKind.DOCUMENT
    extension in FileTypes.archives -> FileKind.ARCHIVE
    extension in FileTypes.apps -> FileKind.APP
    extension in FileTypes.code -> FileKind.CODE
    else -> FileKind.OTHER
}

/** The icon for a kind of file, in one of the five drawings of the Material icons. */
fun FileKind.icon(set: IconSet = IconSet.FILLED): ImageVector = when (set) {
    // Where a pack's picture can't be used (such as a badge on Home), it stands in with a Material symbol.
    IconSet.MAC, IconSet.MATERIAL_COLOR, IconSet.CUSTOM -> icon(IconSet.ROUNDED)
    IconSet.WINDOWS, IconSet.ELEVEN_FLAT, IconSet.WINDOWS_11 -> icon(IconSet.OUTLINED)
    IconSet.UBUNTU, IconSet.PAPIRUS -> icon(IconSet.FILLED)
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

/**
 * How many things a folder on this phone holds, counted when its row first shows and kept, so scrolling back
 * costs nothing. Null for places that can't be listed directly (archives, network, other apps' folders).
 */
object FolderCounts {
    private val known = java.util.concurrent.ConcurrentHashMap<String, Int>()

    fun cached(path: String, modified: Long): Int? = known["$path|$modified"]

    fun count(path: String, modified: Long): Int? {
        val key = "$path|$modified"
        known[key]?.let { return it }
        val n = runCatching { java.io.File(path).list()?.size }.getOrNull() ?: return null
        if (known.size > 4000) known.clear()
        known[key] = n
        return n
    }
}

/** A folder's line: what it holds, then the day it last changed (the time adds nothing here). */
fun folderDetails(context: Context, items: Int?, lastModified: Long): String {
    val held = when (items) {
        null -> null
        0 -> "Empty"
        1 -> "1 item"
        else -> "$items items"
    }
    val day = if (lastModified > 0) app.strata.settings.AppSettings.date(context, lastModified, withTime = false) else null
    return listOfNotNull(held, day).joinToString("  \u00b7  ").ifEmpty { "Folder" }
}

fun FileEntry.details(context: Context): String {
    // Items inside archives don't always carry a date.
    if (lastModified <= 0) return if (isDirectory) "Folder" else app.strata.settings.Sizes.short(context, size)
    // Written as chosen in Settings: automatic, numeric or ISO.
    val date = app.strata.settings.AppSettings.date(context, lastModified)
    return if (isDirectory) date else "${app.strata.settings.Sizes.short(context, size)}  ·  $date"
}

/*
 * The colour a few common types are known by, as in Samsung's My Files and in office apps: PDFs
 * red, Word blue, Excel green, PowerPoint orange, e-books purple. Other types keep their kind's colour.
 */
fun extensionColor(extension: String): androidx.compose.ui.graphics.Color? = when (extension) {
    "pdf" -> androidx.compose.ui.graphics.Color(0xFFE5534B)
    "doc", "docx", "odt", "rtf" -> androidx.compose.ui.graphics.Color(0xFF3F7EE8)
    "xls", "xlsx", "ods", "csv" -> androidx.compose.ui.graphics.Color(0xFF2FA866)
    "ppt", "pptx", "odp", "key" -> androidx.compose.ui.graphics.Color(0xFFE8833A)
    "epub", "mobi", "azw", "azw3", "fb2", "djvu" -> androidx.compose.ui.graphics.Color(0xFF9B6BDF)
    "txt", "md", "log", "yaml", "yml", "json", "xml", "ini" -> androidx.compose.ui.graphics.Color(0xFF8A9BAE)
    "apk", "xapk", "apks", "apkm" -> androidx.compose.ui.graphics.Color(0xFF3DDC84)
    "zip", "rar", "7z", "tar", "gz", "xz", "bz2", "zst", "tzst", "lz4", "deb", "cpio", "iso" -> androidx.compose.ui.graphics.Color(0xFFE0A93B)
    else -> null
}

/** The type written on a file's icon: its extension, if it is short enough to read at a glance. */
fun FileEntry.typeLabel(): String? =
    extension.takeIf { it.isNotEmpty() && it.length <= 4 && it.all(Char::isLetterOrDigit) }?.uppercase()

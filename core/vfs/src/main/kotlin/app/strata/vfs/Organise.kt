package app.strata.vfs

import java.util.Calendar

/** How "Organise" sorts a folder's loose files into subfolders. */
enum class OrganiseBy(val label: String, val about: String) {
    TYPE("By type", "Images, Videos, Audio, Documents, Archives, Apps, Other"),
    MONTH("By month", "One folder a month, such as 2026-12"),
    YEAR("By year", "One folder a year, such as 2026"),
    LETTER("By first letter", "A, B, C … and 0-9"),
}

object Organise {
    /** The subfolder [entry] belongs in. Folders are never moved, so this is only asked for files. */
    fun folderFor(entry: FileEntry, by: OrganiseBy, zone: java.util.TimeZone = java.util.TimeZone.getDefault()): String = when (by) {
        OrganiseBy.TYPE -> when (FileTypes.category(entry.extension.lowercase())) {
            Category.IMAGES -> "Images"
            Category.VIDEOS -> "Videos"
            Category.AUDIO -> "Audio"
            Category.DOCUMENTS -> "Documents"
            Category.ARCHIVES -> "Archives"
            Category.APPS -> "Apps"
            null -> "Other"
        }
        OrganiseBy.MONTH, OrganiseBy.YEAR -> {
            if (entry.lastModified <= 0) {
                "Undated"
            } else {
                val c = Calendar.getInstance(zone).apply { timeInMillis = entry.lastModified }
                if (by == OrganiseBy.YEAR) "%04d".format(c.get(Calendar.YEAR)) else "%04d-%02d".format(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1)
            }
        }
        OrganiseBy.LETTER -> entry.name.trimStart('.').firstOrNull()?.let { if (it.isLetter()) it.uppercaseChar().toString() else if (it.isDigit()) "0-9" else "Other" } ?: "Other"
    }

    /** The files of [entries] grouped by the subfolder each would go to, folder names in order. */
    fun plan(entries: List<FileEntry>, by: OrganiseBy, zone: java.util.TimeZone = java.util.TimeZone.getDefault()): Map<String, List<FileEntry>> =
        entries.filter { !it.isDirectory }.groupBy { folderFor(it, by, zone) }.toSortedMap()
}

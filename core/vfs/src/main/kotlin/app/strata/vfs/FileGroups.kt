package app.strata.vfs

/** A smaller kind inside a category, such as PDFs among documents, with how many files it has. */
data class TypeGroup(val label: String, val count: Int)

/**
 * The kinds inside a category, for narrowing a long list: PDF, Word, Sheets… among documents, and the
 * formats (ZIP, RAR, MP3, PNG…) elsewhere. Only the commonest formats get a name; the rest are "Other".
 */
object TypeGroups {
    const val OTHER = "Other"
    private const val MOST = 7

    private val documents = linkedMapOf(
        "PDF" to setOf("pdf"),
        "Word" to setOf("doc", "docx", "odt", "rtf", "pages"),
        "Sheets" to setOf("xls", "xlsx", "ods", "csv", "tsv", "numbers"),
        "Slides" to setOf("ppt", "pptx", "odp", "key"),
        "Text" to setOf("txt", "md", "markdown", "log", "nfo"),
        "E-books" to setOf("epub", "mobi", "azw", "azw3", "fb2", "djvu", "cbz", "cbr"),
    )

    /** The group [file] falls in within [category]. */
    fun of(category: Category, file: FileEntry): String {
        val ext = file.extension.lowercase()
        if (category == Category.DOCUMENTS) return documents.entries.firstOrNull { ext in it.value }?.key ?: OTHER
        return when (ext) {
            "" -> OTHER
            "jpeg" -> "JPG"
            "tgz", "gz" -> "GZ"
            "htm" -> "HTML"
            else -> ext.uppercase()
        }
    }

    /** The groups of [files], commonest first, with the formats beyond the first few gathered as "Other". */
    fun groups(category: Category, files: List<FileEntry>): List<TypeGroup> {
        val counts = files.groupingBy { of(category, it) }.eachCount()
        val named = counts.filterKeys { it != OTHER }.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        val kept = named.take(MOST)
        val rest = (counts[OTHER] ?: 0) + named.drop(MOST).sumOf { it.value }
        return kept.map { TypeGroup(it.key, it.value) } + if (rest > 0) listOf(TypeGroup(OTHER, rest)) else emptyList()
    }

    /** The files of [files] in group [label] of [groups]. "Other" is everything in no named group. */
    fun filter(category: Category, files: List<FileEntry>, groups: List<TypeGroup>, label: String): List<FileEntry> {
        val named = groups.map { it.label }.filter { it != OTHER }.toSet()
        return if (label == OTHER) files.filter { of(category, it) !in named } else files.filter { of(category, it) == label }
    }
}

/** A place an app keeps what it receives or makes: its name, its package (for its icon) and the folder. */
data class AppSource(val label: String, val packageName: String?, val path: String)

/** Where chat, camera and sharing apps keep their media, so Home can lead straight there. */
object AppSources {
    private class Known(val label: String, val packageName: String?, vararg val folders: String)

    private val known = listOf(
        Known("Camera", null, "DCIM/Camera"),
        Known("Screenshots", null, "Pictures/Screenshots", "DCIM/Screenshots"),
        Known("Screen recordings", null, "Movies/ScreenRecords", "DCIM/ScreenRecorder", "Movies/Screen recordings", "DCIM/Screen recordings"),
        Known("WhatsApp", "com.whatsapp", "Android/media/com.whatsapp/WhatsApp/Media", "WhatsApp/Media"),
        Known("WhatsApp Business", "com.whatsapp.w4b", "Android/media/com.whatsapp.w4b/WhatsApp Business/Media", "WhatsApp Business/Media"),
        Known("Telegram", "org.telegram.messenger", "Android/media/org.telegram.messenger/Telegram", "Telegram", "Pictures/Telegram"),
        Known("Instagram", "com.instagram.android", "Pictures/Instagram", "Movies/Instagram", "DCIM/Instagram"),
        Known("Snapchat", "com.snapchat.android", "Pictures/Snapchat", "DCIM/Snapchat", "Snapchat"),
        Known("Facebook", "com.facebook.katana", "Pictures/Facebook", "DCIM/Facebook"),
        Known("Messenger", "com.facebook.orca", "Pictures/Messenger"),
        Known("X", "com.twitter.android", "Pictures/Twitter", "Pictures/X"),
        Known("Signal", "org.thoughtcrime.securesms", "Pictures/Signal", "Signal"),
        Known("Discord", "com.discord", "Pictures/Discord", "Download/Discord"),
        Known("Reddit", "com.reddit.frontpage", "Pictures/Reddit"),
        Known("Pinterest", "com.pinterest", "Pictures/Pinterest"),
        Known("Bluetooth", null, "Download/Bluetooth", "Bluetooth", "bluetooth"),
    )

    /** The app a folder belongs to, when it is inside that app's own space ("Android/media/<package>/…"). */
    fun packageIn(path: String): String? {
        val parts = Paths.normalize(path).split('/')
        val at = parts.indexOf("Android")
        if (at < 0 || parts.getOrNull(at + 1) !in setOf("media", "data", "obb")) return null
        return parts.getOrNull(at + 2)?.takeIf { '.' in it }
    }

    /** [items] in rows of at most [most], as even as can be, so no row is left with a lone item and a gap. */
    fun <T> evenRows(items: List<T>, most: Int): List<List<T>> {
        if (items.isEmpty()) return emptyList()
        val rows = (items.size + most - 1) / most
        val base = items.size / rows
        val extra = items.size % rows
        var at = 0
        return List(rows) { row ->
            val n = base + if (row < extra) 1 else 0
            items.subList(at, at + n).also { at += n }
        }
    }

    /** The sources that have a folder under [storage], each with the first of its folders that [exists]. */
    fun find(storage: String, exists: (String) -> Boolean): List<AppSource> = known.mapNotNull { k ->
        k.folders.map { Paths.join(storage, it) }.firstOrNull(exists)?.let { AppSource(k.label, k.packageName, it) }
    }
}

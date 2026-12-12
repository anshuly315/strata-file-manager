package app.strata.vfs

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** What a search typed in everyday words asks for, e.g. "big videos from last week in Download". */
data class PlainWords(
    /** Words left over, which the name must hold (all of them, case ignored). */
    val words: List<String> = emptyList(),
    /** Only files with one of these endings; null means any. */
    val extensions: Set<String>? = null,
    val foldersOnly: Boolean = false,
    val minSize: Long? = null,
    val maxSize: Long? = null,
    val modifiedAfter: Long? = null,
    val modifiedBefore: Long? = null,
    /** A folder named in the words ("in Download"): results must be inside a folder with this name. */
    val folder: String? = null,
    /** What was understood, in short words for the screen, e.g. ["Videos", "100 MB or more", "Last week"]. */
    val labels: List<String> = emptyList(),
) {
    /** True when something besides plain name words was understood. */
    val understood: Boolean get() = labels.isNotEmpty()

    fun toQuery(includeHidden: Boolean): SearchQuery = SearchQuery(
        words = words,
        extensions = extensions,
        foldersOnly = foldersOnly,
        foldersToo = extensions == null,
        minSize = minSize,
        maxSize = maxSize,
        modifiedAfter = modifiedAfter,
        modifiedBefore = modifiedBefore,
        inFolderNamed = folder,
        includeHidden = includeHidden,
    )
}

/**
 * Reads searches written the way people speak: kinds of file, sizes, times and folders. It is a set of plain rules,
 * not a language model, and works without the internet. The idea of a search like this comes from RippleFiles
 * (github.com/GokulSB/RippleFiles-FileManager, MIT licence); the rules here are Strata's own.
 */
object PlainSearch {
    private const val KB = 1024L
    private const val MB = 1024L * 1024
    private const val GB = 1024L * 1024 * 1024
    private const val DAY = 86_400_000L

    private val kinds: List<Pair<Set<String>, Pair<String, Set<String>>>> = listOf(
        setOf("photo", "photos", "picture", "pictures", "pic", "pics", "image", "images", "screenshot", "screenshots", "selfies") to ("Pictures" to FileTypes.images),
        setOf("video", "videos", "movie", "movies", "clip", "clips", "film", "films", "recording", "recordings") to ("Videos" to FileTypes.videos),
        setOf("music", "song", "songs", "audio", "track", "tracks", "podcast", "podcasts", "voice") to ("Music and audio" to FileTypes.audio),
        setOf("pdf", "pdfs") to ("PDFs" to setOf("pdf")),
        setOf("spreadsheet", "spreadsheets", "excel", "sheets") to ("Spreadsheets" to setOf("xls", "xlsx", "ods", "csv")),
        setOf("presentation", "presentations", "slides", "powerpoint") to ("Presentations" to setOf("ppt", "pptx", "odp")),
        setOf("word") to ("Word documents" to setOf("doc", "docx", "odt", "rtf")),
        setOf("document", "documents", "doc", "docs") to ("Documents" to FileTypes.documents),
        setOf("ebook", "ebooks", "book", "books") to ("Books" to setOf("epub", "mobi", "azw3", "fb2", "pdf")),
        setOf("archive", "archives", "zip", "zips", "compressed", "backup", "backups") to ("Archives" to FileTypes.archives),
        setOf("apk", "apks", "app", "apps", "installer", "installers", "package", "packages") to ("App packages" to FileTypes.apps),
        setOf("text", "notes", "txt") to ("Text files" to setOf("txt", "md", "log")),
        setOf("code", "script", "scripts", "source") to ("Code" to FileTypes.code),
        setOf("font", "fonts") to ("Fonts" to setOf("ttf", "otf", "woff", "woff2")),
        setOf("subtitle", "subtitles", "srt") to ("Subtitles" to setOf("srt", "ass", "ssa", "vtt", "sub")),
    )

    /** Words that only glue a sentence together. */
    private val filler = setOf(
        "find", "show", "search", "look", "looking", "get", "list", "give", "me", "my", "all", "every", "any", "the", "a", "an",
        "file", "files", "item", "items", "stuff", "things", "that", "which", "are", "is", "were", "was", "with", "from", "of",
        "for", "please", "i", "have", "got", "made", "taken", "saved", "downloaded", "added", "changed", "modified", "created",
        "and", "or", "to", "on", "at", "ago", "type", "kind", "only",
    )

    private val months = listOf("january", "february", "march", "april", "may", "june", "july", "august", "september", "october", "november", "december")

    /** Folder names people say, and the name the folder usually has on Android. */
    private val folders = mapOf(
        "download" to "Download", "downloads" to "Download", "camera" to "Camera", "dcim" to "DCIM",
        "screenshots" to "Screenshots", "whatsapp" to "WhatsApp", "telegram" to "Telegram", "documents" to "Documents",
        "pictures" to "Pictures", "music" to "Music", "movies" to "Movies", "podcasts" to "Podcasts", "recordings" to "Recordings",
        "bluetooth" to "Bluetooth", "android" to "Android",
    )

    /** Understands [text], or gives null when it is empty. [now] and [zone] fix what "today" means. */
    fun parse(text: String, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): PlainWords? {
        val tokens = Regex("[\\p{L}\\p{N}._*?-]+").findAll(text.lowercase()).map { it.value }.toMutableList()
        if (tokens.isEmpty()) return null
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        fun startOf(d: LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()

        val used = BooleanArray(tokens.size)
        val labels = mutableListOf<String>()
        var extensions: MutableSet<String>? = null
        var foldersOnly = false
        var minSize: Long? = null
        var maxSize: Long? = null
        var after: Long? = null
        var before: Long? = null
        var folder: String? = null
        val kindLabels = mutableListOf<String>()

        fun at(i: Int) = tokens.getOrNull(i)
        fun take(vararg idx: Int) = idx.forEach { if (it in tokens.indices) used[it] = true }

        /** A size like "100 mb", "1.5gb" or "500k" starting at [i]: bytes, and how many words it took. */
        fun sizeAt(i: Int): Pair<Long, Int>? {
            val t = at(i) ?: return null
            val joined = Regex("^(\\d+(?:[.,]\\d+)?)(kb|k|mb|m|gb|g|b|bytes)?$").find(t) ?: return null
            val number = joined.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
            var unit = joined.groupValues[2]
            var width = 1
            if (unit.isEmpty()) {
                val next = at(i + 1)
                if (next != null && next in setOf("kb", "k", "mb", "m", "megabytes", "gb", "g", "gigabytes", "kilobytes", "b", "bytes")) {
                    unit = next
                    width = 2
                } else {
                    return null
                }
            }
            val factor = when (unit) {
                "kb", "k", "kilobytes" -> KB
                "mb", "m", "megabytes" -> MB
                "gb", "g", "gigabytes" -> GB
                else -> 1L
            }
            return (number * factor).toLong() to width
        }

        fun sizeLabel(bytes: Long): String = when {
            bytes >= GB && bytes % GB == 0L -> "${bytes / GB} GB"
            bytes >= MB && bytes % MB == 0L -> "${bytes / MB} MB"
            bytes >= MB -> "%.1f MB".format(bytes.toDouble() / MB)
            bytes >= KB -> "${bytes / KB} KB"
            else -> "$bytes bytes"
        }

        /** "3 days", "2 weeks", "6 months", "a year" starting at [i]: milliseconds back, words taken. */
        fun spanAt(i: Int): Pair<Long, Int>? {
            val n = at(i)?.let { if (it == "a" || it == "one") 1 else it.toIntOrNull() } ?: return null
            val unit = at(i + 1) ?: return null
            val days = when (unit.removeSuffix("s")) {
                "day" -> 1L
                "week" -> 7L
                "month" -> 30L
                "year" -> 365L
                else -> return null
            }
            return n * days * DAY to 2
        }

        var i = 0
        while (i < tokens.size) {
            val t = tokens[i]
            val next = at(i + 1)
            when {
                // Sizes compared: "over 100 mb", "bigger than 1gb", "under 500 kb".
                t in setOf("over", "above", "bigger", "larger", "more", "greater", "at") || (t == "least" && i > 0) -> {
                    var j = i + 1
                    if (at(j) in setOf("than", "least")) j++
                    val size = sizeAt(j)
                    if (size != null && t != "least") {
                        minSize = size.first
                        labels += "${sizeLabel(size.first)} or more"
                        for (k in i until j + size.second) used[k] = true
                        i = j + size.second
                        continue
                    }
                }
                t in setOf("under", "below", "smaller", "less", "lighter", "within") -> {
                    var j = i + 1
                    if (at(j) == "than") j++
                    val size = sizeAt(j)
                    if (size != null) {
                        maxSize = size.first
                        labels += "${sizeLabel(size.first)} or less"
                        for (k in i until j + size.second) used[k] = true
                        i = j + size.second
                        continue
                    }
                }
            }
            when {
                t in setOf("big", "large", "bigger", "larger", "heavy") && minSize == null -> { minSize = 100 * MB; labels += "100 MB or more"; take(i) }
                t in setOf("huge", "biggest", "largest", "massive", "giant") && minSize == null -> { minSize = GB; labels += "1 GB or more"; take(i) }
                t in setOf("small", "tiny", "little", "smallest") && maxSize == null -> { maxSize = MB; labels += "1 MB or less"; take(i) }
                t == "empty" -> { maxSize = 0; labels += "Empty"; take(i) }
                t == "today" -> { after = startOf(today); labels += "Today"; take(i) }
                t == "yesterday" -> { after = startOf(today.minusDays(1)); before = startOf(today); labels += "Yesterday"; take(i) }
                (t == "this" || t == "last" || t == "past") && next in setOf("week", "month", "year") -> {
                    val thisOne = t == "this"
                    val (from, to) = when (next) {
                        "week" -> today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).let { if (thisOne) it to null else it.minusWeeks(1) to it }
                        "month" -> today.withDayOfMonth(1).let { if (thisOne) it to null else it.minusMonths(1) to it }
                        else -> today.withDayOfYear(1).let { if (thisOne) it to null else it.minusYears(1) to it }
                    }
                    if (t == "past") {
                        // "past week" counts back from now rather than by the calendar.
                        val back = when (next) { "week" -> 7L; "month" -> 30L; else -> 365L }
                        after = now - back * DAY
                        labels += "Past $next"
                    } else {
                        after = startOf(from)
                        before = to?.let { startOf(it) }
                        labels += (if (thisOne) "This " else "Last ") + next
                    }
                    take(i, i + 1)
                    i += 2
                    continue
                }
                (t == "last" || t == "past") && spanAt(i + 1) != null -> {
                    val (span, width) = spanAt(i + 1)!!
                    after = now - span
                    labels += "Last ${at(i + 1)} ${at(i + 2)}"
                    for (k in i..i + width) used[k] = true
                    i += width + 1
                    continue
                }
                t in setOf("older", "before") && (next == "than" && spanAt(i + 2) != null) -> {
                    val (span, width) = spanAt(i + 2)!!
                    before = now - span
                    labels += "Older than ${at(i + 2)} ${at(i + 3)}"
                    for (k in i..i + 1 + width) used[k] = true
                    i += width + 2
                    continue
                }
                spanAt(i) != null && at(i + 2) == "ago" -> {
                    // "3 days ago": that day.
                    val (span, _) = spanAt(i)!!
                    val day = Instant.ofEpochMilli(now - span).atZone(zone).toLocalDate()
                    after = startOf(day)
                    before = startOf(day.plusDays(1))
                    labels += "${at(i)} ${at(i + 1)} ago"
                    take(i, i + 1, i + 2)
                    i += 3
                    continue
                }
                t in setOf("recent", "new", "newest", "latest", "recently") -> { after = now - 7 * DAY; labels += "Last 7 days"; take(i) }
                t == "old" || t == "oldest" -> { before = now - 365 * DAY; labels += "Older than a year"; take(i) }
                t in setOf("before", "after", "since", "in", "during", "from") && next?.matches(Regex("(19|20)\\d\\d")) == true -> {
                    val year = next.toInt()
                    when (t) {
                        "before" -> { before = startOf(LocalDate.of(year, 1, 1)); labels += "Before $year" }
                        "after" -> { after = startOf(LocalDate.of(year + 1, 1, 1)); labels += "After $year" }
                        "since" -> { after = startOf(LocalDate.of(year, 1, 1)); labels += "Since $year" }
                        else -> { after = startOf(LocalDate.of(year, 1, 1)); before = startOf(LocalDate.of(year + 1, 1, 1)); labels += "In $year" }
                    }
                    take(i, i + 1)
                    i += 2
                    continue
                }
                t in months -> {
                    val month = months.indexOf(t) + 1
                    val yearWord = next?.takeIf { it.matches(Regex("(19|20)\\d\\d")) }
                    var start = LocalDate.of(yearWord?.toInt() ?: today.year, month, 1)
                    if (yearWord == null && start.isAfter(today)) start = start.minusYears(1)
                    after = startOf(start)
                    before = startOf(start.plusMonths(1))
                    labels += t.replaceFirstChar { it.uppercase() } + " " + start.year
                    take(i)
                    if (yearWord != null) take(i + 1)
                    if (i > 0 && at(i - 1) in setOf("in", "from", "during")) take(i - 1)
                }
                t.matches(Regex("(19|20)\\d\\d")) && i > 0 && !used[i] && at(i - 1) in setOf("from", "of") -> {
                    val year = t.toInt()
                    after = startOf(LocalDate.of(year, 1, 1))
                    before = startOf(LocalDate.of(year + 1, 1, 1))
                    labels += "In $year"
                    take(i - 1, i)
                }
                // A folder: "in Download", "in the WhatsApp folder", "in folder Trips".
                t == "in" || t == "inside" -> {
                    var j = i + 1
                    if (at(j) == "the" || at(j) == "my") j++
                    if (at(j) == "folder") j++
                    val name = at(j)
                    if (name != null && (name in folders || at(j + 1) == "folder" || at(i + 1) == "folder")) {
                        folder = folders[name] ?: name
                        labels += "In $folder"
                        for (k in i..j) used[k] = true
                        if (at(j + 1) == "folder") take(j + 1)
                        i = j + 1
                        continue
                    }
                }
                t == "folder" || t == "folders" || t == "directories" -> {
                    if (!used[i]) { foldersOnly = true; labels += "Folders"; take(i) }
                }
                t == "named" || t == "called" || t == "containing" || t == "name" -> take(i)
                t.startsWith(".") && t.length in 2..6 && t.drop(1).all { it.isLetterOrDigit() } -> {
                    (extensions ?: mutableSetOf<String>().also { extensions = it }) += t.drop(1)
                    kindLabels += t.uppercase()
                    take(i)
                }
                else -> {
                    val kind = kinds.firstOrNull { t in it.first }
                    // "word" alone is a word to find, unless it says "word documents" or "word files".
                    val isKind = kind != null && (t != "word" || next in setOf("document", "documents", "doc", "docs", "file", "files"))
                    if (isKind) {
                        (extensions ?: mutableSetOf<String>().also { extensions = it }) += kind!!.second.second
                        if (kind.second.first !in kindLabels) kindLabels += kind.second.first
                        take(i)
                    } else if (t.length in 2..5 && next in setOf("file", "files") && t.all { it.isLetterOrDigit() } && t !in filler) {
                        // "mp4 files", "heic files".
                        (extensions ?: mutableSetOf<String>().also { extensions = it }) += t
                        kindLabels += t.uppercase()
                        take(i)
                    }
                }
            }
            i++
        }
        // A name word that names a folder stays a name word unless "in" was said, so "camera" alone still finds "camera.jpg".
        val words = tokens.filterIndexed { idx, w -> !used[idx] && w !in filler }
        return PlainWords(
            words = words,
            extensions = extensions,
            foldersOnly = foldersOnly,
            minSize = minSize,
            maxSize = maxSize,
            modifiedAfter = after,
            modifiedBefore = before,
            folder = folder,
            labels = kindLabels + labels,
        )
    }
}

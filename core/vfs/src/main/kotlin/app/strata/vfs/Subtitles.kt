package app.strata.vfs

/** One line of subtitles: shown from [startMs] until [endMs]. */
data class Cue(val startMs: Long, val endMs: Long, val text: String)

/** Subtitle files beside a video: SubRip (.srt), WebVTT (.vtt) and the dialogue of SubStation (.ass, .ssa). */
object Subtitles {
    val endings = setOf("srt", "vtt", "ass", "ssa")

    /** Reads subtitles out of [text], choosing the format by [ending]. Lines it can't read are skipped. */
    fun parse(text: String, ending: String): List<Cue> {
        val clean = text.removePrefix("﻿").replace("\r\n", "\n").replace('\r', '\n')
        val cues = when (ending.lowercase()) {
            "ass", "ssa" -> parseAss(clean)
            else -> parseBlocks(clean)
        }
        return cues.filter { it.text.isNotBlank() && it.endMs > it.startMs }.sortedBy { it.startMs }
    }

    /** The text to show at [positionMs], or null. Several cues at once are shown one under the other. */
    fun at(cues: List<Cue>, positionMs: Long): String? {
        if (cues.isEmpty()) return null
        // The first cue that ends after now; overlapping ones near it are gathered.
        var lo = 0
        var hi = cues.size
        while (lo < hi) {
            val mid = (lo + hi) / 2
            if (cues[mid].startMs <= positionMs) lo = mid + 1 else hi = mid
        }
        val showing = mutableListOf<String>()
        var i = lo - 1
        // Cues are sorted by start; a long one may still be on while later ones started.
        while (i >= 0 && lo - i <= 8) {
            val c = cues[i]
            if (positionMs < c.endMs) showing.add(0, c.text)
            i--
        }
        return showing.takeIf { it.isNotEmpty() }?.joinToString("\n")
    }

    /**
     * The subtitle files that go with [videoName] among [names] in the same folder: "Film.srt", "Film.en.srt",
     * "Film.English.vtt"... The plain match comes first.
     */
    fun matching(videoName: String, names: List<String>): List<String> {
        val stem = videoName.substringBeforeLast('.', videoName).lowercase()
        return names.filter { n ->
            val ext = n.substringAfterLast('.', "").lowercase()
            if (ext !in endings) return@filter false
            val base = n.substringBeforeLast('.').lowercase()
            base == stem || base.startsWith("$stem.") || base.startsWith("${stem}_") || base.startsWith("$stem ")
        }.sortedBy { n -> if (n.substringBeforeLast('.').equals(stem, ignoreCase = true)) 0 else 1 }
    }

    private val timeLine = Regex("""((?:\d+:)?\d{1,2}:\d{2}[,.]\d{1,3})\s*-->\s*((?:\d+:)?\d{1,2}:\d{2}[,.]\d{1,3})""")

    /** SubRip and WebVTT: blocks split by blank lines, each with a "start --> end" line and text under it. */
    private fun parseBlocks(text: String): List<Cue> {
        val out = mutableListOf<Cue>()
        for (block in text.split(Regex("\n\\s*\n"))) {
            val lines = block.split('\n')
            val at = lines.indexOfFirst { timeLine.containsMatchIn(it) }
            if (at < 0) continue
            val m = timeLine.find(lines[at]) ?: continue
            val start = clock(m.groupValues[1]) ?: continue
            val end = clock(m.groupValues[2]) ?: continue
            val body = lines.drop(at + 1).joinToString("\n") { stripTags(it) }.trim()
            out += Cue(start, end, body)
        }
        return out
    }

    /** SubStation: "Dialogue:" lines in the [Events] part, with the fields their "Format:" line names. */
    private fun parseAss(text: String): List<Cue> {
        var format = listOf("layer", "start", "end", "style", "name", "marginl", "marginr", "marginv", "effect", "text")
        val out = mutableListOf<Cue>()
        var inEvents = false
        for (raw in text.split('\n')) {
            val line = raw.trim()
            if (line.startsWith("[")) {
                inEvents = line.equals("[Events]", ignoreCase = true)
                continue
            }
            if (!inEvents) continue
            if (line.startsWith("Format:", ignoreCase = true)) {
                format = line.substringAfter(':').split(',').map { it.trim().lowercase() }
                continue
            }
            if (!line.startsWith("Dialogue:", ignoreCase = true)) continue
            val fields = line.substringAfter(':').split(',', limit = format.size).map { it.trim() }
            if (fields.size < format.size) continue
            val start = clock(fields[format.indexOf("start")]) ?: continue
            val end = clock(fields[format.indexOf("end")]) ?: continue
            val body = fields[format.indexOf("text")]
                .replace(Regex("""\{[^}]*\}"""), "")
                .replace("\\N", "\n").replace("\\n", "\n").replace("\\h", " ")
                .trim()
            out += Cue(start, end, body)
        }
        return out
    }

    private fun stripTags(line: String): String =
        line.replace(Regex("<[^>]+>"), "").replace(Regex("""\{\\[^}]*\}"""), "")
            .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ")

    /** "01:02:03,456", "02:03.4" or "0:02:03.45" in milliseconds. */
    internal fun clock(text: String): Long? {
        val parts = text.trim().replace(',', '.').split(':')
        if (parts.size !in 2..3) return null
        val h = if (parts.size == 3) parts[0].toLongOrNull() ?: return null else 0L
        val m = parts[parts.size - 2].toLongOrNull() ?: return null
        val secParts = parts.last().split('.')
        val s = secParts[0].toLongOrNull() ?: return null
        val frac = secParts.getOrNull(1)?.let { f -> (f + "00").take(3).toLongOrNull() } ?: 0L
        return ((h * 60 + m) * 60 + s) * 1000 + frac
    }
}

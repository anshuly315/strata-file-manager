package app.strata.skin

/**
 * One MiXplorer theme file, as far as grouping needs it: its file name without ".mit", its title,
 * whether its page is light, a fingerprint of its folder picture and one of its colours.
 */
data class MitTheme(
    val stem: String,
    val title: String,
    val isLight: Boolean,
    val folderPicture: String,
    val colours: String,
)

/** A colour choice of a theme, with its light file, its dark file, or both. */
data class MitVariant(val label: String, val light: MitTheme?, val dark: MitTheme?)

/** A theme and its colour choices. One choice means an ordinary skin. */
data class MitFamily(val name: String, val variants: List<MitVariant>)

/**
 * Sorts MiXplorer theme files into themes. Theme authors ship one theme as several files: a light and a
 * dark file ("Mix White" and "Mix Black"), or one file per colour ("dracula-pink", "dracula-purple",
 * "MZi Blue v2"…), and sometimes the same colours twice with different button outlines. Files are grouped
 * by their name with colour and light/dark words taken out; a light group and a dark group that draw the
 * same folder picture are one theme too ("Windows Fluent Design" and "Windows Explorer Fluent Black").
 * Files with the same colours count once.
 */
object MixFamilies {
    private val colourWords = setOf(
        "pink", "purple", "blue", "green", "indigo", "red", "yellow", "orange", "holo", "berry", "grape",
        "lemon", "lemonade", "crush", "sprite", "code", "cyan", "teal", "amber", "grey", "gray", "brown",
        "lime", "violet", "gold", "silver", "aqua", "mint", "rose", "magenta", "navy",
    )
    private val modeWords = setOf("light", "dark", "white", "black", "day", "night")
    // "NoOuline" (sic) splits into "no" and "ouline".
    private val noise = setOf("theme", "no", "ouline", "noouline", "nooutline", "nooutlines", "outline", "outlines", "mit")
    private val outlineWords = setOf("ouline", "noouline", "nooutline", "nooutlines")
    private val version = Regex("""^v?\d+(\.\d+)*$""")

    /** Words of a name: split at spaces, dashes, dots and where a small letter meets a capital. */
    internal fun words(text: String): List<String> =
        text.split(Regex("""[\s_\-.()]+""")).filter { it.isNotEmpty() }
            .flatMap { it.split(Regex("""(?<=[a-z])(?=[A-Z])""")) }
            .map { it.lowercase() }.filter { it.isNotEmpty() }
            .map { if (it == "pitch") "pitched" else it }

    private fun isColour(word: String) = word in colourWords

    /** The name with colour, light/dark, version and outline words taken out. */
    internal fun key(stem: String): String {
        val all = words(stem)
        val kept = all.filter { !isColour(it) && it !in modeWords && it !in noise && !version.matches(it) }
        return (kept.ifEmpty { all }).joinToString(" ")
    }

    /** The colour named in a file name ("Holo Blue"), or "Original" when it names none. */
    internal fun colourOf(stem: String): String {
        val parts = stem.split(Regex("""[\s_\-.]+""")).filter { part ->
            val w = words(part)
            w.isNotEmpty() && w.all(::isColour)
        }
        return parts.joinToString(" ") { part ->
            part.replace(Regex("""(?<=[a-z])(?=[A-Z])"""), " ").split(' ').joinToString(" ") { w ->
                w.lowercase().replaceFirstChar(Char::uppercaseChar)
            }
        }.ifEmpty { "Original" }
    }

    /** A family's name for people: the commonest title once colours, "Theme" and versions are taken out. */
    private fun nameOf(members: List<MitTheme>, paired: Boolean): String {
        // Light files first, so a pair takes the light file's title when the counts tie.
        val names = members.sortedBy { !it.isLight }.map { m ->
            val source = m.title.ifBlank { m.stem }
            source.split(Regex("""[\s_\-]+""")).filter { part ->
                val w = words(part)
                w.isNotEmpty() && !w.all(::isColour) && w.none { it in noise } && !version.matches(part.lowercase()) &&
                    !(paired && w.all { it in modeWords })
            }.joinToString(" ").ifBlank { source }
        }
        val counts = names.groupingBy { it }.eachCount()
        val best = counts.values.max()
        val tied = names.distinct().filter { counts[it] == best }
        // A pair takes its light file's title. Otherwise the fullest name that holds the commonest one, so
        // "Pitched Black" beats the "Black" that the fruit-named files leave behind.
        if (paired) return tied.first()
        val common = tied.maxBy { it.length }
        val commonWords = words(common).toSet()
        return names.distinct().filter { words(it).toSet().containsAll(commonWords) }.maxBy { it.length }
    }

    fun group(files: List<MitTheme>): List<MitFamily> {
        // The same colours under two names (outline or no outline) count once; the plainer name stays.
        val unique = files.sortedBy { f -> words(f.stem).any { it in outlineWords } }.distinctBy { it.colours }
        val groups = LinkedHashMap<String, MutableList<MitTheme>>()
        // Within a colour the regular file comes before its no-outline copy.
        val order = compareBy<MitTheme>({ f -> words(f.stem).any { it in outlineWords } }, { it.stem.lowercase() })
        for (f in unique.sortedWith(order)) groups.getOrPut(key(f.stem)) { ArrayList() }.add(f)

        // A group that is all light and one that is all dark, drawing the same folder, are one theme.
        val keys = groups.keys.toMutableList()
        for (a in keys) {
            val ga = groups[a] ?: continue
            if (!ga.all { it.isLight }) continue
            val match = groups.entries.firstOrNull { (b, gb) ->
                b != a && gb.none { it.isLight } && gb.any { d -> ga.any { it.folderPicture == d.folderPicture } }
            } ?: continue
            ga.addAll(match.value)
            groups.remove(match.key)
        }

        return groups.values.map { members ->
            val byColour = LinkedHashMap<String, MutableList<MitTheme>>()
            for (m in members) byColour.getOrPut(colourOf(m.stem)) { ArrayList() }.add(m)
            val variants = byColour.map { (label, ms) ->
                MitVariant(label, ms.firstOrNull { it.isLight }, ms.firstOrNull { !it.isLight })
            }
            val paired = variants.any { it.light != null && it.dark != null }
            MitFamily(nameOf(members, paired), variants)
        }
    }
}

package app.strata.vfs

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class LetterCase(val label: String) {
    KEEP("As it is"), LOWER("lower case"), UPPER("UPPER CASE"), TITLE("Title Case"), SENTENCE("Sentence case")
}

/** The order the counter {n} counts in. */
enum class RenameOrder(val label: String) { SHOWN("As shown"), NAME("Name"), DATE("Date"), SIZE("Size") }

/**
 * How a group of files gets its new names, in this order: characters are cut from the old name,
 * the [template] is filled in, text is inserted, find and replace runs, the letter case changes and
 * spaces are tidied. The extension is left alone unless the template uses {ext} or [newExtension] is set.
 *
 * Placeholders: {name} old name without extension, {n} counter, {ext} extension, {parent} the folder
 * it is in, {date} and {time} when it last changed, {date:yyyyMMdd} in any pattern, {size}; and from
 * [facts]: {taken} (or {taken:pattern}) when a photo or video was taken, {camera}, {artist}, {album},
 * {title}, {track}, {year}, {width}, {height}, and an APK's {app} name, {package} and {version}.
 */
data class RenameRule(
    val template: String = "{name}",
    val find: String = "",
    val replace: String = "",
    val regex: Boolean = false,
    /** Find tells capitals from small letters. */
    val matchCase: Boolean = false,
    val case: LetterCase = LetterCase.KEEP,
    val start: Int = 1,
    /** How much the counter goes up by each time. */
    val step: Int = 1,
    /** Least number of digits in the counter; shorter numbers get leading zeros. */
    val digits: Int = 1,
    /** Characters cut from the start and the end of the old name (without its extension). */
    val removeFirst: Int = 0,
    val removeLast: Int = 0,
    /** Text put into the new name at [insertAt]: 0 is the start, negative counts from the end (-1 is after the last letter). */
    val insertText: String = "",
    val insertAt: Int = 0,
    /** Null keeps each extension; empty takes it off; anything else replaces it. */
    val newExtension: String? = null,
    /** Runs of spaces become one, and spaces at the ends go. */
    val tidySpaces: Boolean = false,
    val order: RenameOrder = RenameOrder.SHOWN,
)

data class RenameStep(val entry: FileEntry, val newName: String) {
    val changes: Boolean get() = newName != entry.name
}

class RenamePlan(val steps: List<RenameStep>, /** What stops the rename, or null. */ val problem: String?) {
    val changed: Int get() = steps.count { it.changes }
}

object BatchRename {
    /** Works out the new names for [entries] in the given order. [siblings] are all names in the folder. */
    /** Facts a rename can use that need the file opened, such as a photo's date: "taken" (epoch millis), "artist"… */
    fun interface Facts { fun of(entry: FileEntry): Map<String, String> }

    /** The placeholders that need [Facts]. */
    val FACT_TOKENS = listOf("taken", "artist", "album", "title", "track", "year", "width", "height", "camera", "app", "package", "version")

    /** True when [rule] uses anything [Facts] must supply, so the files need reading first. */
    fun needsFacts(rule: RenameRule): Boolean = FACT_TOKENS.any { "{$it" in rule.template }

    /** [entries] in the order the counter goes: newest last for DATE, smallest first for SIZE. */
    fun ordered(entries: List<FileEntry>, order: RenameOrder): List<FileEntry> = when (order) {
        RenameOrder.SHOWN -> entries
        RenameOrder.NAME -> entries.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
        RenameOrder.DATE -> entries.sortedBy { it.lastModified }
        RenameOrder.SIZE -> entries.sortedBy { it.size }
    }

    private val TOKEN = Regex("""\{(\w+)(?::([^\}]*))?\}""")

    private fun shortSize(bytes: Long): String {
        if (bytes < 1024) return "${bytes}B"
        val units = listOf("KB", "MB", "GB", "TB")
        var v = bytes / 1024.0
        var i = 0
        while (v >= 1024 && i < units.lastIndex) { v /= 1024; i++ }
        return if (v >= 10) "${v.toLong()}${units[i]}" else String.format(Locale.US, "%.1f%s", v, units[i])
    }

    fun plan(entries: List<FileEntry>, rule: RenameRule, siblings: Collection<String> = emptyList(), facts: Facts? = null): RenamePlan =
        plan(entries, listOf(rule), siblings, facts)

    /**
     * Several [rules] one after another, as ReFile chains them: each works on the names the one before it made,
     * so "take out the brackets", then "number them", then "capital letters" is one rename. Only the names at the
     * end are checked for clashes; dates, sizes and tags stay the file's own at every step.
     */
    fun plan(entries: List<FileEntry>, rules: List<RenameRule>, siblings: Collection<String> = emptyList(), facts: Facts? = null): RenamePlan {
        var now = entries
        var first: List<FileEntry>? = null
        val original = entries.associateBy { it.path }
        for (rule in rules) {
            val (steps, wrong) = work(now, rule, facts)
            if (wrong != null) return RenamePlan(entries.map { RenameStep(it, it.name) }, wrong)
            now = steps.map { it.entry.copy(name = it.newName) }
            if (first == null) first = now
        }
        // Shown in the order the first step counts in.
        val names = now.associate { it.path to it.name }
        val steps = (first ?: entries).map { RenameStep(original.getValue(it.path), names.getValue(it.path)) }
        return RenamePlan(steps, problem(steps, siblings))
    }

    /** The names one [rule] gives, or what is wrong with the rule itself. */
    private fun work(entries: List<FileEntry>, rule: RenameRule, facts: Facts?): Pair<List<RenameStep>, String?> {
        @Suppress("NAME_SHADOWING") val entries = ordered(entries, rule.order)
        val pattern = if (rule.regex && rule.find.isNotEmpty()) {
            try {
                if (rule.matchCase) Regex(rule.find) else Regex(rule.find, RegexOption.IGNORE_CASE)
            } catch (_: Exception) {
                return Pair(emptyList(), "The search pattern isn't a valid regular expression")
            }
        } else {
            null
        }
        val formats = HashMap<String, SimpleDateFormat?>()
        fun format(pattern: String, millis: Long): String {
            val f = formats.getOrPut(pattern) { runCatching { SimpleDateFormat(pattern, Locale.US) }.getOrNull() } ?: return ""
            return f.format(Date(millis))
        }
        val steps = entries.mapIndexed { index, entry ->
            val dot = if (entry.isDirectory) -1 else entry.name.lastIndexOf('.')
            var base = if (dot > 0) entry.name.substring(0, dot) else entry.name
            val ext = if (dot > 0) entry.name.substring(dot + 1) else ""
            // Cut from the old name first, so {name} is what is left.
            val cutFront = rule.removeFirst.coerceIn(0, base.length)
            base = base.substring(cutFront)
            base = base.substring(0, (base.length - rule.removeLast.coerceAtLeast(0)).coerceAtLeast(0))
            val counter = (rule.start + index * rule.step).let { n ->
                if (n < 0) "-" + (-n).toString().padStart(rule.digits.coerceIn(1, 9), '0') else n.toString().padStart(rule.digits.coerceIn(1, 9), '0')
            }
            val usesExt = "{ext}" in rule.template
            val known = if (facts != null && needsFacts(rule)) runCatching { facts.of(entry) }.getOrDefault(emptyMap()) else emptyMap()
            val parent = entry.path.trimEnd('/').substringBeforeLast('/', "").substringAfterLast('/')
            var name = TOKEN.replace(rule.template) { m ->
                val key = m.groupValues[1]
                val pattern = m.groups[2]?.value
                when (key) {
                    "name" -> base
                    "n" -> counter
                    "ext" -> ext
                    "parent" -> parent
                    "size" -> shortSize(entry.size)
                    "date" -> format(pattern ?: "yyyy-MM-dd", entry.lastModified)
                    "time" -> format(pattern ?: "HH.mm.ss", entry.lastModified)
                    "taken" -> known["taken"]?.toLongOrNull()?.let { format(pattern ?: "yyyy-MM-dd", it) }.orEmpty()
                    in FACT_TOKENS -> known[key].orEmpty().replace('/', '-')
                    else -> m.value
                }
            }
            if (rule.insertText.isNotEmpty()) {
                val at = if (rule.insertAt >= 0) rule.insertAt.coerceAtMost(name.length) else (name.length + 1 + rule.insertAt).coerceIn(0, name.length)
                name = name.substring(0, at) + rule.insertText + name.substring(at)
            }
            name = when {
                rule.find.isEmpty() -> name
                pattern != null -> try {
                    pattern.replace(name, rule.replace)
                } catch (_: Exception) {
                    return Pair(emptyList(), "The replacement text refers to a group the pattern doesn't have")
                }
                else -> name.replace(rule.find, rule.replace, ignoreCase = !rule.matchCase)
            }
            name = when (rule.case) {
                LetterCase.KEEP -> name
                LetterCase.LOWER -> name.lowercase()
                LetterCase.UPPER -> name.uppercase()
                LetterCase.TITLE -> name.split(' ').joinToString(" ") { word ->
                    word.lowercase().replaceFirstChar { it.titlecase() }
                }
                LetterCase.SENTENCE -> name.lowercase().replaceFirstChar { it.titlecase() }
            }
            if (rule.tidySpaces) name = name.replace(Regex(" {2,}"), " ")
            name = name.trim()
            val newExt = when {
                entry.isDirectory -> ""
                rule.newExtension != null -> rule.newExtension.trim().trimStart('.')
                usesExt -> ""
                else -> ext
            }
            RenameStep(entry, if (newExt.isEmpty()) name else "$name.$newExt")
        }
        return Pair(steps, null)
    }

    private fun problem(steps: List<RenameStep>, siblings: Collection<String>): String? {
        for (step in steps) {
            val n = step.newName
            when {
                n.isBlank() || n.startsWith(".") && n.trim('.').isEmpty() -> return "${step.entry.name} would get an empty name"
                '/' in n || '\u0000' in n -> return "A name can't contain /"
                n.length > 255 -> return "${step.entry.name} would get a name that is too long"
            }
        }
        val seen = HashSet<String>()
        for (step in steps) {
            if (!seen.add(step.newName.lowercase())) return "Two items would both be called ${step.newName}. Add {n} to tell them apart."
        }
        val moving = steps.map { it.entry.name.lowercase() }.toSet()
        val others = siblings.map { it.lowercase() }.filter { it !in moving }.toSet()
        steps.firstOrNull { it.changes && it.newName.lowercase() in others }?.let {
            return "${it.newName} already exists in this folder"
        }
        return null
    }

    /**
     * New names typed as text, one line for each item in the order given. A line left as it was
     * leaves that item alone. The plan carries a problem when the lines don't match the items.
     */
    fun fromLines(entries: List<FileEntry>, text: String, siblings: Collection<String> = emptyList()): RenamePlan {
        val lines = text.split('\n').map { it.trimEnd('\r') }.let { all -> if (all.lastOrNull()?.isEmpty() == true) all.dropLast(1) else all }
        if (lines.size != entries.size) {
            val steps = entries.mapIndexed { i, entry -> RenameStep(entry, lines.getOrNull(i)?.trim()?.takeIf { it.isNotEmpty() } ?: entry.name) }
            return RenamePlan(steps, "There are ${lines.size} lines for ${entries.size} items. Give one line for each item.")
        }
        val steps = entries.mapIndexed { i, entry -> RenameStep(entry, lines[i].trim()) }
        return RenamePlan(steps, problem(steps, siblings))
    }

    /**
     * Carries out a plan. Names that are swapped or shifted within the group pass through a
     * temporary name first, so no item overwrites another. Returns how many were renamed.
     */
    suspend fun apply(fs: FileSystem, plan: RenamePlan): Int {
        if (plan.problem != null) throw FileSystemException(plan.problem)
        val changing = plan.steps.filter { it.changes }
        val current = changing.map { it.entry.name.lowercase() }.toSet()
        val stamp = System.nanoTime().toString(36)
        // Where each item is now and what it was called before, to take the steps back if one is refused.
        val made = ArrayList<Pair<String, String>>()
        suspend fun name(path: String, old: String, new: String): String {
            val now = fs.rename(path, new).path
            made += now to old
            return now
        }
        var done = 0
        try {
            // Anything whose new name is still held by another item in the group steps aside first.
            val (blocked, free) = changing.withIndex().partition { it.value.newName.lowercase() in current }
            val parked = blocked.map { (i, step) -> Triple(step, name(step.entry.path, step.entry.name, ".strata-rename-$stamp-$i"), ".strata-rename-$stamp-$i") }
            for ((_, step) in free) { name(step.entry.path, step.entry.name, step.newName); done++ }
            for ((step, path, hidden) in parked) { name(path, hidden, step.newName); done++ }
        } catch (e: Exception) {
            // Back to the old names, last one first, so that nothing is left half renamed or under a hidden name.
            var stuck = 0
            withContext(NonCancellable) {
                for ((path, old) in made.asReversed()) if (runCatching { fs.rename(path, old) }.isFailure) stuck++
            }
            if (e is kotlinx.coroutines.CancellationException) throw e
            val reason = e.message ?: "A name was refused"
            throw FileSystemException(if (stuck == 0) "$reason. Nothing was renamed." else "$reason. $stuck of the names could not be put back; they may start with \".strata-rename\".", e)
        }
        return done
    }
}

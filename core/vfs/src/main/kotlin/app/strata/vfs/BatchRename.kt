package app.strata.vfs

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class LetterCase(val label: String) { KEEP("As it is"), LOWER("lower case"), UPPER("UPPER CASE"), TITLE("Title Case") }

/**
 * How a group of files gets its new names. The [template] is filled in first, then the
 * find and replace runs, then the letter case changes. The extension is left alone unless
 * the template uses {ext}.
 */
data class RenameRule(
    /** {name} = old name without extension, {n} = counter, {date} = last changed, {ext} = extension. */
    val template: String = "{name}",
    val find: String = "",
    val replace: String = "",
    val regex: Boolean = false,
    val case: LetterCase = LetterCase.KEEP,
    val start: Int = 1,
    /** Least number of digits in the counter; shorter numbers get leading zeros. */
    val digits: Int = 1,
)

data class RenameStep(val entry: FileEntry, val newName: String) {
    val changes: Boolean get() = newName != entry.name
}

class RenamePlan(val steps: List<RenameStep>, /** What stops the rename, or null. */ val problem: String?) {
    val changed: Int get() = steps.count { it.changes }
}

object BatchRename {
    /** Works out the new names for [entries] in the given order. [siblings] are all names in the folder. */
    fun plan(entries: List<FileEntry>, rule: RenameRule, siblings: Collection<String> = emptyList()): RenamePlan {
        val pattern = if (rule.regex && rule.find.isNotEmpty()) {
            try {
                Regex(rule.find)
            } catch (_: Exception) {
                return RenamePlan(entries.map { RenameStep(it, it.name) }, "The search pattern isn't a valid regular expression")
            }
        } else {
            null
        }
        val dates = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val steps = entries.mapIndexed { index, entry ->
            val dot = if (entry.isDirectory) -1 else entry.name.lastIndexOf('.')
            val base = if (dot > 0) entry.name.substring(0, dot) else entry.name
            val ext = if (dot > 0) entry.name.substring(dot + 1) else ""
            val counter = (rule.start + index).toString().padStart(rule.digits.coerceIn(1, 9), '0')
            val usesExt = "{ext}" in rule.template
            var name = rule.template
                .replace("{name}", base)
                .replace("{n}", counter)
                .replace("{date}", dates.format(Date(entry.lastModified)))
                .replace("{ext}", ext)
            name = when {
                rule.find.isEmpty() -> name
                pattern != null -> try {
                    pattern.replace(name, rule.replace)
                } catch (_: Exception) {
                    return RenamePlan(entries.map { RenameStep(it, it.name) }, "The replacement text refers to a group the pattern doesn't have")
                }
                else -> name.replace(rule.find, rule.replace, ignoreCase = false)
            }
            name = when (rule.case) {
                LetterCase.KEEP -> name
                LetterCase.LOWER -> name.lowercase()
                LetterCase.UPPER -> name.uppercase()
                LetterCase.TITLE -> name.split(' ').joinToString(" ") { word ->
                    word.lowercase().replaceFirstChar { it.titlecase() }
                }
            }
            name = name.trim()
            RenameStep(entry, if (usesExt || ext.isEmpty()) name else "$name.$ext")
        }
        return RenamePlan(steps, problem(steps, siblings))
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
     * Carries out a plan. Names that are swapped or shifted within the group pass through a
     * temporary name first, so no item overwrites another. Returns how many were renamed.
     */
    suspend fun apply(fs: FileSystem, plan: RenamePlan): Int {
        if (plan.problem != null) throw FileSystemException(plan.problem)
        val changing = plan.steps.filter { it.changes }
        val current = changing.map { it.entry.name.lowercase() }.toSet()
        val stamp = System.nanoTime().toString(36)
        // Anything whose new name is still held by another item in the group steps aside first.
        val (blocked, free) = changing.withIndex().partition { it.value.newName.lowercase() in current }
        val parked = blocked.map { (i, step) -> step to fs.rename(step.entry.path, ".strata-rename-$stamp-$i").path }
        var done = 0
        for ((_, step) in free) {
            fs.rename(step.entry.path, step.newName)
            done++
        }
        for ((step, path) in parked) {
            fs.rename(path, step.newName)
            done++
        }
        return done
    }
}

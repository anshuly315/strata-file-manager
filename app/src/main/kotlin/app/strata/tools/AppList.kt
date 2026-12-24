package app.strata.tools

/** An app on a saved list. */
internal data class ListedApp(val label: String, val packageName: String, val version: String)

/** The list of installed apps as a text file people can read too: name, package and version, with tabs between. */
internal object AppList {
    private const val HEAD = "# Strata app list"
    private val PACKAGE = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+")

    fun write(apps: List<ListedApp>): String = buildString {
        append(HEAD).append('\n')
        for (a in apps) append(tidy(a.label)).append('\t').append(a.packageName).append('\t').append(tidy(a.version)).append('\n')
    }

    /** The apps in [text], or null if it isn't such a list. Lines that make no sense are left out. */
    fun read(text: String): List<ListedApp>? {
        val lines = text.removePrefix("\uFEFF").lines()
        if (lines.firstOrNull()?.trim() != HEAD) return null
        return lines.drop(1).mapNotNull { line ->
            val parts = line.split('\t')
            if (parts.size < 2 || !PACKAGE.matches(parts[1].trim())) null else ListedApp(parts[0].ifBlank { parts[1].trim() }, parts[1].trim(), parts.getOrElse(2) { "" }.trim())
        }.distinctBy { it.packageName }
    }

    private fun tidy(text: String) = text.map { if (it.isISOControl()) ' ' else it }.joinToString("").trim()
}

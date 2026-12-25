package app.strata.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.ui.graphics.vector.ImageVector

/** The nine parts of Settings. Each is a row on the first page and a page of its own. */
enum class SettingsGroup(val label: String, val icon: ImageVector) {
    LOOK("Look", Icons.Filled.Palette),
    LISTS("File lists", Icons.AutoMirrored.Outlined.ViewList),
    AROUND("Getting around", Icons.Filled.TouchApp),
    SEARCH_AND_BIN("Search and recycle bin", Icons.Filled.Delete),
    TRANSFERS("Transfers and tasks", Icons.Filled.SwapVert),
    SECURITY("Security", Icons.Filled.Lock),
    FEATURES("Features", Icons.Filled.Apps),
    BACKUP("Backup", Icons.Filled.Backup),
    ABOUT("Updates and about", Icons.Filled.Info),
    ;

    companion object {
        /** The cards of the first page. */
        val cards = listOf(listOf(LOOK, LISTS, AROUND), listOf(SEARCH_AND_BIN, TRANSFERS, SECURITY), listOf(FEATURES, BACKUP, ABOUT))
    }
}

/**
 * Every setting, with the page that holds it. The rows take their titles from here and so does the search, so what is
 * found is always what is there. [words] are other names people look for.
 */
enum class Setting(val group: SettingsGroup, val title: String, val words: String = "") {
    DARK(SettingsGroup.LOOK, "Light and dark", "night day theme mode black clock"),
    SKINS(SettingsGroup.LOOK, "Skins", "theme colours colors glass icons fonts wallpaper motion animation"),
    APP_ICON(SettingsGroup.LOOK, "App icon", "launcher home screen"),
    CUSTOMISE(SettingsGroup.LOOK, "Toolbars and panels", "customise customize title bar shortcuts round button bottom swipes side panel menu"),

    EXTENSIONS(SettingsGroup.LISTS, "Show file extensions", "names type ending"),
    LINES(SettingsGroup.LISTS, "Lines for a name", "long names wrap"),
    DATE(SettingsGroup.LISTS, "Date format", "time clock pattern day month"),
    THIS_YEAR(SettingsGroup.LISTS, "Leave out this year", "date"),
    SIZES(SettingsGroup.LISTS, "Sizes in 1024s", "units kb mb gb windows count"),
    MARKS(SettingsGroup.LISTS, "Marks on folders", "badges app"),
    FOLDER_TYPES(SettingsGroup.LISTS, "Folders coloured by type", "colors colours"),
    PICTURES(SettingsGroup.LISTS, "Pictures of files", "thumbnails previews quality"),

    START(SettingsGroup.AROUND, "Open at your folders", "start home launch last"),
    BACK(SettingsGroup.AROUND, "Back goes to the last folder", "history up button"),
    EXIT(SettingsGroup.AROUND, "Press Back twice to leave", "exit close quit"),
    RECENTS(SettingsGroup.AROUND, "Keep out of recent apps", "hide overview privacy"),
    BY_ICON(SettingsGroup.AROUND, "Select by the icon", "tap selection"),
    VISITED(SettingsGroup.AROUND, "Mark visited folders", "opened names"),
    PULL(SettingsGroup.AROUND, "Pull down for hidden files", "show dot files refresh"),
    GESTURES(SettingsGroup.AROUND, "Gestures and touch", "vibration haptics swipes drag pinch"),

    INDEX(SettingsGroup.SEARCH_AND_BIN, "Search index", "find faster list"),
    BIN_DAYS(SettingsGroup.SEARCH_AND_BIN, "Keep deleted files for", "recycle bin trash days empty undelete"),
    BIN_SIZE(SettingsGroup.SEARCH_AND_BIN, "Most the bin may hold", "recycle trash limit size gb"),

    AT_ONCE(SettingsGroup.TRANSFERS, "Transfers at once", "copy move parallel queue"),
    TASKS(SettingsGroup.TRANSFERS, "Scheduled tasks", "sync automatic tasker macrodroid repeat backup copy"),
    ARRIVALS(SettingsGroup.TRANSFERS, "Tell me about new files", "notification downloads alert"),

    LOCK(SettingsGroup.SECURITY, "App lock", "fingerprint pin password face"),
    LOCK_AGAIN(SettingsGroup.SECURITY, "Lock again", "delay time after"),
    PEOPLE_KEYS(SettingsGroup.SECURITY, "Keys for sharing files", "encrypt age person lock for"),
    SIGNING_KEYS(SettingsGroup.SECURITY, "Signing keys", "apk keystore certificate"),
    PICKER(SettingsGroup.SECURITY, "Servers in Android's file picker", "other apps documents cloud provider"),

    EXPERIENCE(SettingsGroup.FEATURES, "Experience", "simple power user advanced mode"),
    FEATURES(SettingsGroup.FEATURES, "Features", "switch off hide tools viewers"),

    WEEKLY(SettingsGroup.BACKUP, "Weekly copy", "automatic backup"),
    SAVE(SettingsGroup.BACKUP, "Save settings to a file…", "export backup"),
    RESTORE(SettingsGroup.BACKUP, "Restore from a file…", "import backup"),

    UPDATE(SettingsGroup.ABOUT, "Look for updates", "new version install"),
    DAILY(SettingsGroup.ABOUT, "Look by itself", "update automatic daily"),
    LICENCES(SettingsGroup.ABOUT, "Open-source licences", "licenses libraries version"),
}

/** One answer of the settings search. [spot] is the row to point at on its page. */
class FoundSetting(val title: String, val group: SettingsGroup, val spot: String)

object SettingsFinder {
    private val gap = Regex("[^\\p{L}\\p{N}]+")
    private fun wordsOf(text: String) = text.lowercase().split(gap).filter { it.isNotEmpty() }

    /**
     * Settings that have every word of [typed], or a word that starts with it, in their title, page or other names
     * ("pin" finds the PIN and pinching, not "shopping"). What
     * matches by its title comes first, what only shares a page last.
     */
    fun find(typed: String): List<FoundSetting> {
        val asked = wordsOf(typed)
        if (asked.isEmpty()) return emptyList()
        fun has(text: String) = wordsOf(text).let { words -> asked.all { a -> words.any { it.startsWith(a) } } }
        val all = Setting.entries.map { FoundSetting(it.title, it.group, it.name) to it.words } +
            Feature.entries.map { FoundSetting(it.label, SettingsGroup.FEATURES, it.name) to "${it.note} feature" }
        // By title, then by another name, then by nothing more than the page they are on.
        fun rank(one: FoundSetting, others: String) = when {
            has(one.title) -> 0
            has("${one.title} $others") -> 1
            has("${one.title} ${one.group.label} $others") -> 2
            else -> null
        }
        return all.mapNotNull { (one, others) -> rank(one, others)?.let { one to it } }.sortedBy { it.second }.map { it.first }
    }
}

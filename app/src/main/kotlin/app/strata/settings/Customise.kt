package app.strata.settings

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** What the round button in the corner of a folder does, or that there is none. */
enum class FabChoice(val label: String, val note: String) {
    NEW_FOLDER("New folder", "Makes a folder here; hold it for a new file"),
    NEW_FILE("New file", "Makes an empty file here"),
    PASTE_TEXT("File from clipboard", "Saves the copied text as a file here"),
    NONE("No button", "Keeps the corner clear"),
}

/** Extra shortcuts that can sit in a folder's title bar beside Search and Sort. */
enum class TitleIcon(val label: String) {
    REFRESH("Refresh"), NEW_TAB("New tab"), BOOKMARK("Bookmark"), GO_TO("Go to folder"), NEW_FILE("New file"),
}

/**
 * How Strata's bars and panels are arranged, as Refile's Customize screen sets them: title-bar
 * shortcuts, the floating button, and which side-panel sections show and in what order.
 */
object Customise {
    private const val PREFS = AppSettings.PREFS
    const val MAX_TITLE_ICONS = 2
    /** Always shown, always last. */
    const val SETTINGS_SECTION = "Settings"
    /** Every side-panel section, in the usual order. Some show only when they have something in them. */
    val SECTIONS = listOf("Places", "Collections", "Tools", "Bookmarks", "Tags", "Workspaces", "Recent folders")

    var fab by mutableStateOf(FabChoice.NEW_FOLDER)
        private set
    /** The round button shows its name beside the icon, as a wider pill. Off: a small round button. */
    var fabLabel by mutableStateOf(false)
        private set
    var titleIcons by mutableStateOf(listOf<TitleIcon>())
        private set
    var sectionOrder by mutableStateOf(SECTIONS)
        private set
    var hiddenSections by mutableStateOf(setOf<String>())
        private set

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(context: Context) {
        val p = prefs(context)
        fabLabel = p.getBoolean("fabLabel", false)
        fab = runCatching { FabChoice.valueOf(p.getString("fab", null) ?: "NEW_FOLDER") }.getOrDefault(FabChoice.NEW_FOLDER)
        titleIcons = p.getString("titleIcons", "").orEmpty().split('|').mapNotNull { n -> TitleIcon.entries.firstOrNull { it.name == n } }
        val saved = p.getString("sectionOrder", "").orEmpty().split('|').filter { it in SECTIONS }
        sectionOrder = saved + SECTIONS.filter { it !in saved }
        hiddenSections = p.getStringSet("hiddenSections", emptySet()).orEmpty().filter { it in SECTIONS }.toSet()
    }

    fun setFabLabel(context: Context, on: Boolean) { fabLabel = on; prefs(context).edit().putBoolean("fabLabel", on).apply() }

    fun setFab(context: Context, value: FabChoice) { fab = value; prefs(context).edit().putString("fab", value.name).apply() }

    /** Adds or removes a title-bar shortcut. Returns false when the bar is already full. */
    fun toggleTitleIcon(context: Context, icon: TitleIcon): Boolean {
        val now = if (icon in titleIcons) titleIcons - icon else {
            if (titleIcons.size >= MAX_TITLE_ICONS) return false
            titleIcons + icon
        }
        titleIcons = now
        prefs(context).edit().putString("titleIcons", now.joinToString("|") { it.name }).apply()
        return true
    }

    /** Shows or hides a section. Returns false when it would hide the last one shown. */
    fun setSectionHidden(context: Context, name: String, hide: Boolean): Boolean {
        val now = if (hide) hiddenSections + name else hiddenSections - name
        if (SECTIONS.all { it in now }) return false
        hiddenSections = now
        prefs(context).edit().putStringSet("hiddenSections", now).apply()
        return true
    }

    fun moveSection(context: Context, name: String, by: Int) {
        val list = sectionOrder.toMutableList()
        val i = list.indexOf(name)
        val j = i + by
        if (i < 0 || j !in list.indices) return
        list.add(j, list.removeAt(i))
        sectionOrder = list
        prefs(context).edit().putString("sectionOrder", list.joinToString("|")).apply()
    }

    /** [present] (the sections there are now) in the chosen order without hidden ones; Settings last. */
    fun arrangeSections(present: List<String>): List<String> =
        sectionOrder.filter { it in present && it !in hiddenSections } +
            present.filter { it !in sectionOrder && it != SETTINGS_SECTION } +
            present.filter { it == SETTINGS_SECTION }

    val isDefault: Boolean
        get() = fab == FabChoice.NEW_FOLDER && !fabLabel && titleIcons.isEmpty() && sectionOrder == SECTIONS && hiddenSections.isEmpty() &&
            !AppSettings.bottomToolbar && !AppSettings.floatingBar

    fun reset(context: Context) {
        prefs(context).edit().remove("fab").remove("fabLabel").remove("titleIcons").remove("sectionOrder").remove("hiddenSections").apply()
        AppSettings.setBottomToolbar(context, false)
        AppSettings.setFloatingBar(context, false)
        load(context)
    }
}

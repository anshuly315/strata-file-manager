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

/** What a button on the bottom bar can do. The person picks which show and in what order, as in MiXplorer's tool bar. */
enum class BarAction(val label: String, val short: String) {
    UP("Up a folder", "Up"), BACK("Back", "Back"), HOME("Home screen", "Home"), SEARCH("Search", "Search"),
    NEW("New folder", "New"), NEW_FILE("New file", "File"), PASTE_TEXT("Paste text as a file", "Paste"),
    VIEW("Change view", "View"), REFRESH("Refresh", "Refresh"), SELECT_ALL("Select all", "Select"),
    HIDDEN("Show or hide hidden files", "Hidden"), NEW_TAB("New tab", "Tab"), BOOKMARK("Bookmark this folder", "Bookmark"),
    GO_TO("Go to folder", "Go to"), MENU("Side panel", "Menu"),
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
    val SECTIONS = listOf("Places", "Folder tree", "Collections", "Tools", "Bookmarks", "Tags", "Workspaces", "Recent folders")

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

    val DEFAULT_BAR = listOf(BarAction.UP, BarAction.SEARCH, BarAction.NEW, BarAction.VIEW, BarAction.REFRESH)
    const val MIN_BAR = 2
    const val MAX_BAR = 6

    /** The bottom bar's buttons, left to right. */
    var barActions by mutableStateOf(DEFAULT_BAR)
        private set
    /** Tabs sit above the bottom bar instead of under the title, in reach of the thumb. */
    var tabsAtBottom by mutableStateOf(false)
        private set
    /** The title bar slides away while the files scroll down and returns on a scroll up. */
    var topBarHides by mutableStateOf(false)
        private set
    /** The folder's title bar sits at the bottom, as in MiXplorer, where one thumb reaches it on a tall phone. */
    var titleAtBottom by mutableStateOf(false)
        private set
    /** The docked bar's buttons carry their names under them. Off: symbols only, a slimmer bar, as MiXplorer's. */
    var dockNames by mutableStateOf(true)
        private set

    /** MiXplorer's buttons for its slim bar: up, view, new, select all and refresh. */
    val MIXPLORER_BAR = listOf(BarAction.UP, BarAction.VIEW, BarAction.NEW, BarAction.SELECT_ALL, BarAction.REFRESH)

    /** Laid out as MiXplorer: the title at the bottom under a slim bar of symbols, tabs at the top. */
    val isMixplorer: Boolean
        get() = titleAtBottom && AppSettings.bottomToolbar && !dockNames && !tabsAtBottom

    /** Lays the bars out as MiXplorer's. Only on the person's tap in Customise. */
    fun useMixplorerLayout(context: Context) {
        titleAtBottom = true
        tabsAtBottom = false
        dockNames = false
        barActions = MIXPLORER_BAR
        prefs(context).edit().putBoolean("titleAtBottom", true).putBoolean("tabsAtBottom", false).putBoolean("dockNames", false).apply()
        saveBar(context)
        AppSettings.setBottomToolbar(context, true)
    }

    /** Back to the usual bars: the title at the top and the round button, nothing docked. */
    fun useUsualLayout(context: Context) {
        titleAtBottom = false
        tabsAtBottom = false
        dockNames = true
        barActions = DEFAULT_BAR
        prefs(context).edit().remove("titleAtBottom").remove("tabsAtBottom").remove("dockNames").remove("barActions").apply()
        AppSettings.setBottomToolbar(context, false)
        AppSettings.setFloatingBar(context, false)
    }

    fun setDockNames(context: Context, on: Boolean) { dockNames = on; prefs(context).edit().putBoolean("dockNames", on).apply() }

    private fun saveBar(context: Context) = prefs(context).edit().putString("barActions", barActions.joinToString("|") { it.name }).apply()

    /** Adds or removes a button. False when that would leave too few or too many. */
    fun toggleBarAction(context: Context, action: BarAction): Boolean {
        val now = if (action in barActions) barActions - action else barActions + action
        if (now.size !in MIN_BAR..MAX_BAR) return false
        barActions = now
        saveBar(context)
        return true
    }

    fun moveBarAction(context: Context, action: BarAction, by: Int) {
        val i = barActions.indexOf(action)
        val j = i + by
        if (i < 0 || j !in barActions.indices) return
        barActions = barActions.toMutableList().apply { add(j, removeAt(i)) }
        saveBar(context)
    }

    fun setTabsAtBottom(context: Context, on: Boolean) { tabsAtBottom = on; prefs(context).edit().putBoolean("tabsAtBottom", on).apply() }
    fun setTopBarHides(context: Context, on: Boolean) { topBarHides = on; prefs(context).edit().putBoolean("topBarHides", on).apply() }
    fun setTitleAtBottom(context: Context, on: Boolean) { titleAtBottom = on; prefs(context).edit().putBoolean("titleAtBottom", on).apply() }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(context: Context) {
        val p = prefs(context)
        barActions = p.getString("barActions", null)?.split('|')?.mapNotNull { n -> BarAction.entries.firstOrNull { it.name == n } }
            ?.distinct()?.takeIf { it.size in MIN_BAR..MAX_BAR } ?: DEFAULT_BAR
        tabsAtBottom = p.getBoolean("tabsAtBottom", false)
        topBarHides = p.getBoolean("topBarHides", false)
        titleAtBottom = p.getBoolean("titleAtBottom", false)
        dockNames = p.getBoolean("dockNames", true)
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
            !AppSettings.bottomToolbar && !AppSettings.floatingBar && barActions == DEFAULT_BAR && !tabsAtBottom && !topBarHides && !titleAtBottom && dockNames

    fun reset(context: Context) {
        prefs(context).edit().remove("fab").remove("fabLabel").remove("titleIcons").remove("sectionOrder").remove("hiddenSections")
            .remove("barActions").remove("tabsAtBottom").remove("topBarHides").remove("titleAtBottom").remove("dockNames").apply()
        AppSettings.setBottomToolbar(context, false)
        AppSettings.setFloatingBar(context, false)
        load(context)
    }
}

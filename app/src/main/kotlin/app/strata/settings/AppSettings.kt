package app.strata.settings

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** How much of Strata shows: everything, or only what most people use (as Refile's two modes). */
enum class UserMode(val label: String, val note: String) {
    SIMPLE("Simple", "The everyday things. Advanced tools stay out of the menus."),
    POWER("Power user", "Every tool and setting, including root, compare and sync."),
}

/** How dates are written in lists and details. */
enum class DateStyle(val label: String, val sample: String) {
    AUTO("Automatic", "14 Dec 2026, 21:40"),
    NUMERIC("Numeric", "14/12/2026 21:40"),
    ISO("ISO", "2026-12-14 21:40"),
    /** Written by hand, in Android's own pattern letters. */
    CUSTOM("My own", "Mon 14.12.26 21:40"),
}

/**
 * Settings that change how the whole app behaves, kept in one place and read as Compose state so
 * every screen follows a change at once.
 */
object AppSettings {
    const val PREFS = "appsettings"

    var mode by mutableStateOf(UserMode.POWER)
        private set
    var showExtensions by mutableStateOf(true)
        private set
    var dateStyle by mutableStateOf(DateStyle.AUTO)
        private set
    /** Leave the year out of dates in the current year, as Refile's "Hide this year". */
    var hideThisYear by mutableStateOf(false)
        private set
    /** New · Search · Refresh · View along the bottom of folders, in place of the round button. */
    var bottomToolbar by mutableStateOf(false)
        private set
    /** A floating pill of buttons that slides away while scrolling down. Either this or [bottomToolbar]. */
    var floatingBar by mutableStateOf(false)
        private set

    /** Pictures of photos, videos and PDFs on cloud drives and servers, fetched as the folder is shown. */
    var cloudPreviews by mutableStateOf(true)
        private set

    /** Light or dark: as the phone is set, or always one of them. Changed from the side panel's header. */
    var darkChoice by mutableStateOf(DarkChoice.PHONE)
        private set

    fun setDarkChoice(context: Context, value: DarkChoice) { darkChoice = value; prefs(context).edit().putString("darkChoice", value.name).apply() }

    /** For [DarkChoice.TIMED]: dark from this hour until that one. */
    var darkFrom by mutableStateOf(19)
        private set
    var darkUntil by mutableStateOf(7)
        private set
    fun setDarkHours(context: Context, from: Int, until: Int) {
        darkFrom = from.mod(24); darkUntil = until.mod(24)
        prefs(context).edit().putInt("darkFrom", darkFrom).putInt("darkUntil", darkUntil).apply()
    }

    /** Days a deleted file stays in the recycle bin; 0 keeps it until the bin is emptied. */
    var binDays by mutableStateOf(30)
        private set
    fun setBinDays(context: Context, days: Int) { binDays = days; prefs(context).edit().putInt("binDays", days).apply() }

    /** The most the recycle bin may hold, in GB; 0 for no limit. */
    var binGb by mutableStateOf(0)
        private set
    fun setBinGb(context: Context, gb: Int) { binGb = gb; prefs(context).edit().putInt("binGb", gb).apply() }

    /** [start] followed by how long: "… for 30 days" or "… until you empty it". */
    fun binWords(start: String): String = if (binDays > 0) "$start for $binDays days" else "$start until you empty the bin"

    /** Clears from [trash] what has been there too long or no longer fits. */
    suspend fun tidyBin(trash: app.strata.vfs.Trash) {
        if (binDays > 0) trash.purgeOlderThan(binDays)
        if (binGb > 0) trash.trimTo(binGb * 1_000_000_000L)
    }

    /** Sizes counted in thousands (as Android shows them) or in 1024s (as Windows does). */
    var binarySizes by mutableStateOf(false)
    fun setBinarySizes(context: Context, on: Boolean) { binarySizes = on; prefs(context).edit().putBoolean("binarySizes", on).apply() }

    /** What Strata shows when it starts: Home, or the folders left open last time. */
    var startInFolders by mutableStateOf(false)
    fun setStartInFolders(context: Context, on: Boolean) { startInFolders = on; prefs(context).edit().putBoolean("startInFolders", on).apply() }

    /** How many copies, moves and deletes may run at once (1 to 4), when they don't touch the same files. */
    var transfersAtOnce by mutableStateOf(2)
    fun setTransfersAtOnce(context: Context, n: Int) { transfersAtOnce = n.coerceIn(1, 4); prefs(context).edit().putInt("transfersAtOnce", transfersAtOnce).apply() }

    /** Pulling a folder down also shows hidden files, or hides them again (off: the pull only refreshes). */
    var pullShowsHidden by mutableStateOf(false)
    fun setPullShowsHidden(context: Context, on: Boolean) { pullShowsHidden = on; prefs(context).edit().putBoolean("pullShowsHidden", on).apply() }

    /** Back in a folder goes to the folder visited before it, not to the folder above. */
    var backByHistory by mutableStateOf(false)
    fun setBackByHistory(context: Context, on: Boolean) { backByHistory = on; prefs(context).edit().putBoolean("backByHistory", on).apply() }

    /** A tap on a file's icon selects it; a tap on its name opens it. */
    var selectByIcon by mutableStateOf(false)
    fun setSelectByIcon(context: Context, on: Boolean) { selectByIcon = on; prefs(context).edit().putBoolean("selectByIcon", on).apply() }

    /** Folders opened since Strata started have their names in the skin's accent colour. */
    var markVisited by mutableStateOf(false)
    fun setMarkVisited(context: Context, on: Boolean) {
        markVisited = on
        if (!on) app.strata.browser.Visited.clear()
        prefs(context).edit().putBoolean("markVisited", on).apply()
    }

    /** Leaving Strata from Home takes two presses of Back. */
    var exitTwice by mutableStateOf(false)
    fun setExitTwice(context: Context, on: Boolean) { exitTwice = on; prefs(context).edit().putBoolean("exitTwice", on).apply() }

    /** Strata isn't among the phone's recent apps after you leave it. */
    var hideFromRecents by mutableStateOf(false)
    fun setHideFromRecents(context: Context, on: Boolean) {
        hideFromRecents = on
        prefs(context).edit().putBoolean("hideFromRecents", on).apply()
        applyRecents(context)
    }

    fun applyRecents(context: Context) {
        val manager = context.getSystemService(android.app.ActivityManager::class.java)
        runCatching { manager.appTasks.forEach { it.setExcludeFromRecents(hideFromRecents) } }
    }

    /** How sharp file pictures are made: 0 saves memory, 1 is usual, 2 is sharpest. */
    var pictureQuality by mutableStateOf(1)
    fun setPictureQuality(context: Context, n: Int) { pictureQuality = n.coerceIn(0, 2); prefs(context).edit().putInt("pictureQuality", pictureQuality).apply() }

    /** The date pattern of [DateStyle.CUSTOM], time and all. */
    var datePattern by mutableStateOf(DEFAULT_PATTERN)
        private set
    const val DEFAULT_PATTERN = "EEE dd.MM.yy HH:mm"

    /** Keeps [text] as the date pattern if Android can read it. False, and nothing changes, when it can't. */
    fun setDatePattern(context: Context, text: String): Boolean {
        if (text.isBlank() || runCatching { SimpleDateFormat(text, Locale.getDefault()).format(Date()) }.getOrNull().isNullOrBlank()) return false
        datePattern = text
        prefs(context).edit().putString("datePattern", text).apply()
        return true
    }

    val power: Boolean get() = mode == UserMode.POWER

    fun load(context: Context) {
        val p = prefs(context)
        // Someone who already used Strata keeps every tool; Simple is a choice, not a surprise.
        mode = runCatching { UserMode.valueOf(p.getString("mode", null) ?: "POWER") }.getOrDefault(UserMode.POWER)
        showExtensions = p.getBoolean("extensions", true)
        dateStyle = runCatching { DateStyle.valueOf(p.getString("dates", null) ?: "AUTO") }.getOrDefault(DateStyle.AUTO)
        hideThisYear = p.getBoolean("hideYear", false)
        bottomToolbar = p.getBoolean("bottomToolbar", false)
        floatingBar = !bottomToolbar && p.getBoolean("floatingBar", false)
        cloudPreviews = p.getBoolean("cloudPreviews", true)
        binarySizes = p.getBoolean("binarySizes", false)
        startInFolders = p.getBoolean("startInFolders", false)
        pullShowsHidden = p.getBoolean("pullShowsHidden", false)
        transfersAtOnce = p.getInt("transfersAtOnce", 2).coerceIn(1, 4)
        backByHistory = p.getBoolean("backByHistory", false)
        selectByIcon = p.getBoolean("selectByIcon", false)
        markVisited = p.getBoolean("markVisited", false)
        exitTwice = p.getBoolean("exitTwice", false)
        hideFromRecents = p.getBoolean("hideFromRecents", false)
        pictureQuality = p.getInt("pictureQuality", 1).coerceIn(0, 2)
        datePattern = p.getString("datePattern", null) ?: DEFAULT_PATTERN
        darkFrom = p.getInt("darkFrom", 19).mod(24)
        darkUntil = p.getInt("darkUntil", 7).mod(24)
        binDays = p.getInt("binDays", 30)
        binGb = p.getInt("binGb", 0)
        darkChoice = runCatching { DarkChoice.valueOf(p.getString("darkChoice", null) ?: "PHONE") }.getOrDefault(DarkChoice.PHONE)
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun setMode(context: Context, value: UserMode) { mode = value; prefs(context).edit().putString("mode", value.name).apply() }
    fun setShowExtensions(context: Context, on: Boolean) { showExtensions = on; prefs(context).edit().putBoolean("extensions", on).apply() }
    fun setDateStyle(context: Context, value: DateStyle) { dateStyle = value; prefs(context).edit().putString("dates", value.name).apply() }
    fun setHideThisYear(context: Context, on: Boolean) { hideThisYear = on; prefs(context).edit().putBoolean("hideYear", on).apply() }
    fun setBottomToolbar(context: Context, on: Boolean) {
        bottomToolbar = on
        if (on) floatingBar = false
        prefs(context).edit().putBoolean("bottomToolbar", on).putBoolean("floatingBar", floatingBar).apply()
    }

    fun setCloudPreviews(context: Context, on: Boolean) { cloudPreviews = on; prefs(context).edit().putBoolean("cloudPreviews", on).apply() }

    fun setFloatingBar(context: Context, on: Boolean) {
        floatingBar = on
        if (on) bottomToolbar = false
        prefs(context).edit().putBoolean("floatingBar", on).putBoolean("bottomToolbar", bottomToolbar).apply()
    }

    /** A file's name as lists show it: without its extension when extensions are hidden. Folders keep theirs. */
    fun shownName(name: String, isDirectory: Boolean): String {
        if (showExtensions || isDirectory) return name
        val dot = name.lastIndexOf('.')
        // A name that is only an extension (".nomedia") or has none stays as it is.
        return if (dot <= 0) name else name.substring(0, dot)
    }

    /** [millis] written in the chosen date style, with the time when [withTime]. */
    fun date(context: Context, millis: Long, withTime: Boolean = true): String {
        val thisYear = Calendar.getInstance().get(Calendar.YEAR) ==
            Calendar.getInstance().apply { timeInMillis = millis }.get(Calendar.YEAR)
        val dropYear = hideThisYear && thisYear
        return when (dateStyle) {
            DateStyle.AUTO -> {
                var flags = DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH
                flags = flags or if (dropYear) DateUtils.FORMAT_NO_YEAR else DateUtils.FORMAT_SHOW_YEAR
                if (withTime) flags = flags or DateUtils.FORMAT_SHOW_TIME
                DateUtils.formatDateTime(context, millis, flags)
            }
            DateStyle.NUMERIC -> pattern(if (dropYear) "dd/MM" else "dd/MM/yyyy", withTime, millis)
            // The pattern says itself whether it has a year or a time, so it is used as typed.
            DateStyle.CUSTOM -> runCatching { SimpleDateFormat(datePattern, Locale.getDefault()).format(Date(millis)) }.getOrDefault("")
            DateStyle.ISO -> pattern(if (dropYear) "MM-dd" else "yyyy-MM-dd", withTime, millis)
        }
    }

    private fun pattern(day: String, withTime: Boolean, millis: Long): String =
        SimpleDateFormat(if (withTime) "$day HH:mm" else day, Locale.getDefault()).format(Date(millis))
}

/** Whether Strata is light or dark. */
enum class DarkChoice(val label: String) {
    PHONE("As the phone"), LIGHT("Light"), DARK("Dark"), TIMED("By the clock");

    fun next(): DarkChoice = entries[(ordinal + 1) % entries.size]
}

/** Dark or not, by the person's choice and otherwise the phone's setting. Use in place of isSystemInDarkTheme(). */
@androidx.compose.runtime.Composable
fun wantsDark(): Boolean = when (AppSettings.darkChoice) {
    DarkChoice.PHONE -> androidx.compose.foundation.isSystemInDarkTheme()
    DarkChoice.LIGHT -> false
    DarkChoice.DARK -> true
    DarkChoice.TIMED -> {
        val hour by androidx.compose.runtime.produceState(java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)) {
            while (true) {
                value = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
                kotlinx.coroutines.delay(30_000)
            }
        }
        isDarkHour(hour, AppSettings.darkFrom, AppSettings.darkUntil)
    }
}

/** Whether [hour] falls in the dark time, which usually runs past midnight. */
fun isDarkHour(hour: Int, from: Int, until: Int): Boolean = if (from <= until) hour in from until until else hour >= from || hour < until

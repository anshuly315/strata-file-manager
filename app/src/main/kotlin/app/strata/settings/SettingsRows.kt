package app.strata.settings

import app.strata.feel.ChoiceChip
import app.strata.feel.picks
import app.strata.feel.turns
import android.app.Activity
import android.content.Context
import android.text.format.DateUtils
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.strata.browser.SearchIndex
import app.strata.browser.TagNames
import app.strata.browser.ViewTuning
import app.strata.feel.FeelSwitch
import app.strata.motion.LocalMotion
import app.strata.net.ServerDocuments
import app.strata.ops.ArrivalPlace
import app.strata.ops.Arrivals
import app.strata.ops.SYNC_REPEATS
import app.strata.ops.ScreenOffCard
import app.strata.ops.SyncSchedules
import app.strata.ops.TaskDialog
import app.strata.shell.ShellNav
import app.strata.skin.CustomIconPacks
import app.strata.skin.FolderLooks
import app.strata.skin.LocalSkin
import app.strata.skin.skinCard
import app.strata.tools.PeopleKeysDialog
import app.strata.tools.readUpTo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The other screens that settings lead to. */
class SettingsDoors(val gestures: () -> Unit, val skins: () -> Unit, val customise: () -> Unit, val keys: () -> Unit)

/** The row the search was asked for (the name of a [Setting] or [Feature]): it is scrolled to and glows for a moment. */
internal val LocalSpot = compositionLocalOf { "" }

/** What a part's row on the first page says about it: how things are now, where that fits in a line. */
@Composable
internal fun aboutGroup(group: SettingsGroup): String {
    val context = LocalContext.current
    return when (group) {
        SettingsGroup.LOOK -> "Light and dark, skins, app icon, toolbars"
        SettingsGroup.LISTS -> "Names, dates, sizes, marks on folders"
        SettingsGroup.AROUND -> "Opening, Back, selecting, gestures"
        SettingsGroup.SEARCH_AND_BIN -> if (AppSettings.binDays > 0) "Deleted files stay ${AppSettings.binDays} days" else "Deleted files stay until you empty the bin"
        SettingsGroup.TRANSFERS -> {
            LaunchedEffect(Unit) { SyncSchedules.load(context) }
            val tasks = when (val n = SyncSchedules.all.size) { 0 -> "no scheduled tasks"; 1 -> "1 scheduled task"; else -> "$n scheduled tasks" }
            (if (AppSettings.transfersAtOnce == 1) "One at a time" else "${AppSettings.transfersAtOnce} at once") + " · " + tasks
        }
        SettingsGroup.SECURITY -> if (AppLock.enabled) "App lock is on" else "App lock is off"
        SettingsGroup.FEATURES -> AppSettings.mode.label + " · " + howManyOn()
        SettingsGroup.BACKUP -> if (OwnBackups.on) "Weekly copy is on" else "Weekly copy is off"
        SettingsGroup.ABOUT -> Updates.found?.let { "Strata ${it.name} is here" } ?: "Strata ${version(context)}"
    }
}

/** All rows of one part of Settings. */
@Composable
internal fun SettingsRows(group: SettingsGroup, doors: SettingsDoors, snackbar: SnackbarHostState) {
    when (group) {
        SettingsGroup.LOOK -> LookRows(doors)
        SettingsGroup.LISTS -> ListRows()
        SettingsGroup.AROUND -> AroundRows(doors)
        SettingsGroup.SEARCH_AND_BIN -> SearchAndBinRows()
        SettingsGroup.TRANSFERS -> TransferRows(snackbar)
        SettingsGroup.SECURITY -> SecurityRows(doors, snackbar)
        SettingsGroup.FEATURES -> FeatureRows()
        SettingsGroup.BACKUP -> BackupRows(snackbar)
        SettingsGroup.ABOUT -> AboutRows()
    }
}

@Composable
private fun LookRows(doors: SettingsDoors) {
    val context = LocalContext.current
    Block {
        Choices(Setting.DARK, DarkChoice.entries, { it.label }, AppSettings.darkChoice) { AppSettings.setDarkChoice(context, it) }
        if (AppSettings.darkChoice == DarkChoice.TIMED) {
            HourRow("Dark from", AppSettings.darkFrom) { AppSettings.setDarkHours(context, it, AppSettings.darkUntil) }
            HourRow("Light from", AppSettings.darkUntil) { AppSettings.setDarkHours(context, AppSettings.darkFrom, it) }
        }
    }
    Block {
        Link(Setting.SKINS, "Colours, glass, icons and fonts", Icons.Filled.Palette, doors.skins)
        var icons by remember { mutableStateOf(false) }
        if (icons) AppIconDialog { icons = false }
        Link(Setting.APP_ICON, "Eight looks for the home screen", Icons.Filled.Apps) { icons = true }
        Link(
            Setting.CUSTOMISE,
            if (Customise.isDefault) "Title-bar shortcuts, round button or bottom toolbar, swipes, side panel" else "Changed from the usual layout",
            Icons.Filled.Dashboard,
            doors.customise,
        )
    }
}

@Composable
private fun ListRows() {
    val context = LocalContext.current
    Block("Names") {
        Toggle(Setting.EXTENSIONS, "When off, report.pdf shows as report. Its icon still says what it is.", AppSettings.showExtensions) { AppSettings.setShowExtensions(context, it) }
        Choices(Setting.LINES, (1..3).toList(), { if (it == 1) "1 line" else "$it lines" }, ViewTuning.nameLines) { ViewTuning.set(context, lines = it) }
    }
    Block("Dates and sizes") {
        Choices(Setting.DATE, DateStyle.entries, { it.label }, AppSettings.dateStyle) { AppSettings.setDateStyle(context, it) }
        if (AppSettings.dateStyle == DateStyle.CUSTOM) {
            var typed by remember { mutableStateOf(AppSettings.datePattern) }
            var fits by remember { mutableStateOf(true) }
            OutlinedTextField(
                typed,
                { typed = it.take(60); fits = AppSettings.setDatePattern(context, typed) },
                label = { Text("Pattern") },
                singleLine = true,
                isError = !fits,
                supportingText = { Text(if (fits) "d day · M month · y year · EEE weekday · H hour (h with a for am/pm) · m minute" else "That pattern can't be read; the last good one stays.") },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
        }
        Text(
            "Looks like " + AppSettings.date(context, System.currentTimeMillis()),
            style = MaterialTheme.typography.bodySmall,
            color = LocalSkin.current.colors.textSecondary,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Toggle(Setting.THIS_YEAR, "Dates from this year show without the year.", AppSettings.hideThisYear) { AppSettings.setHideThisYear(context, it) }
        Toggle(
            Setting.SIZES,
            "As Windows counts: 1 MB is 1,048,576 bytes. When off, as Android counts, 1 MB is 1,000,000. A 64 GB card shows as ${Sizes.binary(64_000_000_000)} with this on.",
            AppSettings.binarySizes,
        ) { AppSettings.setBinarySizes(context, it) }
    }
    Block("Folders and pictures") {
        Toggle(Setting.MARKS, "The app a folder belongs to, and what it mostly holds", ViewTuning.folderBadges) { ViewTuning.setFolderBadges(context, it) }
        Toggle(Setting.FOLDER_TYPES, "Downloads green, Pictures blue, Music orange…", ViewTuning.folderTypes) { ViewTuning.setFolderTypes(context, it) }
        Choices(Setting.PICTURES, listOf(0, 1, 2), { listOf("Lighter", "Usual", "Sharpest")[it] }, AppSettings.pictureQuality) { AppSettings.setPictureQuality(context, it) }
    }
}

@Composable
private fun AroundRows(doors: SettingsDoors) {
    val context = LocalContext.current
    Block("Opening and leaving") {
        Toggle(Setting.START, "Strata starts in the folders you left open instead of Home. Back still goes to Home.", AppSettings.startInFolders) { AppSettings.setStartInFolders(context, it) }
        Toggle(Setting.BACK, "Back returns to the folder you were in before. When off, Back goes up to the folder above.", AppSettings.backByHistory) { AppSettings.setBackByHistory(context, it) }
        Toggle(Setting.EXIT, "On Home, the first press only says so.", AppSettings.exitTwice) { AppSettings.setExitTwice(context, it) }
        Toggle(Setting.RECENTS, "Strata isn't shown among recent apps after you leave it.", AppSettings.hideFromRecents) { AppSettings.setHideFromRecents(context, it) }
    }
    Block("In folders") {
        Toggle(Setting.BY_ICON, "Tap a file's icon to select it, its name to open it.", AppSettings.selectByIcon) { AppSettings.setSelectByIcon(context, it) }
        Toggle(Setting.VISITED, "Folders you opened since Strata started have coloured names.", AppSettings.markVisited) { AppSettings.setMarkVisited(context, it) }
        Toggle(Setting.PULL, "Pulling a folder down also shows hidden files, or hides them again.", AppSettings.pullShowsHidden) { AppSettings.setPullShowsHidden(context, it) }
        Link(Setting.GESTURES, "Vibration, swipes, dragging and pinching", Icons.Filled.TouchApp, doors.gestures)
    }
}

@Composable
private fun SearchAndBinRows() {
    val context = LocalContext.current
    Block("Search") {
        val storage = android.os.Environment.getExternalStorageDirectory().path
        Toggle(
            Setting.INDEX,
            when {
                !SearchIndex.on -> "Keeps a list of every file so searches answer at once. When off, each search walks the storage."
                SearchIndex.building >= 0 -> "Listing your files… %,d so far.".format(SearchIndex.building)
                SearchIndex.items >= 0 -> "%,d items listed, %s. Made again when Strata is opened after 12 hours; a search still checks the storage itself.".format(
                    SearchIndex.items, DateUtils.getRelativeTimeSpanString(SearchIndex.builtAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString().lowercase(),
                )
                else -> "Keeps a list of every file so searches answer at once."
            },
            SearchIndex.on,
        ) { SearchIndex.setOn(context, it, storage) }
        if (SearchIndex.on) TextButton(
            onClick = { SearchIndex.rebuild(context, storage) },
            enabled = SearchIndex.building < 0,
            modifier = Modifier.padding(horizontal = 8.dp),
        ) { Text("List the files again now") }
    }
    Block("Recycle bin", "What you deleted in the last day always stays, so it can be brought back.") {
        Choices(Setting.BIN_DAYS, listOf(7, 30, 90, 0), { if (it == 0) "Until I empty it" else "$it days" }, AppSettings.binDays) { AppSettings.setBinDays(context, it) }
        Choices(Setting.BIN_SIZE, listOf(0, 1, 5, 10), { if (it == 0) "No limit" else "$it GB" }, AppSettings.binGb) { AppSettings.setBinGb(context, it) }
    }
}

@Composable
private fun TransferRows(snackbar: SnackbarHostState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Block("Transfers", "Copies, moves and deletes of different files can run side by side. Ones that touch the same files always wait their turn.") {
        Choices(Setting.AT_ONCE, (1..4).toList(), { if (it == 1) "One at a time" else "$it" }, AppSettings.transfersAtOnce) { AppSettings.setTransfersAtOnce(context, it) }
        ScreenOffCard(Modifier.padding(horizontal = 4.dp, vertical = 8.dp))
    }
    Block(Setting.TASKS.title, "Copying, moving and archiving that runs by itself. Tasker, MacroDroid and similar apps can run these too: look for Strata among their plug-ins.", Setting.TASKS) {
        var adding by remember { mutableStateOf(false) }
        if (adding) TaskDialog("", onDismiss = { adding = false }, onDone = { adding = false; scope.launch { snackbar.showSnackbar(it) } })
        LaunchedEffect(Unit) { SyncSchedules.load(context) }
        val syncs = SyncSchedules.all
        if (syncs.isEmpty()) Text("None yet.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        for (sync in syncs) {
            var busy by remember(sync.id) { mutableStateOf(false) }
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                Text(sync.title, style = MaterialTheme.typography.bodyLarge)
                Text(
                    buildString {
                        append(SYNC_REPEATS.firstOrNull { it.second == sync.everyHours }?.first ?: "Every ${sync.everyHours} hours")
                        append(" · ").append(sync.what)
                        if (sync.wifiOnly) append(" · Wi-Fi")
                        if (sync.chargingOnly) append(" · charging")
                        append("\n")
                        append(
                            if (sync.lastRun > 0) "Last run ${if (System.currentTimeMillis() - sync.lastRun < 60_000) "just now" else DateUtils.getRelativeTimeSpanString(sync.lastRun)}: ${sync.lastResult}"
                            else "Not run by itself yet",
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalSkin.current.colors.textSecondary,
                )
                Row {
                    TextButton(enabled = !busy, onClick = {
                        busy = true
                        scope.launch {
                            val result = withContext(Dispatchers.IO) { SyncSchedules.run(context, sync) }
                            busy = false
                            snackbar.showSnackbar(result)
                        }
                    }) { Text(if (busy) "Working…" else "Run now") }
                    TextButton(onClick = { SyncSchedules.remove(context, sync) }) { Text("Stop") }
                }
            }
        }
        TextButton(onClick = { adding = true }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Add a task") }
    }
    Block("New files") {
        Toggle(Setting.ARRIVALS, "A quiet notification when another app puts files in these places", Arrivals.on) { Arrivals.set(context, it) }
        if (Arrivals.on) Chips { for (place in ArrivalPlace.entries) FilterChip(selected = place in Arrivals.places, onClick = { Arrivals.choose(context, place) }, label = { Text(place.label) }) }
    }
}

@Composable
private fun SecurityRows(doors: SettingsDoors, snackbar: SnackbarHostState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Block(null, "Strata asks for your fingerprint, face or screen lock, or for a PIN of its own.") {
        val activity = context as? Activity
        var newPin by remember { mutableStateOf(false) }
        // What to do once Strata's PIN has been typed.
        var afterPin by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
        fun say(text: String) { scope.launch { snackbar.showSnackbar(text) } }
        if (newPin && activity != null) NewPinDialog(onDismiss = { newPin = false }) { AppLock.usePin(activity, it); newPin = false; say("Strata now opens with its own PIN") }
        afterPin?.let { (title, then) -> CheckPinDialog(title, onDismiss = { afterPin = null }) { afterPin = null; then() } }
        Toggle(
            Setting.LOCK,
            when {
                AppLock.canLock(context) || AppLock.ownPin -> "Lock Strata when it opens and after you leave it"
                AppLock.enabled -> "Not locking now, because this phone no longer has a screen lock. Set one up, or turn this off and on again to use a PIN"
                else -> "This phone has no screen lock, so Strata will use its own PIN"
            },
            AppLock.enabled,
        ) { on ->
            if (activity != null) when {
                AppLock.ownPin -> afterPin = "Turn off app lock" to { AppLock.dropPin(activity, stayLocked = false); say("App lock is off") }
                on && !AppLock.canLock(context) -> newPin = true
                else -> AppLock.setEnabled(activity, on) { say(it) }
            }
        }
        if (AppLock.enabled && activity != null) {
            Label("Unlock with")
            Chips {
                ChoiceChip(
                    selected = !AppLock.ownPin, enabled = !AppLock.ownPin || AppLock.canLock(context), label = { Text("The phone's lock") },
                    onClick = { if (AppLock.ownPin) afterPin = "Use the phone's lock" to { AppLock.dropPin(activity, stayLocked = true); say("Strata opens with the phone's lock") } },
                )
                ChoiceChip(
                    selected = AppLock.ownPin, label = { Text(if (AppLock.ownPin) "Change Strata's PIN" else "Its own PIN") },
                    onClick = { if (AppLock.ownPin) afterPin = "Change the PIN" to { newPin = true } else AppLock.prove(activity, "Confirm to set a PIN") { newPin = true } },
                )
            }
        }
        // Shown while the lock is off too, or the search would lead to a row that isn't there.
        if (AppLock.enabled || LocalSpot.current == Setting.LOCK_AGAIN.name) Choices(Setting.LOCK_AGAIN, LockDelay.entries, { it.label }, AppLock.delay, enabled = AppLock.enabled) { AppLock.setDelay(context, it) }
    }
    Block("Keys") {
        var peopleKeys by remember { mutableStateOf(false) }
        if (peopleKeys) PeopleKeysDialog { peopleKeys = false }
        Link(Setting.PEOPLE_KEYS, "Lock files so that only a person you choose can open them", Icons.Filled.Key) { peopleKeys = true }
        Link(Setting.SIGNING_KEYS, "Keys for signing APKs: make, bring in, export", Icons.Filled.Key, doors.keys)
    }
    Block("Other apps") {
        var inPicker by remember { mutableStateOf(ServerDocuments.isOn(context)) }
        Toggle(Setting.PICKER, "Other apps can open files from your saved servers and clouds, and save to them. They only get what you pick.", inPicker) {
            inPicker = it
            ServerDocuments.set(context, it)
        }
    }
}

@Composable
private fun FeatureRows() {
    val context = LocalContext.current
    Block(Setting.EXPERIENCE.title, "How much of Strata shows. Switch at any time; nothing is lost.", Setting.EXPERIENCE) {
        for (mode in UserMode.entries) Row(
            Modifier.fillMaxWidth().picks(AppSettings.mode == mode) { AppSettings.setMode(context, mode) }.padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = AppSettings.mode == mode, onClick = null, modifier = Modifier.padding(12.dp))
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(mode.label, style = MaterialTheme.typography.bodyLarge)
                Text(mode.note, style = MaterialTheme.typography.bodySmall, color = LocalSkin.current.colors.textSecondary)
            }
        }
    }
    Block(Setting.FEATURES.title, "Switch off what you don't use, and it is gone from Home, the side panel and the menus. A viewer that is off hands its files to another app.", Setting.FEATURES) {
        for ((kind, features) in Feature.entries.groupBy { it.group }) {
            Label(kind)
            for (feature in features) ToggleRow(feature.label, feature.note, Features.on(feature), Modifier.spot(feature.name)) { Features.set(context, feature, it) }
        }
    }
}

@Composable
private fun BackupRows(snackbar: SnackbarHostState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val message = runCatching {
                withContext(Dispatchers.IO) {
                    val saved = SettingsBackup.export(context)
                    // "wt": a file that is replaced must not keep the end of a longer one.
                    context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(saved.text.toByteArray()) }
                    if (saved.leftOut == 0) "Settings saved" else "Settings saved, without ${saved.leftOut} of your pictures or icon packs that were too large"
                }
            }.getOrElse { "Couldn't save the settings: ${it.message}" }
            snackbar.showSnackbar(message)
        }
    }
    val restorer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val text = context.contentResolver.openInputStream(uri)!!.use { it.readUpTo(SettingsBackup.MOST_TEXT).decodeToString() }
                    SettingsBackup.restore(context, text)
                }
            }
            result.onSuccess { count ->
                AppSettings.load(context)
                TagNames.load(context)
                ViewTuning.load(context, force = true)
                CustomIconPacks.refresh()
                FolderLooks.touch()
                snackbar.showSnackbar("Restored $count settings")
                // The skin, home and browser read their settings when they are made, so they are made again. Kept as
                // they were they would show the old choices, and write them back over the restored ones.
                (context as? ComponentActivity)?.viewModelStore?.clear()
                (context as? Activity)?.recreate()
            }.onFailure { snackbar.showSnackbar(it.message ?: "Couldn't read that file") }
        }
    }
    Block(null, "Keeps the look, your own skins and icon packs, layouts, menus, bookmarks and sorting in one file.") {
        Toggle(Setting.WEEKLY, if (OwnBackups.on) "The last ${OwnBackups.MOST} are kept in ${OwnBackups.FOLDER}" else "Saves the settings by itself once a week, when you open Strata", OwnBackups.on) { OwnBackups.set(context, it) }
        Link(Setting.SAVE, "Never included: AI keys, the vault, servers and their passwords, scheduled tasks", null) {
            exporter.launch("Strata settings " + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) + ".json")
        }
        Link(Setting.RESTORE, "Replaces the settings the file holds", null) {
            restorer.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
        }
    }
}

@Composable
private fun AboutRows() {
    val context = LocalContext.current
    Block("Strata ${version(context)}") {
        Link(Setting.UPDATE, if (Updates.checking) "Looking…" else Updates.said ?: "Gets the newest Strata and installs it", null) { Updates.look(context, asked = true) }
        var daily by remember { mutableStateOf(Updates.byItself(context)) }
        Toggle(Setting.DAILY, "Once a day, when Strata opens. Nothing about you or this phone is sent.", daily) {
            daily = it
            Updates.setByItself(context, it)
        }
        Link(Setting.LICENCES, "The libraries, icon sets and fonts Strata is built with", null) { ShellNav.licences() }
    }
}

private fun version(context: Context): String =
    runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()

private fun howManyOn(): String = Features.off.size.let { off -> if (off == 0) "all ${Feature.entries.size} on" else "$off of ${Feature.entries.size} switched off" }

/** Rows that belong together, in a card. */
@Composable
private fun Block(title: String? = null, note: String? = null, spot: Setting? = null, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().skinCard().padding(vertical = 12.dp)) {
        if (title != null || note != null) Column((if (spot != null) Modifier.spot(spot.name) else Modifier).fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 6.dp)) {
            if (title != null) Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.semantics { heading() })
            if (note != null) Text(note, style = MaterialTheme.typography.bodyMedium, color = LocalSkin.current.colors.textSecondary)
        }
        content()
    }
}

/** Scrolls to this row and lets it glow for a moment if the search asked for it. */
@Composable
private fun Modifier.spot(name: String): Modifier {
    if (LocalSpot.current != name) return this
    val bring = remember { BringIntoViewRequester() }
    val glow = remember { Animatable(0f) }
    val motion = LocalMotion.current
    // Once: not again on coming back from a screen this row led to.
    var done by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (done) return@LaunchedEffect
        // Until the page has slid in.
        delay(350)
        bring.bringIntoView()
        glow.animateTo(0.22f, motion.effect())
        done = true
        delay(1200)
        glow.animateTo(0f, motion.effect())
    }
    return bringIntoViewRequester(bring).background(LocalSkin.current.colors.accent.copy(alpha = glow.value))
}

@Composable
private fun Label(text: String) = Text(
    text,
    style = MaterialTheme.typography.labelLarge,
    color = LocalSkin.current.colors.textSecondary,
    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 2.dp).semantics { heading() },
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(content: @Composable () -> Unit) =
    FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }

/** A setting with a few answers, all in sight. */
@Composable
private fun <T> Choices(setting: Setting, answers: List<T>, label: (T) -> String, chosen: T, enabled: Boolean = true, onChoose: (T) -> Unit) {
    Column(Modifier.spot(setting.name).fillMaxWidth().padding(vertical = 4.dp)) {
        Text(setting.title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = 16.dp).semantics { heading() })
        Chips { for (answer in answers) ChoiceChip(selected = chosen == answer, enabled = enabled, onClick = { onChoose(answer) }, label = { Text(label(answer)) }) }
    }
}

@Composable
private fun HourRow(label: String, hour: Int, onChange: (Int) -> Unit) = Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
    TextButton(onClick = { onChange(hour - 1) }) { Text("Earlier") }
    Text("%02d:00".format(hour), style = MaterialTheme.typography.titleMedium)
    TextButton(onClick = { onChange(hour + 1) }) { Text("Later") }
}

@Composable
private fun Toggle(setting: Setting, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) =
    ToggleRow(setting.title, detail, checked, Modifier.spot(setting.name), onChange)

@Composable
private fun ToggleRow(title: String, detail: String, checked: Boolean, modifier: Modifier, onChange: (Boolean) -> Unit) {
    // The whole row turns it, not only the small switch at its end.
    Row(
        modifier.fillMaxWidth().turns(checked, onChange = onChange).padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodySmall, color = LocalSkin.current.colors.textSecondary)
        }
        FeelSwitch(checked = checked, onCheckedChange = null, modifier = Modifier.padding(start = 12.dp))
    }
}

@Composable
private fun Link(setting: Setting, detail: String, icon: ImageVector?, onClick: () -> Unit) {
    Row(
        Modifier.spot(setting.name).fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = LocalSkin.current.colors.accent, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(16.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(setting.title, style = MaterialTheme.typography.bodyLarge)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = LocalSkin.current.colors.textSecondary)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = LocalSkin.current.colors.textSecondary)
    }
}

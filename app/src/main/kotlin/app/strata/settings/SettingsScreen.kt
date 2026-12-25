package app.strata.settings

import app.strata.ui.readingWidth
import androidx.compose.material3.TextButton
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.strata.browser.ViewTuning
import app.strata.feel.FeelSwitch
import app.strata.skin.IconRole
import app.strata.skin.LocalSkin
import app.strata.skin.PackIcon
import app.strata.tools.readUpTo
import app.strata.skin.SkinBackdrop
import app.strata.skin.barTitle
import app.strata.skin.skinCard
import app.strata.skin.skinTopBarColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Strata's settings in one place, grouped as Refile groups its own: how much of the app shows,
 * names and dates, toolbars, the look, and a backup of it all.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(onBack: () -> Unit, onOpenGestures: () -> Unit, onOpenSkins: () -> Unit, onOpenCustomise: () -> Unit = {}, onOpenKeys: () -> Unit = {}) {
    val context = LocalContext.current
    val colors = LocalSkin.current.colors
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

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
                app.strata.browser.TagNames.load(context)
                ViewTuning.load(context, force = true)
                app.strata.skin.CustomIconPacks.refresh()
                app.strata.skin.FolderLooks.touch()
                snackbar.showSnackbar("Restored $count settings")
                // The skin, home and browser read their settings when they are made, so they are made again. Kept as
                // they were they would show the old choices, and write them back over the restored ones.
                (context as? androidx.activity.ComponentActivity)?.viewModelStore?.clear()
                (context as? Activity)?.recreate()
            }.onFailure { snackbar.showSnackbar(it.message ?: "Couldn't read that file") }
        }
    }

    SkinBackdrop {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = colors.text,
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                TopAppBar(
                    colors = skinTopBarColors(),
                    navigationIcon = {
                        IconButton(onClick = onBack) { PackIcon(IconRole.BACK, Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                    },
                    title = { Text(barTitle("Settings")) },
                )
            },
        ) { padding ->
            Column(
                Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).then(Modifier.readingWidth()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Card("Experience", "How much of Strata shows. Switch at any time; nothing is lost.") {
                    for (mode in UserMode.entries) {
                        Row(
                            Modifier.fillMaxWidth().clickable { AppSettings.setMode(context, mode) }.padding(horizontal = 4.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = AppSettings.mode == mode, onClick = null, modifier = Modifier.padding(12.dp))
                            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(mode.label, style = MaterialTheme.typography.bodyLarge)
                                Text(mode.note, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                            }
                        }
                    }
                }

                Card("Names and details", "") {
                    Toggle("Show file extensions", "Off: report.pdf shows as report. Its icon still says what it is.", AppSettings.showExtensions) {
                        AppSettings.setShowExtensions(context, it)
                    }
                    Label("Date format")
                    FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (style in DateStyle.entries) {
                            FilterChip(
                                selected = AppSettings.dateStyle == style,
                                onClick = { AppSettings.setDateStyle(context, style) },
                                label = { Text(style.label) },
                            )
                        }
                    }
                    if (AppSettings.dateStyle == DateStyle.CUSTOM) {
                        var typed by remember { mutableStateOf(AppSettings.datePattern) }
                        var fits by remember { mutableStateOf(true) }
                        androidx.compose.material3.OutlinedTextField(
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
                        color = colors.textSecondary,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    Toggle(
                        "Sizes in 1024s",
                        "As Windows counts: 1 MB is 1,048,576 bytes. Off: as Android counts, 1 MB is 1,000,000. A 64 GB card shows as ${app.strata.settings.Sizes.binary(64_000_000_000)} with this on.",
                        AppSettings.binarySizes,
                    ) { AppSettings.setBinarySizes(context, it) }
                    Toggle("Open at your folders", "Strata starts in the folders you left open instead of Home. Back still goes to Home.", AppSettings.startInFolders) {
                        AppSettings.setStartInFolders(context, it)
                    }
                    Label("Pictures of files")
                    FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Lighter", "Usual", "Sharpest").forEachIndexed { i, name ->
                            FilterChip(selected = AppSettings.pictureQuality == i, onClick = { AppSettings.setPictureQuality(context, i) }, label = { Text(name) })
                        }
                    }
                    val storage = android.os.Environment.getExternalStorageDirectory().path
                    val index = app.strata.browser.SearchIndex
                    Toggle(
                        "Search index",
                        when {
                            !index.on -> "Keeps a list of every file so searches answer at once. Off: each search walks the storage."
                            index.building >= 0 -> "Listing your files… %,d so far.".format(index.building)
                            index.items >= 0 -> "%,d items listed, %s. Made again when Strata is opened after 12 hours; a search still checks the storage itself.".format(
                                index.items, android.text.format.DateUtils.getRelativeTimeSpanString(index.builtAt, System.currentTimeMillis(), android.text.format.DateUtils.MINUTE_IN_MILLIS).toString().lowercase(),
                            )
                            else -> "Keeps a list of every file so searches answer at once."
                        },
                        index.on,
                    ) { index.setOn(context, it, storage) }
                    if (index.on) androidx.compose.material3.TextButton(
                        onClick = { index.rebuild(context, storage) },
                        enabled = index.building < 0,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    ) { Text("List the files again now") }
                    Toggle("Pull down for hidden files", "Pulling a folder down also shows hidden files, or hides them again.", AppSettings.pullShowsHidden) {
                        AppSettings.setPullShowsHidden(context, it)
                    }
                    Toggle("Leave out this year", "Dates from this year show without the year.", AppSettings.hideThisYear) {
                        AppSettings.setHideThisYear(context, it)
                    }
                    Label("Lines for a name")
                    FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (n in 1..3) {
                            FilterChip(
                                selected = ViewTuning.nameLines == n,
                                onClick = { ViewTuning.set(context, lines = n) },
                                label = { Text(if (n == 1) "1 line" else "$n lines") },
                            )
                        }
                    }
                    Toggle("Marks on folders", "The app a folder belongs to, and what it mostly holds", ViewTuning.folderBadges) {
                        ViewTuning.setFolderBadges(context, it)
                    }
                    Toggle("Folders coloured by type", "Downloads green, Pictures blue, Music orange…", ViewTuning.folderTypes) {
                        ViewTuning.setFolderTypes(context, it)
                    }
                }

                Card("Getting around", "") {
                    Toggle("Back goes to the last folder", "Back returns to the folder you were in before. Off: Back goes up to the folder above.", AppSettings.backByHistory) {
                        AppSettings.setBackByHistory(context, it)
                    }
                    Toggle("Select by the icon", "Tap a file's icon to select it, its name to open it.", AppSettings.selectByIcon) {
                        AppSettings.setSelectByIcon(context, it)
                    }
                    Toggle("Mark visited folders", "Folders you opened since Strata started have coloured names.", AppSettings.markVisited) {
                        AppSettings.setMarkVisited(context, it)
                    }
                    Toggle("Press Back twice to leave", "On Home, the first press only says so.", AppSettings.exitTwice) {
                        AppSettings.setExitTwice(context, it)
                    }
                    Toggle("Keep out of recent apps", "Strata isn't shown among recent apps after you leave it.", AppSettings.hideFromRecents) {
                        AppSettings.setHideFromRecents(context, it)
                    }
                }

                Card("Light and dark", "") {
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (choice in DarkChoice.entries) FilterChip(selected = AppSettings.darkChoice == choice, onClick = { AppSettings.setDarkChoice(context, choice) }, label = { Text(choice.label) })
                    }
                    if (AppSettings.darkChoice == DarkChoice.TIMED) {
                        HourRow("Dark from", AppSettings.darkFrom) { AppSettings.setDarkHours(context, it, AppSettings.darkUntil) }
                        HourRow("Light from", AppSettings.darkUntil) { AppSettings.setDarkHours(context, AppSettings.darkFrom, it) }
                    }
                }

                Card("Recycle bin", "What you deleted in the last day always stays, so it can be brought back.") {
                    Text("Keep deleted files for", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = 16.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for ((label, days) in listOf("7 days" to 7, "30 days" to 30, "90 days" to 90, "Until I empty it" to 0)) FilterChip(selected = AppSettings.binDays == days, onClick = { AppSettings.setBinDays(context, days) }, label = { Text(label) })
                    }
                    Text("Most it may hold", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = 16.dp).padding(top = 8.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for ((label, gb) in listOf("No limit" to 0, "1 GB" to 1, "5 GB" to 5, "10 GB" to 10)) FilterChip(selected = AppSettings.binGb == gb, onClick = { AppSettings.setBinGb(context, gb) }, label = { Text(label) })
                    }
                }

                Card("Other apps", "") {
                    var inPicker by remember { mutableStateOf(app.strata.net.ServerDocuments.isOn(context)) }
                    Toggle("Servers in Android's file picker", "Other apps can open files from your saved servers and clouds, and save to them. They only get what you pick.", inPicker) {
                        inPicker = it
                        app.strata.net.ServerDocuments.set(context, it)
                    }
                }

                if (android.os.Build.VERSION.SDK_INT >= 29) Card("New files", "") {
                    Toggle("Tell me about new files", "A quiet notification when another app puts files in these places", app.strata.ops.Arrivals.on) { app.strata.ops.Arrivals.set(context, it) }
                    if (app.strata.ops.Arrivals.on) FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (place in app.strata.ops.ArrivalPlace.entries) FilterChip(selected = place in app.strata.ops.Arrivals.places, onClick = { app.strata.ops.Arrivals.choose(context, place) }, label = { Text(place.label) })
                    }
                }

                Card("Transfers", "Copies, moves and deletes of different files can run side by side. Ones that touch the same files always wait their turn.") {
                    Label("At once")
                    FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (n in 1..4) {
                            FilterChip(
                                selected = AppSettings.transfersAtOnce == n,
                                onClick = { AppSettings.setTransfersAtOnce(context, n) },
                                label = { Text(if (n == 1) "One at a time" else "$n") },
                            )
                        }
                    }
                    app.strata.ops.ScreenOffCard(Modifier.padding(horizontal = 4.dp, vertical = 8.dp))
                }
                Card("Toolbars and panels", "") {
                    Link(
                        "Customise",
                        if (Customise.isDefault) "Title-bar shortcuts, round button or bottom toolbar, swipes, side panel"
                        else "Changed from the usual layout",
                        Icons.Filled.Dashboard,
                        onOpenCustomise,
                    )
                }

                Card("Look and feel", "") {
                    Link("Skins", "Colours, glass, icons and fonts", Icons.Filled.Palette, onOpenSkins)
                    var icons by remember { mutableStateOf(false) }
                    if (icons) AppIconDialog { icons = false }
                    Link("App icon", "Eight looks for the home screen", Icons.Filled.Apps) { icons = true }
                    Link("Gestures and touch", "Vibration, swipes, dragging and pinching", Icons.Filled.TouchApp, onOpenGestures)
                }

                Card("Security", "Strata asks for your fingerprint, face or screen lock, or for a PIN of its own.") {
                    val activity = context as? Activity
                    var newPin by remember { mutableStateOf(false) }
                    // What to do once Strata's PIN has been typed.
                    var afterPin by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
                    fun say(text: String) { scope.launch { snackbar.showSnackbar(text) } }
                    if (newPin && activity != null) NewPinDialog(onDismiss = { newPin = false }) { AppLock.usePin(activity, it); newPin = false; say("Strata now opens with its own PIN") }
                    afterPin?.let { (title, then) -> CheckPinDialog(title, onDismiss = { afterPin = null }) { afterPin = null; then() } }
                    Toggle(
                        "App lock",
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
                        FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = !AppLock.ownPin, enabled = !AppLock.ownPin || AppLock.canLock(context), label = { Text("The phone's lock") },
                                onClick = { if (AppLock.ownPin) afterPin = "Use the phone's lock" to { AppLock.dropPin(activity, stayLocked = true); say("Strata opens with the phone's lock") } },
                            )
                            FilterChip(
                                selected = AppLock.ownPin, label = { Text(if (AppLock.ownPin) "Change Strata's PIN" else "Its own PIN") },
                                onClick = { if (AppLock.ownPin) afterPin = "Change the PIN" to { newPin = true } else AppLock.prove(activity, "Confirm to set a PIN") { newPin = true } },
                            )
                        }
                    }
                    var peopleKeys by remember { mutableStateOf(false) }
                    if (peopleKeys) app.strata.tools.PeopleKeysDialog { peopleKeys = false }
                    Link("Keys for sharing files", "Lock files so that only a person you choose can open them", Icons.Filled.Key) { peopleKeys = true }
                    Link("Signing keys", "Keys for signing APKs: make, bring in, export", Icons.Filled.Key, onOpenKeys)
                    if (AppLock.enabled) {
                        Label("Lock again")
                        FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (d in LockDelay.entries) {
                                FilterChip(selected = AppLock.delay == d, onClick = { AppLock.setDelay(context, d) }, label = { Text(d.label) })
                            }
                        }
                    }
                }

                Card("Scheduled tasks", "Copying, moving and archiving that runs by itself. Tasker, MacroDroid and similar apps can run these too: look for Strata among their plug-ins.") {
                    var adding by remember { mutableStateOf(false) }
                    if (adding) app.strata.ops.TaskDialog("", onDismiss = { adding = false }, onDone = { adding = false; scope.launch { snackbar.showSnackbar(it) } })
                    LaunchedEffect(Unit) { app.strata.ops.SyncSchedules.load(context) }
                    val syncs = app.strata.ops.SyncSchedules.all
                    if (syncs.isEmpty()) {
                        Text("None yet.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                    }
                    for (sync in syncs) {
                        var busy by remember(sync.id) { mutableStateOf(false) }
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                            Text(sync.title, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                buildString {
                                    append(app.strata.ops.SYNC_REPEATS.firstOrNull { it.second == sync.everyHours }?.first ?: "Every ${sync.everyHours} hours")
                                    append(" · ").append(sync.what)
                                    if (sync.wifiOnly) append(" · Wi-Fi")
                                    if (sync.chargingOnly) append(" · charging")
                                    append("\n")
                                    append(
                                        if (sync.lastRun > 0) "Last run ${if (System.currentTimeMillis() - sync.lastRun < 60_000) "just now" else android.text.format.DateUtils.getRelativeTimeSpanString(sync.lastRun)}: ${sync.lastResult}"
                                        else "Not run by itself yet",
                                    )
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row {
                                TextButton(enabled = !busy, onClick = {
                                    busy = true
                                    scope.launch {
                                        val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { app.strata.ops.SyncSchedules.run(context, sync) }
                                        busy = false
                                        snackbar.showSnackbar(result)
                                    }
                                }) { Text(if (busy) "Working…" else "Run now") }
                                TextButton(onClick = { app.strata.ops.SyncSchedules.remove(context, sync) }) { Text("Stop") }
                            }
                        }
                    }
                    TextButton(onClick = { adding = true }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Add a task") }
                }

                Card("Backup and restore", "Keeps the look, your own skins and icon packs, layouts, menus, bookmarks and sorting in one file.") {
                    Toggle("Weekly copy", if (OwnBackups.on) "The last ${OwnBackups.MOST} are kept in ${OwnBackups.FOLDER}" else "Saves the settings by itself once a week, when you open Strata", OwnBackups.on) { OwnBackups.set(context, it) }
                    Link("Save settings to a file…", "Never included: AI keys, the vault, servers and their passwords, scheduled tasks", null) {
                        exporter.launch("Strata settings " + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) + ".json")
                    }
                    Link("Restore from a file…", "Replaces the settings the file holds", null) {
                        restorer.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
                    }
                }

                Card("Features", "Switch off what you don't use, and it is gone from Home, the side panel and the menus. A viewer that is off hands its files to another app.") {
                    var choosing by remember { mutableStateOf(false) }
                    val offNow = Features.off.size
                    Link(
                        if (choosing) "Hide the list" else "Choose features",
                        if (offNow == 0) "All ${Feature.entries.size} are on" else "$offNow of ${Feature.entries.size} switched off",
                        null,
                    ) { choosing = !choosing }
                    if (choosing) for ((group, features) in Feature.entries.groupBy { it.group }) {
                        Text(
                            group, style = MaterialTheme.typography.labelLarge, color = LocalSkin.current.colors.textSecondary,
                            modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 2.dp),
                        )
                        for (feature in features) {
                            Toggle(feature.label, feature.note, Features.on(feature)) { Features.set(context, feature, it) }
                        }
                    }
                }

                Card("About", "") {
                    val version = runCatching {
                        context.packageManager.getPackageInfo(context.packageName, 0).versionName
                    }.getOrNull() ?: ""
                    Text("Strata $version", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = 16.dp))
                    Link("Look for updates", if (Updates.checking) "Looking…" else Updates.said ?: "Gets the newest Strata and installs it", null) { Updates.look(context, asked = true) }
                    var daily by remember { mutableStateOf(Updates.byItself(context)) }
                    Toggle("Look by itself", "Once a day, when Strata opens. Nothing about you or this phone is sent.", daily) {
                        daily = it
                        Updates.setByItself(context, it)
                    }
                    Link("Open-source licences", "The libraries, icon sets and fonts Strata is built with", null) { app.strata.shell.ShellNav.licences() }
                }
                Spacer(Modifier.size(24.dp))
            }
        }
    }
}

@Composable
private fun Card(title: String, detail: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().skinCard().padding(vertical = 12.dp)) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodyMedium, color = LocalSkin.current.colors.textSecondary)
        }
        content()
    }
}

@Composable
private fun Label(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = LocalSkin.current.colors.textSecondary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 2.dp),
    )
}

@Composable
private fun HourRow(label: String, hour: Int, onChange: (Int) -> Unit) = Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
    TextButton(onClick = { onChange(hour - 1) }) { Text("Earlier") }
    Text("%02d:00".format(hour), style = MaterialTheme.typography.titleMedium)
    TextButton(onClick = { onChange(hour + 1) }) { Text("Later") }
}

@Composable
private fun Toggle(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    // The whole row turns it, not only the small switch at its end.
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodySmall, color = LocalSkin.current.colors.textSecondary)
        }
        FeelSwitch(checked = checked, onCheckedChange = onChange, label = title, modifier = Modifier.padding(start = 12.dp))
    }
}

@Composable
private fun Link(title: String, detail: String, icon: ImageVector?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = LocalSkin.current.colors.accent, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(16.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = LocalSkin.current.colors.textSecondary)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = LocalSkin.current.colors.textSecondary)
    }
}

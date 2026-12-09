package app.strata.tools

import app.strata.skin.IconRole
import app.strata.skin.PackIcon
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import android.text.format.DateFormat
import android.text.format.Formatter
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.pm.PackageInfoCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.strata.browser.selectedLook
import app.strata.browser.shareFiles
import app.strata.feel.FastScroller
import app.strata.feel.LocalHaptics
import app.strata.motion.LoadingRows
import app.strata.motion.MovingDialog
import app.strata.ops.Operations
import app.strata.skin.Joined
import app.strata.skin.LocalSkin
import app.strata.skin.barTextButtonColors
import app.strata.skin.joinedRow
import app.strata.vfs.FileEntry
import app.strata.vfs.Progress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** One installed app, as the list shows it. */
private class AppRow(
    val label: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val system: Boolean,
    /** The app's own package files, without its data. */
    val bytes: Long,
    val base: String,
    /** The extra APK files of an app delivered in parts. */
    val splits: List<String>,
    val updated: Long,
)

private enum class AppSort(val label: String) { NAME("By name"), SIZE("By size"), UPDATED("By last update") }

private enum class AppFilter(val label: String) { YOURS("Installed by you"), SYSTEM("System"), ALL("All") }

private fun loadApps(context: Context): List<AppRow> {
    val pm = context.packageManager
    @Suppress("DEPRECATION")
    return pm.getInstalledPackages(0).mapNotNull { info ->
        val app = info.applicationInfo ?: return@mapNotNull null
        val base = app.publicSourceDir ?: app.sourceDir ?: return@mapNotNull null
        val splits = app.splitPublicSourceDirs?.toList().orEmpty()
        AppRow(
            label = runCatching { app.loadLabel(pm).toString() }.getOrDefault(info.packageName).ifBlank { info.packageName },
            packageName = info.packageName,
            versionName = info.versionName.orEmpty(),
            versionCode = PackageInfoCompat.getLongVersionCode(info),
            system = app.flags and ApplicationInfo.FLAG_SYSTEM != 0,
            bytes = File(base).length() + splits.sumOf { File(it).length() },
            base = base,
            splits = splits,
            updated = info.lastUpdateTime,
        )
    }
}

private val appIcons = LruCache<String, ImageBitmap>(160)

@Composable
private fun AppIcon(packageName: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val icon by produceState<ImageBitmap?>(appIcons.get(packageName), packageName) {
        if (value == null) {
            value = withContext(Dispatchers.IO) {
                runCatching { context.packageManager.getApplicationIcon(packageName).toBitmap(96, 96).asImageBitmap() }.getOrNull()
            }?.also { appIcons.put(packageName, it) }
        }
    }
    val shown = icon
    if (shown != null) {
        Image(shown, contentDescription = null, modifier = modifier)
    } else {
        Box(modifier.clip(CircleShape))
    }
}

/** Where app backups go: a folder of Strata's own on the phone's storage. */
private fun backupFolder(): File = File(Environment.getExternalStorageDirectory(), "Strata/Apps")

private fun safeName(text: String): String = text.map { if (it in "/\\:*?\"<>|" || it.code < 32) '_' else it }.joinToString("").trim().ifEmpty { "app" }

private fun freeFile(dir: File, name: String, ending: String): File {
    var file = File(dir, "$name.$ending")
    var n = 2
    while (file.exists()) file = File(dir, "$name (${n++}).$ending")
    return file
}

/**
 * Copies the package files of [apps] into the backup folder. An app in one file becomes an .apk;
 * an app delivered in parts becomes an .apks bundle, which Strata's own installer can put back.
 */
private fun backUp(context: Context, apps: List<AppRow>) {
    if (apps.isEmpty()) return
    val folder = backupFolder()
    val title = if (apps.size == 1) "Backing up ${apps[0].label}" else "Backing up ${apps.size} apps"
    Operations.enqueue(context.applicationContext, title) {
        withContext(Dispatchers.IO) {
            folder.mkdirs()
            val total = apps.sumOf { it.bytes }
            var done = 0L
            var saved = 0
            val failed = ArrayList<String>()
            val buffer = ByteArray(256 * 1024)
            fun pour(from: String, into: OutputStream, name: String) {
                File(from).inputStream().use { input ->
                    while (true) {
                        ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        into.write(buffer, 0, n)
                        done += n
                        report(Progress(saved, apps.size, done, total, name))
                    }
                }
            }
            for (app in apps) {
                ensureActive()
                val name = safeName("${app.label} ${app.versionName}".trim())
                val out = freeFile(folder, name, if (app.splits.isEmpty()) "apk" else "apks")
                try {
                    if (app.splits.isEmpty()) {
                        out.outputStream().use { pour(app.base, it, app.label) }
                    } else {
                        ZipOutputStream(out.outputStream().buffered()).use { zip ->
                            // APK files are compressed already.
                            zip.setLevel(Deflater.NO_COMPRESSION)
                            for (part in listOf(app.base) + app.splits) {
                                zip.putNextEntry(ZipEntry(File(part).name))
                                pour(part, zip, app.label)
                                zip.closeEntry()
                            }
                        }
                    }
                    saved++
                } catch (e: java.io.IOException) {
                    out.delete()
                    failed += app.label
                }
            }
            buildString {
                append(if (saved == 1) "1 app saved" else "$saved apps saved")
                append(" in Strata/Apps")
                if (failed.isNotEmpty()) append(". Couldn't save: ${failed.take(3).joinToString()}")
            }
        }
    }
}

/**
 * The apps on this phone: find one, open it, see its package, save a copy of it, or remove it.
 * Long-press to pick several and back them all up at once.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppsScreen(
    onBack: () -> Unit,
    /** Opens an app's package file on the APK screen, or in the archive browser. */
    onOpenApk: (String) -> Unit,
    onExplore: (String) -> Unit,
    onShowFolder: (String) -> Unit,
) {
    val active = LocalSkin.current
    val colors = active.colors
    val context = LocalContext.current
    val haptics = LocalHaptics.current
    val snackbar = remember { SnackbarHostState() }
    var apps by remember { mutableStateOf<List<AppRow>?>(null) }
    var loads by remember { mutableIntStateOf(0) }
    var filter by rememberSaveable { mutableStateOf(AppFilter.YOURS) }
    var sort by rememberSaveable { mutableStateOf(AppSort.NAME) }
    var query by rememberSaveable { mutableStateOf("") }
    var sortMenu by remember { mutableStateOf(false) }
    var selection by remember { mutableStateOf(emptySet<String>()) }
    var opened by remember { mutableStateOf<AppRow?>(null) }
    val list = rememberLazyListState()

    LaunchedEffect(loads) { apps = withContext(Dispatchers.IO) { loadApps(context) } }
    // An app may have been removed while Android's own screen was in front.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { loads++ }
    LaunchedEffect(Unit) { Operations.finished.collect { snackbar.showSnackbar(it) } }
    BackHandler(enabled = selection.isNotEmpty()) { selection = emptySet() }

    val shown = remember(apps, filter, sort, query) {
        val wanted = query.trim()
        apps.orEmpty()
            .filter {
                when (filter) {
                    AppFilter.YOURS -> !it.system
                    AppFilter.SYSTEM -> it.system
                    AppFilter.ALL -> true
                }
            }
            .filter { wanted.isEmpty() || it.label.contains(wanted, ignoreCase = true) || it.packageName.contains(wanted, ignoreCase = true) }
            .sortedWith(
                when (sort) {
                    AppSort.NAME -> compareBy<AppRow, String>(String.CASE_INSENSITIVE_ORDER) { it.label }
                    AppSort.SIZE -> compareByDescending<AppRow> { it.bytes }
                    AppSort.UPDATED -> compareByDescending<AppRow> { it.updated }
                },
            )
    }
    val picking = selection.isNotEmpty()

    ToolScaffold(
        title = if (picking) "${selection.size} selected" else "Installed apps",
        subtitle = if (picking || apps == null) null else "${shown.size} apps · ${Formatter.formatShortFileSize(context, shown.sumOf { it.bytes })}",
        onBack = { if (picking) selection = emptySet() else onBack() },
        snackbar = snackbar,
        actions = {
            if (picking) {
                IconButton(onClick = { haptics.tick(); selection = shown.map { it.packageName }.toSet() }) {
                    PackIcon(IconRole.SELECT_ALL, Icons.Filled.SelectAll, contentDescription = "Select all")
                }
                TextButton(
                    colors = barTextButtonColors(),
                    onClick = {
                        backUp(context, shown.filter { it.packageName in selection })
                        selection = emptySet()
                    },
                ) { Text("Back up") }
            } else {
                IconButton(onClick = { sortMenu = true }) { PackIcon(IconRole.SORT, Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort") }
                DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                    for (choice in AppSort.entries) {
                        DropdownMenuItem(
                            text = { Text(choice.label, fontWeight = if (choice == sort) FontWeight.SemiBold else null) },
                            onClick = { sort = choice; sortMenu = false },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Open the backup folder") },
                        onClick = { sortMenu = false; backupFolder().mkdirs(); onShowFolder(backupFolder().absolutePath) },
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).imePadding()) {
            if (apps == null) {
                LoadingRows(Modifier.fillMaxSize())
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    state = list,
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(Joined.Gap),
                ) {
                    item(key = "\u0000find") {
                        Column(Modifier.padding(bottom = 8.dp)) {
                            OutlinedTextField(
                                value = query,
                                onValueChange = { query = it },
                                singleLine = true,
                                placeholder = { Text("Find an app") },
                                shape = RoundedCornerShape(50),
                                trailingIcon = if (query.isEmpty()) null else ({
                                    IconButton(onClick = { query = "" }) { PackIcon(IconRole.CLOSE, Icons.Filled.Close, contentDescription = "Clear") }
                                }),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(
                                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                for (choice in AppFilter.entries) {
                                    FilterChip(
                                        selected = filter == choice,
                                        onClick = { haptics.tick(); filter = choice; selection = emptySet() },
                                        label = { Text(choice.label) },
                                        shape = RoundedCornerShape(50),
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = colors.accent.copy(alpha = 0.18f),
                                            selectedLabelColor = colors.text,
                                            labelColor = colors.textSecondary,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                    if (shown.isEmpty()) {
                        item(key = "\u0000none") {
                            Text("No app fits.", color = colors.textSecondary, modifier = Modifier.padding(16.dp))
                        }
                    }
                    itemsIndexed(shown, key = { _, app -> app.packageName }) { index, app ->
                        val shape = Joined.shape(index, shown.size, active.skin.shape.card)
                        val selected = app.packageName in selection
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .joinedRow(shape)
                                .selectedLook(selected, shape)
                                .combinedClickable(
                                    onClick = {
                                        if (picking) {
                                            haptics.tick()
                                            selection = if (selected) selection - app.packageName else selection + app.packageName
                                        } else {
                                            opened = app
                                        }
                                    },
                                    onLongClick = {
                                        haptics.longPress()
                                        selection = if (selected) selection - app.packageName else selection + app.packageName
                                    },
                                )
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AppIcon(app.packageName, Modifier.size(40.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(app.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    listOf(app.versionName, Formatter.formatShortFileSize(context, app.bytes)).filter { it.isNotEmpty() }.joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    app.packageName,
                                    style = MaterialTheme.typography.labelSmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                FastScroller(
                    count = shown.size + 1,
                    first = { list.firstVisibleItemIndex },
                    visible = { list.layoutInfo.visibleItemsInfo.size },
                    moving = list.isScrollInProgress,
                    topRoom = 0.dp,
                    bottomRoom = 0.dp,
                    label = { index ->
                        val app = shown.getOrNull((index - 1).coerceAtLeast(0))
                        when {
                            app == null -> ""
                            sort == AppSort.NAME -> app.label.take(1).uppercase()
                            sort == AppSort.SIZE -> Formatter.formatShortFileSize(context, app.bytes)
                            else -> DateFormat.getMediumDateFormat(context).format(java.util.Date(app.updated))
                        }
                    },
                    scrollTo = { index -> list.scrollToItem(index) },
                )
            }
        }
    }

    opened?.let { app ->
        AppDialog(
            app = app,
            onDismiss = { opened = null },
            onDetails = { opened = null; onOpenApk(app.base) },
            onExplore = if (Operations.fs.needsCopyToOpen(app.base)) null else ({ opened = null; onExplore(app.base) }),
            onBackUp = { opened = null; backUp(context, listOf(app)) },
        )
    }
}

@Composable
private fun AppDialog(app: AppRow, onDismiss: () -> Unit, onDetails: () -> Unit, onExplore: (() -> Unit)?, onBackUp: () -> Unit) {
    val colors = LocalSkin.current.colors
    val context = LocalContext.current
    val launch = remember(app.packageName) { context.packageManager.getLaunchIntentForPackage(app.packageName) }
    fun start(intent: Intent) {
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        onDismiss()
    }
    MovingDialog(
        onDismissRequest = onDismiss,
        icon = { AppIcon(app.packageName, Modifier.size(48.dp)) },
        title = { Text(app.label, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(app.packageName, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, color = colors.textSecondary)
                Text(
                    buildString {
                        append("Version ${app.versionName.ifEmpty { "?" }} (${app.versionCode})")
                        append(" · ${Formatter.formatShortFileSize(context, app.bytes)}")
                        if (app.splits.isNotEmpty()) append(" in ${app.splits.size + 1} files")
                        append("\nUpdated ${DateFormat.getMediumDateFormat(context).format(java.util.Date(app.updated))}")
                        if (app.system) append(" · System app")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
                )
                if (launch != null) Choice("Open") { start(launch) }
                Choice("Back up to Strata/Apps", onClick = onBackUp)
                Choice("Package details", onClick = onDetails)
                if (onExplore != null) Choice("Explore contents", onClick = onExplore)
                Choice("Share the app file") {
                    val file = File(app.base)
                    shareFiles(context, listOf(FileEntry(file.path, "${safeName(app.label)}.apk", isDirectory = false, size = file.length(), lastModified = app.updated)))
                    onDismiss()
                }
                Choice("App settings") {
                    start(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.packageName}")))
                }
                // Android asks before it removes anything. System apps can only be switched off, in App settings.
                if (!app.system) {
                    Choice("Uninstall", color = colors.error) {
                        start(Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.packageName}")))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun Choice(label: String, color: androidx.compose.ui.graphics.Color? = null, onClick: () -> Unit) {
    Text(
        label,
        style = MaterialTheme.typography.bodyLarge,
        color = color ?: LocalSkin.current.colors.text,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 12.dp),
    )
}

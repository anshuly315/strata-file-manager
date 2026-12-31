package app.strata

import androidx.compose.runtime.Composable
import app.strata.motion.BackOnlyWhen
import app.strata.motion.BackPeek
import app.strata.motion.CardGround
import app.strata.motion.LeaveSwipe
import app.strata.motion.LocalWayOut
import app.strata.motion.asCard
import app.strata.motion.cardSwitch
import app.strata.motion.rememberPages
import app.strata.vfs.FileEntry
import app.strata.ops.Operations
import app.strata.tools.VideoScreen
import app.strata.tools.PdfScreen
import app.strata.tools.TreeScreen
import app.strata.tools.MarkdownScreen
import app.strata.tools.FontScreen
import app.strata.tools.HexScreen
import app.strata.tools.SqliteScreen
import app.strata.tools.CsvScreen
import app.strata.tools.BigTextScreen
import app.strata.tools.CompareScreen
import app.strata.tools.Tools
import app.strata.tools.PhotoScreen
import app.strata.tools.EditorScreen
import app.strata.tools.BuiltIn
import app.strata.tools.ArchiveScreen
import app.strata.tools.ApkScreen
import app.strata.tools.AppsScreen
import app.strata.tools.AnalyzerScreen
import app.strata.browser.EXTRA_FOLDER
import android.content.Intent
import kotlinx.coroutines.flow.MutableStateFlow
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.strata.browser.BrowserScreen
import app.strata.browser.BrowserViewModel
import app.strata.browser.TrashScreen
import app.strata.elevated.Elevated
import app.strata.elevated.ElevatedScreen
import app.strata.feel.FeelScreen
import app.strata.feel.FeelStore
import app.strata.feel.ProvideFeel
import app.strata.home.FilesScreen
import app.strata.home.FilesView
import app.strata.home.HomeScreen
import app.strata.home.HomeViewModel
import app.strata.motion.LocalMotion
import app.strata.net.Net
import app.strata.net.NetworkScreen
import app.strata.vault.VaultScreen
import app.strata.motion.screenSwitch
import app.strata.motion.BackSwipe
import app.strata.motion.followsBackSwipe
import app.strata.skin.LocalSkin
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import app.strata.skin.FolderColors
import app.strata.skin.LocalFolderColors
import app.strata.skin.SkinStore
import app.strata.skin.toColor
import app.strata.skin.SkinTheme
import app.strata.skin.SkinsScreen
import app.strata.ui.PermissionGate

private enum class Screen { SOURCE, KEYS, CUSTOMISE, SETTINGS, SETTINGS_PAGE, HOME, FILES, BROWSER, SKINS, TRASH, ELEVATED, NETWORK, FEEL, APPS, ANALYZER, ARCHIVE, EDITOR, APK, PHOTO, VIDEO, VAULT, TRANSFERS, PDF, HEX, DATABASE, TABLE, BIGTEXT, COMPARE, TREE, MARKDOWN, FONT, HTML, AUDIO, EPUB, COMIC, TERMINAL, SSH, LOGCAT, LICENCES;

    companion object {
        /** Screens that need nothing but their own name to be drawn, so a back swipe can show them behind another. */
        val SHOWN_BEHIND = setOf(HOME, BROWSER, SETTINGS)
    }
}

class StrataActivity : ComponentActivity() {
    /** The folder a home-screen shortcut asked for, until the screen has opened it. */
    private val askedFolder = MutableStateFlow<String?>(null)

    override fun onStart() {
        super.onStart()
        app.strata.settings.AppLock.onStart(this)
    }

    override fun onStop() {
        super.onStop()
        app.strata.settings.AppLock.onStop()
    }

    @Deprecated("Only the screen-lock check before Android 11 answers here")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (!app.strata.settings.AppLock.onActivityResult(requestCode, resultCode)) super.onActivityResult(requestCode, resultCode, data)
    }

    /** Keys nothing on the screen wanted: Ctrl+C, F2 and the like in the file list. */
    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean =
        (!app.strata.settings.AppLock.locked && app.strata.browser.Shortcuts.onKey(event)) || super.onKeyDown(keyCode, event)

    override fun onProvideKeyboardShortcuts(data: MutableList<android.view.KeyboardShortcutGroup>, menu: android.view.Menu?, deviceId: Int) {
        super.onProvideKeyboardShortcuts(data, menu, deviceId)
        data.add(app.strata.browser.Shortcuts.list())
    }

    /** Holding the Quick Settings tile asks for the share page. */
    private fun wantsShare(intent: Intent?) {
        if (intent?.action == android.service.quicksettings.TileService.ACTION_QS_TILE_PREFERENCES) Net.pendingShare.value = true
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        wantsShare(intent)
        intent.getStringExtra(EXTRA_FOLDER)?.let { askedFolder.value = it }
        wantsBin(intent)
        wantsFile(intent)
    }

    /** The file a widget asked for. */
    private val askedFile = MutableStateFlow<String?>(null)
    private fun wantsFile(intent: Intent?) {
        val path = intent?.getStringExtra(app.strata.browser.EXTRA_FILE) ?: return
        // Any app can start this screen, so only requests carrying the widgets' secret are followed.
        if (intent.getStringExtra(app.strata.browser.EXTRA_KEY) == app.strata.widget.WidgetData.key(this)) askedFile.value = path
    }

    /** The app icon's menu asked for the recycle bin. */
    private val askedBin = MutableStateFlow(false)
    private fun wantsBin(intent: Intent?) { if (intent?.action == app.strata.browser.ACTION_BIN) askedBin.value = true }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app.strata.ScreenReaderPlace.watch(this)
        // Transfers that were running when Strata last stopped show as interrupted from now on.
        app.strata.ops.TransferLog.open(applicationContext)
        app.strata.ops.ChangeLog.open(applicationContext)
        app.strata.browser.ViewTuning.load(this)
        app.strata.settings.AppSettings.load(this)
        app.strata.settings.Features.load(this)
        app.strata.browser.TagNames.load(this)
        app.strata.settings.OwnBackups.keep(applicationContext)
        app.strata.ops.Arrivals.load(applicationContext)
        app.strata.settings.AppLock.load(this)
        app.strata.settings.AppSettings.applyRecents(this)
        app.strata.settings.Customise.load(this)
        // Only a fresh start follows the shortcut; coming back after a turn of the phone stays where it was.
        if (savedInstanceState == null) wantsShare(intent)
        if (savedInstanceState == null) intent?.getStringExtra(EXTRA_FOLDER)?.let { askedFolder.value = it }
        if (savedInstanceState == null) wantsBin(intent)
        if (savedInstanceState == null) wantsFile(intent)
        Thread { app.strata.settings.AppIcon.moveShortcuts(applicationContext); app.strata.browser.setIconMenu(applicationContext) }.start()
        enableEdgeToEdge()
        val store = SkinStore(applicationContext)
        val prefs = Prefs(applicationContext)
        Elevated.init(applicationContext)
        Net.init(applicationContext)
        FeelStore.init(applicationContext)
        // Files unpacked from archives for a look, left from last time.
        Thread { java.io.File(cacheDir, app.strata.tools.PEEK_DIR).deleteRecursively() }.start()
        // Files opened from an encrypted folder last time, if Strata ended before it was locked.
        if (app.strata.net.Unlocked.open.isEmpty()) app.strata.net.Unlocked.sweep(this)
        setContent {
            val daySkin by store.current.collectAsStateWithLifecycle()
            val nightSkin by store.night.collectAsStateWithLifecycle()
            val systemDark = app.strata.settings.wantsDark()
            // Dark mode can have a skin of its own.
            val skin = if (systemDark) nightSkin ?: daySkin else daySkin
            val dark = skin.isDark(systemDark)
            // Keep status and navigation bar icons readable on the skin's background.
            DisposableEffect(dark) {
                val transparent = android.graphics.Color.TRANSPARENT
                val style = if (dark) SystemBarStyle.dark(transparent) else SystemBarStyle.light(transparent, transparent)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose {}
            }
            val tweaks by store.tweaks.collectAsStateWithLifecycle()
            val look = remember(skin, tweaks) { tweaks.applyTo(skin) }
            val folderHexes by store.folderColors.collectAsStateWithLifecycle()
            val folderColors = remember(tweaks.folder, folderHexes) {
                FolderColors(
                    all = tweaks.folder?.toColor(),
                    byPath = folderHexes.mapValues { it.value.toColor() },
                    hexes = folderHexes,
                    set = store::setFolderColor,
                )
            }
            SkinTheme(look, tweaks.motion, tweaks.accent, tweaks.trueBlack) {
              CompositionLocalProvider(LocalFolderColors provides folderColors) {
               // App lock covers everything until the phone's lock is passed (see AppLock).
               app.strata.settings.AppLockCover(this@StrataActivity)
               // A device asking to reach the phone while sharing is on is answered from any screen.
               app.strata.net.ShareAskDialog()
               app.strata.tools.CastDialog()
               ProvideFeel {
                // The screens opened on top of home, newest last. Back closes the newest.
                var stack by rememberSaveable {
                    mutableStateOf(if (app.strata.settings.AppSettings.startInFolders) listOf(Screen.HOME.name, Screen.BROWSER.name) else listOf(Screen.HOME.name))
                }
                var files by rememberSaveable { mutableStateOf(FilesView.RECENT) }
                var sourceLabel by rememberSaveable { mutableStateOf("") }
                var sourcePath by rememberSaveable { mutableStateOf("") }
                // The file open in one of Strata's own viewers.
                var toolPath by rememberSaveable { mutableStateOf("") }
                // Installed apps was opened from Clean up, for the unused ones.
                var unusedApps by rememberSaveable { mutableStateOf(false) }
                // The second of two files being compared; the first is toolPath.
                var comparePath by rememberSaveable { mutableStateOf("") }
                // The archive browser and the APK screen keep paths of their own, since one can open the other.
                var archivePath by rememberSaveable { mutableStateOf("") }
                var apkPath by rememberSaveable { mutableStateOf("") }
                var analyzePath by rememberSaveable { mutableStateOf("") }
                // What the browser picked to send to a nearby device; empty when nearby sharing was opened to receive.
                // Files picked in the browser to move into the vault.
                var vaultPaths by rememberSaveable { mutableStateOf(listOf<String>()) }
                // The part of Settings open as a page, and the row on it that the settings search was asked for.
                var settingsPage by rememberSaveable { mutableStateOf(app.strata.settings.SettingsGroup.LOOK) }
                var settingsSpot by rememberSaveable { mutableStateOf("") }
                // Keeps what is typed and scrolled in Settings while a screen opened from there is on top.
                val settingsKept = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
                var forward by remember { mutableStateOf(true) }
                fun go(screen: Screen) {
                    forward = true
                    stack = stack - screen.name + screen.name
                }
                fun back() {
                    forward = false
                    if (stack.size > 1) stack = stack.dropLast(1)
                }
                // Left by Back, Settings starts at the top the next time.
                fun leaveSettings() {
                    back()
                    settingsKept.removeState("first")
                }
                val settingsDoors = remember {
                    app.strata.settings.SettingsDoors(
                        gestures = { go(Screen.FEEL) }, skins = { go(Screen.SKINS) }, customise = { go(Screen.CUSTOMISE) }, keys = { go(Screen.KEYS) },
                    )
                }
                fun openTool(tool: BuiltIn, path: String) {
                    when (tool) {
                        BuiltIn.ARCHIVE -> archivePath = path
                        BuiltIn.APK -> apkPath = path
                        else -> toolPath = path
                    }
                    go(
                        when (tool) {
                            BuiltIn.ARCHIVE -> Screen.ARCHIVE
                            BuiltIn.EDITOR -> Screen.EDITOR
                            BuiltIn.APK -> Screen.APK
                            BuiltIn.PHOTO -> Screen.PHOTO
                            BuiltIn.VIDEO -> Screen.VIDEO
                            BuiltIn.PDF -> Screen.PDF
                            BuiltIn.HEX -> Screen.HEX
                            BuiltIn.DATABASE -> Screen.DATABASE
                            BuiltIn.TABLE -> Screen.TABLE
                            BuiltIn.BIGTEXT -> Screen.BIGTEXT
                            BuiltIn.TREE -> Screen.TREE
                            BuiltIn.MARKDOWN -> Screen.MARKDOWN
                            BuiltIn.FONT -> Screen.FONT
                            BuiltIn.HTML -> Screen.HTML
                            BuiltIn.AUDIO -> Screen.AUDIO
                            BuiltIn.EPUB -> Screen.EPUB
                            BuiltIn.COMIC -> Screen.COMIC
                        },
                    )
                }
                // A tap on a file: Strata's own screen if it has one for that kind, else false for "another app".
                fun openBuiltIn(entry: FileEntry): Boolean {
                    val tool = Tools.builtInFor(entry) ?: return false
                    // Archives and videos are read straight from the file, so those behind the helper or on the network go elsewhere.
                    if ((tool == BuiltIn.ARCHIVE || tool == BuiltIn.VIDEO) && Operations.fs.needsCopyToOpen(entry.path)) return false
                    openTool(tool, entry.path)
                    return true
                }
                PermissionGate {
                    val vm: BrowserViewModel = viewModel()
                    val home: HomeViewModel = viewModel()
                    val motion = LocalMotion.current
                    AskForNotifications(prefs)
                    LaunchedEffect(Unit) {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { app.strata.skin.PackPictures.keep(applicationContext) } }
                        app.strata.ops.SyncSchedules.restore(applicationContext)
                        app.strata.settings.Updates.lookNowAndThen(applicationContext)
                    }
                    if (!app.strata.settings.AppLock.locked) app.strata.settings.UpdateDialog()
                    // Terminal, Logcat and Licences can be asked for from any screen.
                    var terminalDir by rememberSaveable { mutableStateOf("/storage/emulated/0") }
                    var sshServer by rememberSaveable { mutableStateOf("") }
                    val shellAsk = app.strata.shell.ShellNav.ask
                    LaunchedEffect(shellAsk) {
                        val ask = shellAsk ?: return@LaunchedEffect
                        app.strata.shell.ShellNav.ask = null
                        when (ask.kind) {
                            app.strata.shell.ShellNav.Kind.TERMINAL -> { ask.dir?.let { terminalDir = it }; go(Screen.TERMINAL) }
                            app.strata.shell.ShellNav.Kind.SSH -> { sshServer = ask.dir.orEmpty(); go(Screen.SSH) }
                            app.strata.shell.ShellNav.Kind.LOGCAT -> go(Screen.LOGCAT)
                            app.strata.shell.ShellNav.Kind.LICENCES -> go(Screen.LICENCES)
                        }
                    }
                    val shareAsked by Net.pendingShare.collectAsStateWithLifecycle()
                    LaunchedEffect(shareAsked) { if (shareAsked && stack.last() != Screen.NETWORK.name) go(Screen.NETWORK) }
                    val binAsked by askedBin.collectAsStateWithLifecycle()
                    LaunchedEffect(binAsked) { if (binAsked) { askedBin.value = false; go(Screen.TRASH) } }
                    val asked by askedFolder.collectAsStateWithLifecycle()
                    LaunchedEffect(asked) {
                        asked?.let { folder ->
                            askedFolder.value = null
                            vm.enter(folder)
                            go(Screen.BROWSER)
                        }
                    }
                    val fileAsked by askedFile.collectAsStateWithLifecycle()
                    LaunchedEffect(fileAsked) {
                        fileAsked?.let { path ->
                            askedFile.value = null
                            val entry = runCatching { Operations.fs.stat(path) }.getOrNull()
                            if (entry == null) android.widget.Toast.makeText(this@StrataActivity, "That file is no longer there", android.widget.Toast.LENGTH_SHORT).show()
                            else if (!openBuiltIn(entry)) vm.openPathElsewhere(path)
                        }
                    }
                    // Set in Settings: the first Back on Home only says that a second one leaves.
                    var backAt by remember { mutableStateOf(0L) }
                    BackHandler(enabled = app.strata.settings.AppSettings.exitTwice && stack.size == 1) {
                        val now = android.os.SystemClock.elapsedRealtime()
                        if (now - backAt < 2500) finish() else {
                            backAt = now
                            android.widget.Toast.makeText(this@StrataActivity, "Press Back again to leave", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                    val storage = remember { android.os.Environment.getExternalStorageDirectory().absolutePath }
                    fun analyze(path: String) {
                        analyzePath = path
                        go(Screen.ANALYZER)
                    }
                    // A newly opened screen slides in from the right; going back, from the left.
                    // Behind a screen that shrinks under a back swipe: the skin's background, a shade darker.
                    val behind = lerp(LocalSkin.current.colors.background, Color.Black, 0.3f)
                    Box(Modifier.fillMaxSize().background(behind)) {
                    // Back to Home, a folder or Settings shows it behind the screen being swiped away. The other screens are told
                    // what to show by paths that are shared, so two of them can't be drawn at once; there the screen only shrinks.
                    val peek = remember { BackPeek<Screen>() }
                    val here = Screen.valueOf(stack.last())
                    val leadsTo: () -> Screen? = { stack.getOrNull(stack.lastIndex - 1)?.let(Screen::valueOf)?.takeIf { it in Screen.SHOWN_BEHIND } }
                    val wayOut: @Composable (Boolean, () -> Unit) -> Unit = remember { { enabled, onBack -> BackSwipe(peek, leadsTo, enabled, onBack) } }
                    rememberPages(here, peek, "screen").AnimatedContent(
                        modifier = Modifier.followsBackSwipe(),
                        transitionSpec = { if (peek.card == initialState) cardSwitch(motion) else screenSwitch(motion, forward = forward) },
                    ) { shown ->
                        // A screen lying behind doesn't answer Back yet: the swipe belongs to the one in front.
                        CompositionLocalProvider(LocalWayOut provides wayOut) {
                        BackOnlyWhen(shown == here) {
                        Box(Modifier.asCard(shown, peek)) {
                        CardGround(shown, peek)
                        when (shown) {
                            Screen.HOME -> app.strata.browser.HomePanel(
                                vm = vm,
                                onOpenFolder = { path -> vm.enter(path); go(Screen.BROWSER) },
                                onOpenTabs = { go(Screen.BROWSER) },
                                onOpenTrash = { go(Screen.TRASH) },
                                onOpenTransfers = { go(Screen.TRANSFERS) },
                                onOpenSkins = { go(Screen.SKINS) },
                                onOpenElevated = { go(Screen.ELEVATED) },
                                onOpenNetwork = { go(Screen.NETWORK) },
                                onOpenFeel = { go(Screen.SETTINGS) },
                                onOpenApps = { unusedApps = false; go(Screen.APPS) },
                                onAnalyze = { path -> analyze(path) },
                                onOpenVault = { vaultPaths = emptyList(); go(Screen.VAULT) },
                            ) {
                                HomeScreen(
                                    vm = home,
                                    onOpenFolder = { path -> vm.enter(path); go(Screen.BROWSER) },
                                    onOpenFiles = { view -> files = view; go(Screen.FILES) },
                                    onOpenSource = { source -> sourceLabel = source.label; sourcePath = source.path; go(Screen.SOURCE) },
                                    onOpenSkins = { go(Screen.SKINS) },
                                    onOpenTrash = { go(Screen.TRASH) },
                                    onOpenTransfers = { go(Screen.TRANSFERS) },
                                    onOpenElevated = { go(Screen.ELEVATED) },
                                    onOpenNetwork = { go(Screen.NETWORK) },
                                    onOpenFeel = { go(Screen.SETTINGS) },
                                    onOpenApps = { unusedApps = false; go(Screen.APPS) },
                                    onOpenAnalyzer = { analyze(storage) },
                                    onOpenVault = { vaultPaths = emptyList(); go(Screen.VAULT) },
                                    onOpenFile = ::openBuiltIn,
                                )
                            }
                            Screen.SOURCE -> {
                                LeaveSwipe { back() }
                                app.strata.home.SourceScreen(
                                    label = sourceLabel,
                                    path = sourcePath,
                                    onBack = { back() },
                                    onOpenFolder = { path -> vm.enter(path); go(Screen.BROWSER) },
                                    onOpenFile = ::openBuiltIn,
                                )
                            }
                            Screen.FILES -> {
                                LeaveSwipe { back() }
                                FilesScreen(
                                    view = files,
                                    vm = home,
                                    onBack = { back() },
                                    onShowInFolder = { path -> vm.enter(path); go(Screen.BROWSER) },
                                    onOpenFile = ::openBuiltIn,
                                    onOpenUnusedApps = if (app.strata.settings.Features.on(app.strata.settings.Feature.APPS)) {
                                        { unusedApps = true; go(Screen.APPS) }
                                    } else null,
                                )
                            }
                            Screen.BROWSER -> {
                                // The browser's own back steps (close search, go up a folder) come first.
                                LeaveSwipe { back() }
                                BrowserScreen(
                                    vm = vm,
                                    onOpenHome = { forward = false; stack = listOf(Screen.HOME.name) },
                                    onOpenSkins = { go(Screen.SKINS) },
                                    onOpenTrash = { go(Screen.TRASH) },
                                onOpenTransfers = { go(Screen.TRANSFERS) },
                                    onOpenElevated = { go(Screen.ELEVATED) },
                                    onOpenNetwork = { go(Screen.NETWORK) },
                                    onOpenFeel = { go(Screen.SETTINGS) },
                                    onOpenBuiltIn = ::openBuiltIn,
                                    onEditAsText = { entry -> openTool(if (entry.size > Tools.EDITOR_LIMIT) BuiltIn.BIGTEXT else BuiltIn.EDITOR, entry.path) },
                                    onOpenTool = { tool, entry -> openTool(tool, entry.path) },
                                    onCompare = { a, b -> toolPath = a.path; comparePath = b.path; go(Screen.COMPARE) },
                                    onBrowseInside = { entry -> openTool(BuiltIn.ARCHIVE, entry.path) },
                                    onOpenApps = { unusedApps = false; go(Screen.APPS) },
                                    onPlayVideo = { entry -> openTool(BuiltIn.VIDEO, entry.path) },
                                    onAnalyze = { path -> analyze(path) },
                                    onOpenVault = { paths -> vaultPaths = paths; go(Screen.VAULT) },
                                )
                            }
                            // The archive browser and the editor handle Back themselves: a folder up, or unsaved changes.
                            Screen.ARCHIVE -> ArchiveScreen(
                                path = archivePath,
                                onOpenFile = { path ->
                                    val entry = FileEntry(path, java.io.File(path).name, isDirectory = false, size = 0, lastModified = 0)
                                    if (!openBuiltIn(entry)) vm.openPathElsewhere(path)
                                },
                                onBack = { back() },
                                onShowFolder = { path -> vm.enter(path); go(Screen.BROWSER) },
                                copied = vm.state.collectAsStateWithLifecycle().value.clipboard?.takeIf { !it.cut }?.paths.orEmpty(),
                                onPasted = { vm.clearClipboard() },
                            )
                            Screen.EDITOR -> EditorScreen(
                                path = toolPath,
                                // An XML file from inside an APK is in binary form: the tree viewer decodes it, in the editor's place.
                                onBinaryXml = { back(); openTool(BuiltIn.TREE, toolPath) },
                                onBack = { back() },
                                onOpenElsewhere = { vm.openPathElsewhere(toolPath) },
                                onShowAs = when (toolPath.substringAfterLast('.', "").lowercase()) {
                                    in Tools.treeTypes -> "Show as a tree" to { openTool(BuiltIn.TREE, toolPath) }
                                    in Tools.markdownTypes -> "Show as a page" to { openTool(BuiltIn.MARKDOWN, toolPath) }
                                    in Tools.tableTypes -> "Show as a table" to { openTool(BuiltIn.TABLE, toolPath) }
                                    else -> null
                                },
                            )
                            Screen.APK -> {
                                LeaveSwipe { back() }
                                ApkScreen(
                                    path = apkPath,
                                    onBack = { back() },
                                    // Browsing needs the file itself, so not for packages behind the helper or on a server.
                                    onExplore = if (Operations.fs.needsCopyToOpen(apkPath)) null else ({ openTool(BuiltIn.ARCHIVE, apkPath) }),
                                    onViewFile = { openTool(BuiltIn.TREE, it) },
                                    onViewTable = { openTool(BuiltIn.TABLE, it) },
                                    onManageKeys = { go(Screen.KEYS) },
                                    onOpenFile = { apkPath = it },
                                )
                            }
                            Screen.PDF -> {
                                LeaveSwipe { back() }
                                app.strata.tools.PdfFolderScreen(
                                    path = toolPath,
                                    onBack = { back() },
                                    onOpenElsewhere = { path -> vm.openPathElsewhere(path) },
                                    onDelete = { path -> vm.deletePaths(listOf(path)) },
                                )
                            }
                            // Each takes Back first when it has a step of its own: unsaved bytes, or an open table.
                            Screen.HEX -> {
                                LeaveSwipe { back() }
                                HexScreen(path = toolPath, onBack = { back() })
                            }
                            Screen.DATABASE -> {
                                LeaveSwipe { back() }
                                SqliteScreen(path = toolPath, onBack = { back() })
                            }
                            Screen.TABLE -> {
                                LeaveSwipe { back() }
                                CsvScreen(path = toolPath, onBack = { back() }, onEditAsText = { openTool(BuiltIn.EDITOR, toolPath) })
                            }
                            Screen.BIGTEXT -> {
                                LeaveSwipe { back() }
                                BigTextScreen(path = toolPath, onBack = { back() })
                            }
                            Screen.TREE -> {
                                LeaveSwipe { back() }
                                TreeScreen(path = toolPath, onBack = { back() }, onEditAsText = { openTool(BuiltIn.EDITOR, toolPath) })
                            }
                            Screen.MARKDOWN -> {
                                // Back steps through followed links first, inside the screen.
                                LeaveSwipe { back() }
                                MarkdownScreen(
                                    path = toolPath,
                                    onBack = { back() },
                                    onEditAsText = { file -> openTool(BuiltIn.EDITOR, file) },
                                    onOpenOther = { file -> vm.openPathElsewhere(file) },
                                )
                            }
                            Screen.TERMINAL -> {
                                LeaveSwipe { back() }
                                app.strata.shell.TerminalScreen(startDir = terminalDir, onBack = { back() })
                            }
                            Screen.SSH -> {
                                // No swipe back: a finger on the text would end the session by accident.
                                BackHandler { back() }
                                app.strata.shell.SshScreen(id = sshServer, onBack = { back() })
                            }
                            Screen.LOGCAT -> {
                                LeaveSwipe { back() }
                                app.strata.shell.LogcatScreen(onBack = { back() })
                            }
                            Screen.LICENCES -> {
                                LeaveSwipe { back() }
                                app.strata.shell.LicencesScreen(onBack = { back() })
                            }
                            Screen.FONT -> {
                                LeaveSwipe { back() }
                                FontScreen(path = toolPath, onBack = { back() })
                            }
                            Screen.HTML -> {
                                LeaveSwipe { back() }
                                app.strata.tools.HtmlScreen(
                                    path = toolPath,
                                    onBack = { back() },
                                    onEditAsText = { file -> openTool(BuiltIn.EDITOR, file) },
                                    onOpenElsewhere = { vm.openPathElsewhere(toolPath) },
                                )
                            }
                            Screen.AUDIO -> {
                                LeaveSwipe { back() }
                                app.strata.tools.AudioScreen(
                                    path = toolPath,
                                    onBack = { back() },
                                    onOpenElsewhere = { path -> vm.openPathElsewhere(path) },
                                    onDelete = { path -> vm.deletePaths(listOf(path)) },
                                    binOn = vm.state.collectAsStateWithLifecycle().value.useTrash && !app.strata.elevated.RoutingFileSystem.skipsTrash(toolPath),
                                )
                            }
                            Screen.EPUB -> {
                                LeaveSwipe { back() }
                                app.strata.tools.EpubScreen(path = toolPath, onBack = { back() }, onOpenElsewhere = { vm.openPathElsewhere(toolPath) })
                            }
                            Screen.COMIC -> {
                                LeaveSwipe { back() }
                                app.strata.tools.ComicScreen(path = toolPath, onBack = { back() }, onOpenElsewhere = { vm.openPathElsewhere(toolPath) })
                            }
                            Screen.COMPARE -> {
                                LeaveSwipe { back() }
                                CompareScreen(first = toolPath, second = comparePath, onBack = { back() })
                            }
                            Screen.PHOTO -> {
                                LeaveSwipe { back() }
                                PhotoScreen(
                                    path = toolPath,
                                    onBack = { back() },
                                    onOpenElsewhere = { path -> vm.openPathElsewhere(path) },
                                    onDelete = { path -> vm.deletePaths(listOf(path)) },
                                    binOn = vm.state.collectAsStateWithLifecycle().value.useTrash && !app.strata.elevated.RoutingFileSystem.skipsTrash(toolPath),
                                )
                            }
                            Screen.VIDEO -> {
                                LeaveSwipe { back() }
                                VideoScreen(
                                    path = toolPath,
                                    onBack = { back() },
                                    onOpenElsewhere = { path -> vm.openPathElsewhere(path) },
                                    onDelete = { path -> vm.deletePaths(listOf(path)) },
                                )
                            }
                            // Handles Back itself: it closes the connection form first.
                            Screen.NETWORK -> NetworkScreen(
                                onBack = { back() },
                                onOpenFolder = { path -> vm.enter(path); go(Screen.BROWSER) },
                            )
                            Screen.VAULT -> {
                                LeaveSwipe { back() }
                                VaultScreen(
                                    toAdd = vaultPaths,
                                    onAdded = { vaultPaths = emptyList(); vm.refresh() },
                                    onBack = { back() },
                                    onOpenFile = { entry -> if (!openBuiltIn(entry)) vm.openPathElsewhere(entry.path) },
                                    onShowFolder = { path -> vm.enter(path); go(Screen.BROWSER) },
                                )
                            }
                            Screen.APPS -> {
                                // The screen's own Back clears a selection first.
                                LeaveSwipe { back() }
                                AppsScreen(
                                    onBack = { back() },
                                    showUnused = unusedApps,
                                    onOpenApk = { path -> openTool(BuiltIn.APK, path) },
                                    onExplore = { path -> openTool(BuiltIn.ARCHIVE, path) },
                                    onShowFolder = { path -> vm.enter(path); go(Screen.BROWSER) },
                                )
                            }
                            Screen.ANALYZER -> {
                                // The screen's own Back goes up a folder first.
                                LeaveSwipe { back() }
                                AnalyzerScreen(
                                    root = analyzePath,
                                    onBack = { back() },
                                    onOpenFolder = { path -> vm.enter(path); go(Screen.BROWSER) },
                                )
                            }
                            Screen.KEYS -> {
                                LeaveSwipe { back() }
                                app.strata.signing.KeysScreen(onBack = { back() })
                            }
                            Screen.CUSTOMISE -> {
                                LeaveSwipe { back() }
                                app.strata.settings.CustomiseScreen(onBack = { back() })
                            }
                            Screen.SETTINGS -> {
                                LeaveSwipe { leaveSettings() }
                                settingsKept.SaveableStateProvider("first") {
                                    app.strata.settings.SettingsScreen(onBack = ::leaveSettings) { group, spot ->
                                        settingsKept.removeState("page")
                                        settingsPage = group
                                        settingsSpot = spot
                                        go(Screen.SETTINGS_PAGE)
                                    }
                                }
                            }
                            Screen.SETTINGS_PAGE -> {
                                LeaveSwipe { back() }
                                settingsKept.SaveableStateProvider("page") {
                                    app.strata.settings.SettingsPage(settingsPage, settingsSpot, settingsDoors, onBack = { back() })
                                }
                            }
                            Screen.FEEL -> {
                                LeaveSwipe { back() }
                                FeelScreen(onBack = { back() })
                            }
                            Screen.ELEVATED -> {
                                LeaveSwipe { back() }
                                ElevatedScreen(onBack = { back() })
                            }
                            Screen.SKINS -> {
                                LeaveSwipe { back() }
                                SkinsScreen(store, onBack = { back() })
                            }
                            Screen.TRANSFERS -> {
                                LeaveSwipe { back() }
                                app.strata.ops.TransfersScreen(
                                    onBack = { back() },
                                    onOpenFolder = { path -> vm.enter(path); go(Screen.BROWSER) },
                                )
                            }
                            Screen.TRASH -> {
                                LeaveSwipe { back() }
                                TrashScreen(vm, onBack = { back() })
                            }
                        }
                        }
                        }
                        }
                    }
                    }
                }
               }
              }
            }
        }
    }
}

/** Asks once for permission to show the progress notification (Android 13+). */
@androidx.compose.runtime.Composable
private fun AskForNotifications(prefs: Prefs) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val context = androidx.compose.ui.platform.LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted && !prefs.askedNotifications) {
            prefs.askedNotifications = true
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

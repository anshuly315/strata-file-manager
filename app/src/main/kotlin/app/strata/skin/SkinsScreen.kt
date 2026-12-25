package app.strata.skin

import app.strata.tools.readUpTo
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.sharp.Image
import androidx.compose.material.icons.sharp.MusicNote
import androidx.compose.material.icons.sharp.PictureAsPdf
import androidx.compose.material.icons.twotone.Image
import androidx.compose.material.icons.twotone.MusicNote
import androidx.compose.material.icons.twotone.PictureAsPdf
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.toArgb
import androidx.compose.material.icons.filled.MoreVert

import kotlin.math.roundToInt

import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.unit.isSpecified
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.sharp.Folder
import androidx.compose.material.icons.twotone.Folder
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.strata.motion.LocalMotion
import app.strata.feel.LocalHaptics
import app.strata.motion.MotionChoice
import app.strata.motion.rememberPressFeel
import app.strata.motion.squeeze
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SkinsScreen(store: SkinStore, onBack: () -> Unit) {
    val userSkins by store.userSkins.collectAsStateWithLifecycle()
    val tweaks by store.tweaks.collectAsStateWithLifecycle()
    val motion = LocalMotion.current
    val haptics = LocalHaptics.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val systemDark = isSystemInDarkTheme()
    // The pictures follow the phone's mode until the moon button turns them the other way, as in ReFile.
    var previewDark by remember(systemDark) { mutableStateOf(systemDark) }
    val daySkin by store.current.collectAsStateWithLifecycle()
    val nightSkin by store.night.collectAsStateWithLifecycle()
    val favourites by store.favourites.collectAsStateWithLifecycle()
    val hidden by store.hidden.collectAsStateWithLifecycle()
    // The skin on screen now: in dark mode that is the night skin, if one is set.
    val current = if (systemDark) nightSkin ?: daySkin else daySkin
    // The skin on the editor's bench, as text so it survives a screen rotation.
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val editingSkin = remember(editing) { editing?.let { runCatching { SkinJson.decode(it) }.getOrNull() } }
    // The skin being looked at full screen before it is used, and the search over the skin list.
    var showcase by remember { mutableStateOf<Skin?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    // The tile whose choices are open in a sheet, by its name.
    var choicesFor by rememberSaveable { mutableStateOf<String?>(null) }
    // Which kinds of skin the one list shows.
    var kindShown by rememberSaveable { mutableStateOf(SkinKind.ALL) }
    // The sheet with the choices laid over the skin (icons, motion, font...), the search box, and "From a colour".
    var makeYours by rememberSaveable { mutableStateOf(false) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var making by rememberSaveable { mutableStateOf(false) }
    if (editingSkin != null) {
        SkinEditorScreen(
            start = editingSkin,
            systemDark = systemDark,
            onSave = { edited ->
                val saved = store.save(edited, systemDark)
                editing = null
                scope.launch { snackbar.showSnackbar("Saved ${saved.name}") }
            },
            onClose = { editing = null },
        )
        return
    }
    showcase?.let { shown ->
        SkinShowcase(
            skin = shown,
            inUse = shown.id == current.id,
            onUse = { haptics.tick(); store.choose(shown, systemDark); showcase = null },
            onCustomise = {
                val copy = if (store.isBuiltIn(shown)) shown.copy(name = "${shown.name} (mine)", author = "", description = "") else shown
                showcase = null
                editing = SkinJson.encode(copy)
            },
            onClose = { showcase = null },
        )
    }

    // Several files can be picked at once, so a folder of skins comes in with one trip to the picker.
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val added = ArrayList<Skin>()
        var problem: String? = null
        for (uri in uris) {
            try {
                val bytes = context.contentResolver.openInputStream(uri)!!.use { it.readUpTo(64 shl 20) }
                // A Strata skin is JSON. A MiXplorer skin is a .mit file (a zip) or its properties.xml; a Refile skin is a .refileskin zip.
                if (SkinPack.isPack(bytes)) {
                    added += store.importPack(bytes)
                    continue
                }
                val text = when {
                    // A Refile skin is a zip too, holding a skin.json, so it is looked for first.
                    RefileSkin.isRefile(bytes) -> SkinJson.encode(RefileSkin.fromFile(bytes, "My skin"))
                    MixSkin.isZip(bytes) -> SkinJson.encode(MixSkin.fromMit(bytes, "My skin"))
                    MixSkin.isProperties(bytes.decodeToString()) -> SkinJson.encode(MixSkin.fromProperties(bytes.decodeToString(), "My skin"))
                    else -> bytes.decodeToString()
                }
                added += store.import(text)
            } catch (e: Exception) {
                problem = e.message ?: "Couldn't read that file"
            }
        }
        // The last one added is put on, so the result shows at once.
        added.lastOrNull()?.let { store.choose(it, systemDark) }
        val message = when {
            added.isEmpty() -> problem ?: "Couldn't read that file"
            added.size == 1 && problem == null -> "Added ${added[0].name}"
            problem == null -> "Added ${added.size} skins"
            else -> "Added ${added.size} skins. Some files couldn't be read."
        }
        scope.launch { snackbar.showSnackbar(message) }
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            val message = try {
                context.contentResolver.openOutputStream(uri)!!.use { it.write(SkinJson.encode(current).toByteArray()) }
                "Saved ${current.name}"
            } catch (e: Exception) {
                e.message ?: "Couldn't save the skin"
            }
            scope.launch { snackbar.showSnackbar(message) }
        }
    }
    // What the pack exporter writes once a place is picked: this skin with its photo, or all of the person's skins.
    var packing by remember { mutableStateOf<List<Skin>>(emptyList()) }
    val packExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val skins = packing
        packing = emptyList()
        if (uri != null && skins.isNotEmpty()) {
            val message = try {
                context.contentResolver.openOutputStream(uri)!!.use { it.write(store.pack(skins)) }
                if (skins.size == 1) "Saved ${skins[0].name}" else "Saved ${skins.size} skins"
            } catch (e: Exception) {
                e.message ?: "Couldn't save the skins"
            }
            scope.launch { snackbar.showSnackbar(message) }
        }
    }
    var exportMenu by remember { mutableStateOf(false) }
    fun fileName(skin: Skin) = skin.name.replace(Regex("[^A-Za-z0-9 _-]"), "").trim().ifEmpty { "skin" }
    fun share(skin: Skin) {
        val message = try {
            val dir = java.io.File(context.cacheDir, "shared").apply { mkdirs() }
            val file = if (store.hasPhoto(skin)) {
                java.io.File(dir, "${fileName(skin)}.strataskin").apply { writeBytes(store.pack(listOf(skin))) }
            } else {
                java.io.File(dir, "${fileName(skin)}.strataskin.json").apply { writeText(SkinJson.encode(skin)) }
            }
            val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            val send = android.content.Intent(android.content.Intent.ACTION_SEND)
                .setType(if (file.name.endsWith(".json")) "application/json" else "application/octet-stream")
                .putExtra(android.content.Intent.EXTRA_STREAM, uri)
                .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(android.content.Intent.createChooser(send, "Share ${skin.name}"))
            null
        } catch (e: Exception) {
            e.message ?: "Couldn't share the skin"
        }
        message?.let { scope.launch { snackbar.showSnackbar(it) } }
    }

    SkinBackdrop {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = LocalSkin.current.colors.text,
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                TopAppBar(
                    colors = skinTopBarColors(),
                    navigationIcon = {
                        IconButton(onClick = onBack) { PackIcon(IconRole.BACK, Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                    },
                    title = { Text(barTitle("Skins")) },
                    actions = {
                        IconButton(onClick = { previewDark = !previewDark }) {
                            Icon(
                                if (previewDark) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                                contentDescription = if (previewDark) "Preview in light mode" else "Preview in dark mode",
                            )
                        }
                        // The everyday action is named; sharing and exporting wait in the menu with their names.
                        TextButton(onClick = { importer.launch(arrayOf("application/json", "text/plain", "*/*")) }) {
                            Icon(Icons.Filled.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Import")
                        }
                        IconButton(onClick = { exportMenu = true }) {
                            PackIcon(IconRole.MORE, Icons.Filled.MoreVert, contentDescription = "Share and export")
                            DropdownMenu(expanded = exportMenu, onDismissRequest = { exportMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text("Share ${current.name}") },
                                    leadingIcon = { PackIcon(IconRole.SHARE, Icons.Filled.Share, contentDescription = null) },
                                    onClick = {
                                        exportMenu = false
                                        share(current)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Export ${current.name}") },
                                    leadingIcon = { Icon(Icons.Filled.FileUpload, contentDescription = null) },
                                    onClick = {
                                        exportMenu = false
                                        // A skin with a photo needs the pack format to take the photo along.
                                        if (store.hasPhoto(current)) {
                                            packing = listOf(current)
                                            packExporter.launch("${fileName(current)}.strataskin")
                                        } else {
                                            exporter.launch("${fileName(current)}.strataskin.json")
                                        }
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Export all") },
                                    leadingIcon = { Icon(Icons.Filled.FileUpload, contentDescription = null) },
                                    enabled = userSkins.isNotEmpty(),
                                    onClick = {
                                        exportMenu = false
                                        packing = userSkins
                                        packExporter.launch("My Strata skins.strataskin")
                                    },
                                )
                            }
                        }
                    },
                )
            },
        ) { padding ->
            choicesFor?.let { name ->
                val members = (BuiltInSkins.all + userSkins).filter { it.family == name && store.keyOf(it) !in hidden }
                androidx.compose.material3.ModalBottomSheet(
                    onDismissRequest = { choicesFor = null },
                    containerColor = LocalSkin.current.colors.background,
                    contentColor = LocalSkin.current.colors.text,
                ) {
                    Text(name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 16.dp))
                    Text(
                        "${members.size} choices. Tap one to put it on.",
                        style = MaterialTheme.typography.bodySmall, color = LocalSkin.current.colors.textSecondary,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(150.dp),
                        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(members, key = { it.id }) { skin ->
                            SkinTile(
                                compact = true,
                                skin = skin,
                                choices = emptyList(),
                                onChoose = {},
                                systemDark = systemDark,
                                previewDark = previewDark,
                                selected = skin.id == current.id,
                                onClick = {
                                    haptics.tick()
                                    if (skin.layout.iconPack != null && tweaks.iconSet != null) store.setTweaks(tweaks.copy(iconSet = null))
                                    store.choose(skin, systemDark)
                                },
                                onDelete = null,
                                onPreview = { showcase = skin },
                            )
                        }
                    }
                }
            }
            if (makeYours) {
                androidx.compose.material3.ModalBottomSheet(
                    onDismissRequest = { makeYours = false },
                    containerColor = LocalSkin.current.colors.background,
                    contentColor = LocalSkin.current.colors.text,
                ) {
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
                        Text("Make it yours", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 16.dp))
                        Text(
                            "Choices of your own on top of ${current.name}. They stay when you change the skin.",
                            style = MaterialTheme.typography.bodySmall, color = LocalSkin.current.colors.textSecondary,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
                        )
                        LookPicker(tweaks, current, onChange = store::setTweaks, sheet = true)
                    }
                }
            }
            // Searching brings the search box to the top, so the matches show above the keyboard.
            val gridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
            var searching by remember { mutableStateOf(false) }
            LaunchedEffect(searching, query) {
                if (searching) {
                    gridState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "\u0000search" }?.let { gridState.animateScrollToItem(it.index) }
                }
            }
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Adaptive(160.dp),
                // The grid stops at the title bar: a see-through bar would let the cards show through and collide with its title.
                modifier = Modifier.padding(top = padding.calculateTopPadding()),
                contentPadding = PaddingValues(
                    start = 12.dp, end = 12.dp, top = 12.dp,
                    bottom = padding.calculateBottomPadding() + 24.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // The skin in use comes first, large, with what can be done to it.
                item(key = "\u0000tools", span = { GridItemSpan(maxLineSpan) }) {
                    val builtIn = store.isBuiltIn(current)
                    val night = nightSkin
                    CurrentSkinCard(
                        skin = current,
                        previewDark = previewDark,
                        nightNote = when {
                            night == null -> null
                            systemDark -> "${night.name} is in use now. By day it is ${daySkin.name}. Tapping a look below changes the dark-mode one."
                            else -> "${daySkin.name} by day, ${night.name} in dark mode. Tapping a look below changes the daytime one."
                        },
                        onEdit = {
                            // A built-in skin is edited as a copy that stands on its own; the original stays.
                            val copy = if (builtIn) current.copy(name = "${current.name} (mine)", author = "", description = "", family = null, variant = null) else current
                            editing = SkinJson.encode(copy)
                        },
                        night = {
                            NightSkinButton(
                                all = (BuiltInSkins.all + userSkins).filter { store.keyOf(it) !in hidden },
                                night = night,
                                onPick = store::setNight,
                            )
                        },
                    )
                    if (making) {
                        SeedSkinDialog(onDismiss = { making = false }) { made ->
                            making = false
                            store.save(made, systemDark)
                            scope.launch { snackbar.showSnackbar("${made.name} made and in use") }
                        }
                    }
                }
                // What is laid over the skin, as one row of chips; the choices themselves open in a sheet.
                item(key = "\u0000motion", span = { GridItemSpan(maxLineSpan) }) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        androidx.compose.material3.AssistChip(
                            onClick = { making = true },
                            label = { Text("From a colour") },
                            leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        )
                        androidx.compose.material3.AssistChip(
                            onClick = { makeYours = true },
                            label = { Text("Icons: ${tweaks.iconSet?.label ?: "skin\u2019s own"}") },
                        )
                        val own = tweaks.count - if (tweaks.iconSet != null) 1 else 0
                        androidx.compose.material3.AssistChip(
                            onClick = { makeYours = true },
                            label = { Text(if (own > 0) "Motion \u00b7 Font \u00b7 $own yours" else "Motion \u00b7 Font") },
                        )
                    }
                }
                if (searchOpen || query.isNotBlank()) item(key = "\u0000search", span = { GridItemSpan(maxLineSpan) }) {
                    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
                    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        placeholder = { Text("Search skins") },
                        leadingIcon = { PackIcon(IconRole.SEARCH, Icons.Filled.Search, contentDescription = null) },
                        trailingIcon = {
                            IconButton(onClick = { query = ""; searchOpen = false }) { Icon(Icons.Filled.Close, contentDescription = "Close the search") }
                        },
                        modifier = Modifier.fillMaxWidth().focusRequester(focus).onFocusChanged { searching = it.isFocused },
                        shape = RoundedCornerShape(LocalSkin.current.skin.shape.button.dp),
                    )
                }
                val matches: (Skin) -> Boolean = { skin ->
                    query.isBlank() || skin.name.contains(query.trim(), ignoreCase = true) || skin.description.contains(query.trim(), ignoreCase = true)
                }
                // One list for every look. Chips narrow it to full looks (colours, shapes, fonts, motion),
                // colour themes, the themes that also bring their own icons, or the person's own skins.
                val everything = BuiltInSkins.all + userSkins
                val visible = everything.filter { store.keyOf(it) !in hidden }
                val favouriteSkins = visible.filter { store.keyOf(it) in favourites }
                val hiddenSkins = everything.filter { store.keyOf(it) in hidden }
                // A skin in use, by day or by night, cannot be hidden.
                val inUseKeys = setOfNotNull(store.keyOf(daySkin), nightSkin?.let(store::keyOf))
                val kindsHere = SkinKind.entries.filter { k ->
                    when (k) {
                        SkinKind.ALL, SkinKind.FAVOURITES -> true
                        SkinKind.HIDDEN -> hiddenSkins.isNotEmpty()
                        else -> visible.any { inKind(it, k, store) }
                    }
                }
                // The chip chosen, unless its last skin has just left it.
                val kind = if (kindShown in kindsHere) kindShown else SkinKind.ALL
                // Looks of one idea are one tile: the one in use (or the first) stands for them.
                fun tiles(all: List<Skin>): List<Skin> {
                    val choicesOf = all.filter { it.family != null }.groupBy { it.family!! }
                    return all.filter { s -> s.family == null || s === (choicesOf[s.family]!!.firstOrNull { it.id == current.id } ?: choicesOf[s.family]!!.first()) }
                }
                item(key = "\u0000kinds", span = { GridItemSpan(maxLineSpan) }) {
                    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        item(key = "\u0000find") {
                            androidx.compose.material3.FilterChip(
                                selected = searchOpen || query.isNotBlank(),
                                onClick = { if (searchOpen || query.isNotBlank()) { query = ""; searchOpen = false } else searchOpen = true },
                                label = { PackIcon(IconRole.SEARCH, Icons.Filled.Search, contentDescription = "Search skins", modifier = Modifier.size(18.dp)) },
                            )
                        }
                        items(kindsHere.size, key = { kindsHere[it].name }) { i ->
                            val k = kindsHere[i]
                            androidx.compose.material3.FilterChip(
                                selected = kind == k,
                                onClick = { kindShown = k },
                                leadingIcon = if (k == SkinKind.FAVOURITES) ({ Icon(Icons.Filled.Favorite, contentDescription = null, modifier = Modifier.size(16.dp)) }) else null,
                                label = {
                                    Text(
                                        when (k) {
                                            SkinKind.ALL -> "${k.label} ${tiles(visible).size}"
                                            SkinKind.HIDDEN -> "${k.label} (${hiddenSkins.distinctBy(store::keyOf).size})"
                                            else -> k.label
                                        },
                                    )
                                },
                            )
                        }
                    }
                }
                // "All" is one grid without headings: favourites first, then the person's own skins, then every other look.
                val sections = listOf(
                    when (kind) {
                        SkinKind.ALL -> kind.label to (favouriteSkins + visible.filter { !store.isBuiltIn(it) } + visible).distinctBy { it.id }
                        SkinKind.FAVOURITES -> kind.label to favouriteSkins
                        SkinKind.HIDDEN -> kind.label to hiddenSkins
                        else -> kind.label to visible.filter { inKind(it, kind, store) }
                    },
                ).map { it.first to it.second.filter(matches) }
                if (kind == SkinKind.FAVOURITES && favouriteSkins.isEmpty()) {
                    item(key = "\u0000hint", span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            "No favourites yet. Tap the heart on a look to keep it here. Holding a look offers to hide it.",
                            style = MaterialTheme.typography.bodySmall,
                            color = LocalSkin.current.colors.textSecondary,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                        )
                    }
                } else if (sections.all { it.second.isEmpty() }) {
                    item(key = "\u0000none", span = { GridItemSpan(maxLineSpan) }) {
                        Text(if (query.isBlank()) "Nothing here" else "No skins match \u201c${query.trim()}\u201d", color = LocalSkin.current.colors.textSecondary, modifier = Modifier.padding(8.dp))
                    }
                }
                // A theme that brings its own icons shows them: an icon set chosen on top of every skin gives way.
                fun choose(skin: Skin) {
                    if (skin.layout.iconPack != null && tweaks.iconSet != null) store.setTweaks(tweaks.copy(iconSet = null))
                    store.choose(skin, systemDark)
                }
                for ((title, all) in sections) {
                    if (all.isEmpty()) continue
                    // Colour choices of one theme are one tile: the one in use (or the first) stands for them.
                    val choicesOf = all.filter { it.family != null }.groupBy { it.family!! }
                    val skins = all.filter { s -> s.family == null || s === (choicesOf[s.family]!!.firstOrNull { it.id == current.id } ?: choicesOf[s.family]!!.first()) }
                    // Only the pages with something to do in their heading have one.
                    if (kind == SkinKind.FAVOURITES || kind == SkinKind.HIDDEN) item(key = "\u0000head$title", span = { GridItemSpan(maxLineSpan) }) {
                        Row(Modifier.fillMaxWidth().padding(top = 4.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text("  ${skins.size}", style = MaterialTheme.typography.bodySmall, color = LocalSkin.current.colors.textSecondary, modifier = Modifier.weight(1f))
                            // With favourites picked, one tap leaves only them (and the skin in use) in the list.
                            val rest = visible.filter { store.keyOf(it) !in favourites && store.keyOf(it) !in inUseKeys }
                            if (title == SkinKind.FAVOURITES.label && rest.isNotEmpty()) {
                                TextButton(onClick = {
                                    store.setHidden(rest, true)
                                    scope.launch { snackbar.showSnackbar("Hidden. They wait under the Hidden chip.") }
                                }) { Text("Hide the rest") }
                            }
                            if (title == SkinKind.HIDDEN.label) TextButton(onClick = { store.showAllHidden() }) { Text("Show all again") }
                        }
                    }
                    @Composable
                    fun tile(skin: Skin, modifier: Modifier) = SkinTile(
                        skin = skin,
                        choices = skin.family?.let { choicesOf[it] }.orEmpty(),
                        onChoices = if ((skin.family?.let { choicesOf[it] }?.size ?: 1) > 1) ({ choicesFor = skin.family }) else null,
                        onChoose = { haptics.tick(); choose(it) },
                        systemDark = systemDark,
                        previewDark = previewDark,
                        selected = skin.id == current.id,
                        // A tile that holds several looks opens them; any other is put on.
                        onClick = { haptics.tick(); if ((skin.family?.let { choicesOf[it] }?.size ?: 1) > 1) choicesFor = skin.family else choose(skin) },
                        onDelete = if (store.isBuiltIn(skin)) null else ({ (skin.family?.let { choicesOf[it] } ?: listOf(skin)).forEach(store::delete) }),
                        onPreview = { showcase = skin },
                        favourite = store.keyOf(skin) in favourites,
                        onFavourite = { haptics.tick(); store.setFavourite(skin, store.keyOf(skin) !in favourites) },
                        isHidden = store.keyOf(skin) in hidden,
                        onHide = if (store.keyOf(skin) in inUseKeys) null else ({ store.setHidden(listOf(skin), store.keyOf(skin) !in hidden) }),
                        modifier = modifier,
                    )
                    items(skins, key = { "$title/" + (it.family ?: it.id) }) { skin -> tile(skin, if (motion.enabled) Modifier.animateItem() else Modifier) }
                }
            }
        }
    }
}

/** What the chips over the skin list narrow it to. */
private enum class SkinKind(val label: String) {
    ALL("All"),
    FAVOURITES("Favourites"),
    LIGHT("Light"),
    DARK("Dark"),
    GLASS("Glass"),
    YOURS("Yours"),
    HIDDEN("Hidden"),
}

/** Whether [skin] is under the chip [kind]. Light and Dark go by how the skin looks by day: a dark one is dark always. */
private fun inKind(skin: Skin, kind: SkinKind, store: SkinStore): Boolean = when (kind) {
    SkinKind.LIGHT -> skin.palette(false).background.toColor().luminance() >= 0.5f
    SkinKind.DARK -> skin.palette(false).background.toColor().luminance() < 0.5f
    SkinKind.GLASS -> skin.style == SkinStyle.GLASS
    SkinKind.YOURS -> !store.isBuiltIn(skin)
    else -> true
}

/** The skin in use, as a large picture of the real screen, with what can be done to it underneath. */
@Composable
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
private fun CurrentSkinCard(
    skin: Skin,
    previewDark: Boolean,
    /** How day and night share the skins, when dark mode has one of its own. */
    nightNote: String?,
    onEdit: () -> Unit,
    night: @Composable () -> Unit,
) {
    val colors = LocalSkin.current.colors
    val shape = RoundedCornerShape(18.dp)
    Column(Modifier.fillMaxWidth().clip(shape).border(2.dp, colors.accent, shape).background(colors.card)) {
        // On its side a phone is about 360 dp high: a smaller picture leaves room for the skins under it.
        val low = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 480
        Box(Modifier.fillMaxWidth().height(if (low) 136.dp else 232.dp)) {
            MiniScreen(skin, skin.palette(previewDark), Modifier.matchParentSize(), compact = low)
        }
        Column(Modifier.padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 12.dp)) {
            // The name and what it is on the left, what can be done to it on the right, or underneath with large text.
            val large = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (skin.family != null && skin.variant != null) "${skin.family} \u00b7 ${skin.variant}" else skin.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (skin.description.isNotBlank()) {
                        Text(skin.description, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (!large) { Pill("Edit", null, onEdit); night() }
            }
            if (large) androidx.compose.foundation.layout.FlowRow(
                Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            ) { Pill("Edit", null, onEdit); night() }
            if (nightNote != null) {
                Text(nightNote, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

/** A small rounded button for the card of the skin in use. */
@Composable
private fun Pill(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector?, onClick: () -> Unit) {
    val colors = LocalSkin.current.colors
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(colors.accent.copy(alpha = 0.16f)).clickable(onClick = onClick)
            .heightIn(min = 40.dp).widthIn(max = 150.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = colors.accent, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(label, style = MaterialTheme.typography.labelLarge, color = colors.accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Lets dark mode have a skin of its own, for example a bright skin by day and a glass one at night. */
@Composable
private fun NightSkinButton(all: List<Skin>, night: Skin?, onPick: (Skin?) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box {
        Pill(if (night == null) "Night: same" else "Night: ${night.name}", Icons.Filled.DarkMode) { menu = true }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("Same as day") }, onClick = { menu = false; onPick(null) })
            for (skin in all) {
                DropdownMenuItem(text = { Text(skin.name) }, onClick = { menu = false; onPick(skin) })
            }
        }
    }
}

/** The icon sets, each with a few of its own pictures, so a set can be judged before it is put on. */
@Composable
private fun IconSetList(note: String, skinSet: IconSet, options: List<IconSet?>, selected: IconSet?, onPick: (IconSet?) -> Unit) {
    val colors = LocalSkin.current.colors
    Column {
        Text("Icons", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        for (set in options) {
            val on = set == selected
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                    .then(if (on) Modifier.background(colors.accent.copy(alpha = 0.12f)) else Modifier)
                    .selectable(selected = on, role = androidx.compose.ui.semantics.Role.RadioButton, onClick = { onPick(set) })
                    .padding(horizontal = 8.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    set?.label ?: "From the skin", style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                val drawn = set ?: skinSet
                for ((role, symbol) in sampleIcons(drawn)) {
                    val picture = rememberPackIcon(drawn, role)
                    if (picture != null) {
                        androidx.compose.foundation.Image(picture, contentDescription = null, modifier = Modifier.padding(start = 8.dp).size(28.dp))
                    } else {
                        Icon(symbol, contentDescription = null, tint = if (role == IconRole.FOLDER) colors.folder else colors.accent, modifier = Modifier.padding(start = 8.dp).size(28.dp))
                    }
                }
                androidx.compose.material3.RadioButton(selected = on, onClick = null, modifier = Modifier.padding(start = 10.dp))
            }
        }
        Text(note, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
    }
}

/** Four pictures that tell icon sets apart, with the drawing a set without pictures of its own uses. */
private fun sampleIcons(set: IconSet): List<Pair<IconRole, androidx.compose.ui.graphics.vector.ImageVector>> = when (set) {
    IconSet.OUTLINED -> listOf(
        IconRole.FOLDER to Icons.Outlined.Folder, IconRole.IMAGE to Icons.Outlined.Image,
        IconRole.AUDIO to Icons.Outlined.MusicNote, IconRole.PDF to Icons.Outlined.PictureAsPdf,
    )
    IconSet.SHARP -> listOf(
        IconRole.FOLDER to Icons.Sharp.Folder, IconRole.IMAGE to Icons.Sharp.Image,
        IconRole.AUDIO to Icons.Sharp.MusicNote, IconRole.PDF to Icons.Sharp.PictureAsPdf,
    )
    IconSet.TWO_TONE -> listOf(
        IconRole.FOLDER to Icons.TwoTone.Folder, IconRole.IMAGE to Icons.TwoTone.Image,
        IconRole.AUDIO to Icons.TwoTone.MusicNote, IconRole.PDF to Icons.TwoTone.PictureAsPdf,
    )
    IconSet.FILLED -> listOf(
        IconRole.FOLDER to Icons.Filled.Folder, IconRole.IMAGE to Icons.Filled.Image,
        IconRole.AUDIO to Icons.Filled.MusicNote, IconRole.PDF to Icons.Filled.PictureAsPdf,
    )
    else -> listOf(
        IconRole.FOLDER to Icons.Rounded.Folder, IconRole.IMAGE to Icons.Rounded.Image,
        IconRole.AUDIO to Icons.Rounded.MusicNote, IconRole.PDF to Icons.Rounded.PictureAsPdf,
    )
}

/**
 * "Make it yours": choices laid over whichever skin is in use. Folded away until asked for; each
 * row starts with "From the skin", which hands that choice back to the skin.
 */
@Composable
private fun LookPicker(tweaks: Tweaks, skin: Skin, onChange: (Tweaks) -> Unit, sheet: Boolean = false) {
    val systemMotionOff = app.strata.motion.rememberSystemMotionOff()
    val active = LocalSkin.current
    val colors = active.colors
    val motion = LocalMotion.current
    var open by rememberSaveable { mutableStateOf(sheet) }
    val turn by animateFloatAsState(if (open) 180f else 0f, motion.spatial(), label = "arrow")
    Column(if (sheet) Modifier.fillMaxWidth() else Modifier.fillMaxWidth().skinCard()) {
        // In a sheet the choices stand open under the sheet's own title.
        if (!sheet) Row(
            Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Make it yours", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    when (val n = tweaks.count) {
                        0 -> "Motion, font, colour and icons follow the skin"
                        1 -> "1 choice of your own on top of ${skin.name}"
                        else -> "$n choices of your own on top of ${skin.name}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
            }
            Icon(
                Icons.Filled.ExpandMore,
                contentDescription = if (open) "Fold" else "Open",
                modifier = Modifier.graphicsLayer { rotationZ = turn },
            )
        }
        AnimatedVisibility(visible = open) {
            Column(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ChoiceRow(
                    title = "Motion",
                    note = if (systemMotionOff) {
                        "Animations are turned off in Android's settings, so nothing moves here either."
                    } else when (tweaks.motion) {
                        MotionChoice.SKIN -> when (skin.motion.style) {
                            MotionStyle.NONE -> "${skin.name} keeps everything still."
                            MotionStyle.SMOOTH -> "${skin.name} glides without a bounce."
                            MotionStyle.SPRINGY -> "${skin.name} is springy: things land a little past and settle."
                        }
                        MotionChoice.OFF -> "Nothing moves."
                        MotionChoice.CALM -> "Subtle: things glide into place without a bounce."
                        MotionChoice.LIVELY -> "Expressive: things spring, land a little past and settle."
                    },
                    options = MotionChoice.entries.toList(),
                    selected = tweaks.motion,
                    label = { it.label },
                    onPick = { onChange(tweaks.copy(motion = it)) },
                )
                ChoiceRow(
                    title = "Font",
                    note = (tweaks.font ?: skin.type.bodyFont).let { "${it.label}: ${it.note}" },
                    options = listOf<FontChoice?>(null) + FontChoice.entries,
                    selected = tweaks.font,
                    label = { it?.label ?: "From the skin" },
                    font = { it?.family() },
                    onPick = { onChange(tweaks.copy(font = it)) },
                )
                Column {
                    Text("Colour", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilterChip(
                            selected = tweaks.accent == null,
                            onClick = { onChange(tweaks.copy(accent = null)) },
                            label = { Text("From the skin") },
                        )
                        for ((name, hex) in NamedColours) {
                            val chosen = tweaks.accent.equals(hex, ignoreCase = true)
                            Box(
                                Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(hex.toColor())
                                    .border(if (chosen) 3.dp else 1.dp, if (chosen) colors.text else colors.line, CircleShape)
                                    .clickable(onClickLabel = name) { onChange(tweaks.copy(accent = hex)) },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (chosen) {
                                    Icon(
                                        Icons.Filled.CheckCircle,
                                        contentDescription = "$name, chosen",
                                        tint = Color(Colors.onColor(Colors.parse(hex) ?: 0)),
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                    LookSwitch(
                        "Colours from the wallpaper",
                        if (skin.dynamicColor && !tweaks.wallpaper) "${skin.name} already does this." else "Background, cards and accent follow your wallpaper, whichever skin is in use.",
                        tweaks.wallpaper,
                    ) { onChange(tweaks.copy(wallpaper = it)) }
                }
                LookSwitch(
                    "True black in dark mode",
                    "Black behind everything for OLED screens. Cards stay a shade above black so their edges show.",
                    tweaks.trueBlack,
                ) { onChange(tweaks.copy(trueBlack = it)) }
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Corners", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        FilterChip(
                            selected = tweaks.corners == null,
                            onClick = { onChange(tweaks.copy(corners = null)) },
                            label = { Text("From the skin") },
                        )
                    }
                    var corners by remember(tweaks.corners) { mutableStateOf(tweaks.corners ?: 1f) }
                    androidx.compose.material3.Slider(
                        value = corners,
                        onValueChange = { corners = (it * 4).roundToInt() / 4f },
                        onValueChangeFinished = { onChange(tweaks.copy(corners = corners)) },
                        valueRange = 0f..2f,
                        steps = 7,
                    )
                    Text(
                        when ((corners * 4).roundToInt()) {
                            0 -> "Square corners everywhere"
                            1 -> "Much tighter than ${skin.name}"
                            2 -> "Tighter than ${skin.name}"
                            3 -> "A little tighter than ${skin.name}"
                            4 -> "As round as ${skin.name} draws them"
                            5 -> "A little rounder than ${skin.name}"
                            6 -> "Rounder than ${skin.name}"
                            7 -> "Much rounder than ${skin.name}"
                            else -> "As round as they go"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                }
                if (skin.style == SkinStyle.GLASS) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Glass", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            FilterChip(
                                selected = tweaks.glass == null,
                                onClick = { onChange(tweaks.copy(glass = null)) },
                                label = { Text("From the skin") },
                            )
                        }
                        var frost by remember(tweaks.glass) { mutableStateOf(tweaks.glass ?: 1f) }
                        androidx.compose.material3.Slider(
                            value = frost,
                            onValueChange = { frost = (it * 2).roundToInt() / 2f },
                            onValueChangeFinished = { onChange(tweaks.copy(glass = frost)) },
                            valueRange = 0f..2f,
                            steps = 3,
                        )
                        Text(
                            when ((frost * 2).roundToInt()) {
                                0 -> "Clearest: the files show through the bars"
                                1 -> "Clearer than ${skin.name}"
                                2 -> "As ${skin.name} makes it"
                                3 -> "More frosted than ${skin.name}"
                                else -> "Most frosted: soft and milky, easiest to read over"
                            } + ". Bars turn solid while the phone saves power.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                        )
                    }
                }
                IconSetList(
                    note = "The drawing of each file icon. Big Sur (Mac-like), Eleven (Windows 11, 3D folders), Eleven flat, Yaru (Ubuntu), Papirus and Material colour are full icon packs: their own folders, file types and buttons.",
                    skinSet = skin.layout.iconSet,
                    options = listOf<IconSet?>(null) + IconSet.entries.filter { IconPacks.available(LocalContext.current, it) },
                    selected = tweaks.iconSet,
                    onPick = { onChange(tweaks.copy(iconSet = it)) },
                )
                CustomIconPackRow(tweaks.iconSet ?: skin.layout.iconSet) { onChange(tweaks.copy(iconSet = IconSet.CUSTOM)) }
                Column {
                    Text("Folder colour", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    ColourDots(
                        choices = FolderColourChoices,
                        chosen = tweaks.folder,
                        none = "From the skin",
                        onPick = { onChange(tweaks.copy(folder = it)) },
                    )
                    Text(
                        "For every folder. To change one folder (colour, symbol or cover photo), select it in the file list and choose Folder look from the menu.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                }
                ChoiceRow(
                    title = "Icon badge",
                    note = "What sits behind each icon.",
                    options = listOf<IconStyle?>(null) + IconStyle.entries,
                    selected = tweaks.iconStyle,
                    label = { it?.label ?: "From the skin" },
                    onPick = { onChange(tweaks.copy(iconStyle = it)) },
                )
                ChoiceRow(
                    title = "Icon shape",
                    note = "The outline of the badge.",
                    options = listOf<IconShape?>(null) + IconShape.entries.filter { it != IconShape.SKIN },
                    selected = tweaks.iconShape,
                    label = { it?.label ?: "From the skin" },
                    shape = { it?.toShape(4.dp) },
                    onPick = { onChange(tweaks.copy(iconShape = it)) },
                )
                if (tweaks.count > 0) {
                    TextButton(onClick = { onChange(Tweaks()) }) { Text("Hand everything back to the skin") }
                }
            }
        }
    }
}

/** A scrolling row of colour dots, led by a chip that hands the choice back. */
@Composable
fun ColourDots(choices: List<Pair<String, String>>, chosen: String?, none: String, onPick: (String?) -> Unit) {
    val colors = LocalSkin.current.colors
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilterChip(selected = chosen == null, onClick = { onPick(null) }, label = { Text(none) })
        for ((name, hex) in choices) {
            val picked = chosen.equals(hex, ignoreCase = true)
            Box(
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(hex.toColor())
                    .border(if (picked) 3.dp else 1.dp, if (picked) colors.text else colors.line, CircleShape)
                    .clickable(onClickLabel = name) { onPick(hex) },
                contentAlignment = Alignment.Center,
            ) {
                if (picked) {
                    Icon(
                        Icons.Filled.CheckCircle,
                        contentDescription = "$name, chosen",
                        tint = Color(Colors.onColor(Colors.parse(hex) ?: 0)),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

/** One row of chips to pick from, with a title above and a line about the current choice below. */
@Composable
private fun <T> ChoiceRow(
    title: String,
    note: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onPick: (T) -> Unit,
    font: (T) -> FontFamily? = { null },
    icon: (T) -> androidx.compose.ui.graphics.vector.ImageVector? = { null },
    shape: (T) -> androidx.compose.ui.graphics.Shape? = { null },
) {
    val colors = LocalSkin.current.colors
    Column {
        Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (option in options) {
                val sampleIcon = icon(option)
                val sampleShape = shape(option)
                FilterChip(
                    selected = option == selected,
                    onClick = { onPick(option) },
                    label = { Text(label(option), fontFamily = font(option)) },
                    leadingIcon = if (sampleIcon != null) {
                        { Icon(sampleIcon, contentDescription = null, modifier = Modifier.size(18.dp)) }
                    } else if (sampleShape != null) {
                        { Box(Modifier.size(18.dp).clip(sampleShape).background(colors.accent)) }
                    } else {
                        null
                    },
                )
            }
        }
        Text(note, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
    }
}

/** A small mock of a file list drawn in the skin's own colours and shapes. */
@Composable
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
private fun SkinTile(
    skin: Skin,
    /** The theme's colour choices, this one among them; empty for a skin that has none. */
    choices: List<Skin>,
    /** Opens the tile's choices as pictures; null for a skin with none. */
    onChoices: (() -> Unit)? = null,
    onChoose: (Skin) -> Unit,
    systemDark: Boolean,
    /** Which side the picture shows: set by the moon button, the phone's mode at first. */
    previewDark: Boolean = systemDark,
    selected: Boolean,
    onClick: () -> Unit,
    onDelete: (() -> Unit)?,
    onPreview: () -> Unit,
    favourite: Boolean = false,
    /** Null inside a tile's choices: a favourite is the whole tile. */
    onFavourite: (() -> Unit)? = null,
    /** The tile is one of the hidden skins, shown on the Hidden page. */
    isHidden: Boolean = false,
    /** Hides the skin or shows it again; null for the skin in use. */
    onHide: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    /** In a sideways row: a smaller picture and just the name. Delete and the description are in the full list. */
    compact: Boolean = false,
) {
    val p = skin.palette(systemDark)
    val motion = LocalMotion.current
    val press = rememberPressFeel(rest = 16.dp, held = 10.dp)
    val outer = RoundedCornerShape(press.corner)
    val accent = LocalSkin.current.colors.accent
    val border by animateColorAsState(
        if (selected) accent else LocalSkin.current.colors.line, motion.effect(), label = "tile edge",
    )
    val edge by animateDpAsState(if (selected) 3.dp else 1.dp, motion.spatial(), label = "tile edge width")
    var menu by remember { mutableStateOf(false) }
    Column(
        modifier
            .squeeze(press)
            .clip(outer)
            .border(edge.coerceAtLeast(0.5.dp), border, outer)
            .combinedClickable(
                interactionSource = press.interaction, indication = LocalIndication.current,
                onLongClickLabel = "More for ${skin.name}", onLongClick = { menu = true }, onClick = onClick,
            ),
    ) {
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            if (onFavourite != null) DropdownMenuItem(text = { Text(if (favourite) "Remove from Favourites" else "Add to Favourites") }, onClick = { menu = false; onFavourite() })
            DropdownMenuItem(text = { Text("Preview") }, onClick = { menu = false; onPreview() })
            if (onFavourite != null) DropdownMenuItem(
                text = { Text(if (isHidden) "Unhide" else if (onHide == null) "In use, so it can't be hidden" else "Hide from the list") },
                enabled = onHide != null,
                onClick = { menu = false; onHide?.invoke() },
            )
            if (onChoices != null) DropdownMenuItem(text = { Text("See all ${choices.size} choices") }, onClick = { menu = false; onChoices() })
            if (choices.size > 1) for (choice in choices) if (choice.id != skin.id) {
                DropdownMenuItem(text = { Text("Put on ${choice.variant ?: choice.name}") }, onClick = { menu = false; onChoose(choice) })
            }
            if (onDelete != null) DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; onDelete() })
        }
        // A small picture of the real screen in the skin's colours, fonts, icons and shapes, as in ReFile:
        // the side the moon button picks (a skin with only one side shows that one).
        Box(Modifier.fillMaxWidth().height(if (compact) 136.dp else 212.dp)) {
            val shown = skin.palette(previewDark)
            MiniScreen(skin, shown, Modifier.matchParentSize(), compact = compact)
            // The heart keeps the skin under Favourites.
            if (onFavourite != null) Box(
                // 48 dp to touch, round a small heart.
                Modifier.align(Alignment.TopStart).size(48.dp).clip(CircleShape)
                    .clickable(onClickLabel = if (favourite) "Remove ${skin.name} from Favourites" else "Add ${skin.name} to Favourites", onClick = onFavourite)
                    .padding(start = 4.dp, top = 4.dp, end = 14.dp, bottom = 14.dp).clip(CircleShape)
                    // Solid, so the little picture's bars don't show through and cut across the heart.
                    .background(shown.background.toColor()),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (favourite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    contentDescription = if (favourite) "Favourite" else "Not a favourite",
                    tint = if (favourite) androidx.compose.ui.graphics.Color(0xFFE5484D) else shown.text.toColor().copy(alpha = 0.7f),
                    modifier = Modifier.size(17.dp),
                )
            }
            if (selected) {
                Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = "In use",
                    tint = p.accent.toColor(),
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(22.dp)
                        .background(p.background.toColor(), CircleShape),
                )
            }
        }
        // Under the picture, the same on every tile: the name, then one line. A tile that holds several looks
        // shows a dot for each and how many; any other says what it is.
        Column(Modifier.fillMaxWidth().background(LocalSkin.current.colors.card).padding(start = 12.dp, end = 10.dp, top = 8.dp, bottom = 10.dp)) {
            Text(
                when {
                    compact -> skin.variant ?: skin.name
                    choices.size > 1 -> skin.family ?: skin.name
                    else -> skin.name
                },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                fontFamily = skin.type.titleFont.family(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // Grows with the text size, by the same for every tile so that a row stays level.
            if (!compact) Box(Modifier.fillMaxWidth().height(22.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)), contentAlignment = Alignment.CenterStart) {
                if (choices.size > 1) {
                    // Each dot shows whichever of the theme's colours differs most between its choices (Dracula's
                    // share an accent). If they look alike in this mode, the dots use the other mode.
                    val (sign, dotsDark) = remember(choices, systemDark) {
                        val parts = listOf<(Palette) -> String>({ it.accent }, { it.folder }, { it.bar }, { it.accent2 }, { it.background })
                        parts.flatMap { part -> listOf(systemDark, !systemDark).map { mode -> Triple(part, mode, choices.map { part(it.palette(mode)) }.distinct().size) } }
                            .maxBy { it.third }.let { it.first to it.second }
                    }
                    Row(
                        Modifier.semantics(mergeDescendants = true) { contentDescription = "${choices.size} choices" },
                        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        for (choice in choices.take(7)) {
                            val on = choice.id == skin.id
                            Box(
                                Modifier.size(14.dp).clip(CircleShape)
                                    .border(if (on) 2.dp else 1.dp, if (on) LocalSkin.current.colors.text else LocalSkin.current.colors.line, CircleShape)
                                    .padding(if (on) 3.dp else 1.dp).clip(CircleShape).background(sign(choice.palette(dotsDark)).toColor()),
                            )
                        }
                        Text("${choices.size}", style = MaterialTheme.typography.labelSmall, color = LocalSkin.current.colors.textSecondary, modifier = Modifier.padding(start = 3.dp))
                    }
                } else {
                    Text(
                        skin.description.ifBlank { if (onDelete != null) "Yours" else "" },
                        style = MaterialTheme.typography.bodySmall,
                        color = LocalSkin.current.colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** One side of a skin's small picture: a bar, a row of folders, two file rows and the round button, in [p]'s colours. */
@Composable
private fun MiniScreen(skin: Skin, p: Palette, modifier: Modifier = Modifier, compact: Boolean = false) {
    // A picture of a screen, not text to read: it keeps its proportions whatever text size the phone is set to.
    val density = androidx.compose.ui.platform.LocalDensity.current
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, 1f),
    ) { MiniScreenPicture(skin, p, modifier, compact) }
}

@Composable
private fun MiniScreenPicture(skin: Skin, given: Palette, modifier: Modifier, compact: Boolean) {
    val dark = given != skin.light
    // The colours the app will draw, not the ones the skin asked for: a preview shows what you get.
    val p = remember(skin, given) { Readability.shown(skin, given, dark) }
    val text = p.text.toColor()
    val soft = p.textSecondary.toColor()
    val accent = p.accent.toColor()
    val titleFont = skin.type.titleFont.family()
    val bodyFont = skin.type.bodyFont.family()
    val button = RoundedCornerShape((skin.shape.button / 2.5f).dp)
    val cardShape = RoundedCornerShape((skin.shape.card / 2.5f).dp)
    val glass = skin.style == SkinStyle.GLASS
    // A coloured bar (Classic, Colour bars) carries the title on top too, and needs what reads on it.
    val bar = p.bar.toColor()
    val coloured = kotlin.math.abs(bar.luminance() - accent.luminance()) < 0.25f && kotlin.math.abs(bar.luminance() - p.background.toColor().luminance()) > 0.2f
    val onBar = androidx.compose.ui.graphics.Color(app.strata.skin.Colors.onColor(bar.toArgb()))
    Box(modifier.background(p.background.toColor())) {
        if (skin.backdrop.kind == BackdropKind.GRADIENT && skin.backdrop.colors.size >= 2) {
            val fade = remember(skin, p) { Readability.gradientFade(skin, p.background.toColor().toArgb(), p.card.toColor().toArgb(), dark) }
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(skin.backdrop.stops(dark).map { it.toColor() })))
            Box(Modifier.matchParentSize().background(p.background.toColor().copy(alpha = fade)))
        }
        Column(Modifier.fillMaxSize().drawBehind { if (coloured) drawRect(bar, size = androidx.compose.ui.geometry.Size(size.width, 26.dp.toPx())) }) {
            Column(Modifier.weight(1f).padding(start = 8.dp, end = 8.dp, top = 4.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                // Beside the heart button that sits on the picture's corner.
                Text(
                    "Download", color = if (coloured) onBar else text, fontFamily = titleFont, fontWeight = FontWeight.SemiBold, fontSize = if (compact) 10.sp else 12.sp,
                    maxLines = 1, modifier = Modifier.padding(start = 30.dp).height(22.dp).wrapContentHeight(Alignment.CenterVertically),
                )
                if (!compact) {
                    // The search field, in the skin's button shape.
                    Row(
                        Modifier.fillMaxWidth().height(16.dp).clip(button)
                            .background(p.card.toColor().copy(alpha = skin.surface.cardOpacity))
                            .then(if (skin.surface.outline > 0f) Modifier.border(0.5.dp, p.line.toColor(), button) else Modifier)
                            .padding(horizontal = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.Search, contentDescription = null, tint = soft, modifier = Modifier.size(8.dp))
                        Spacer(Modifier.width(3.dp))
                        Text("Search files", color = soft, fontFamily = bodyFont, fontSize = 6.sp, maxLines = 1)
                    }
                    // The kinds, in the skin's icon style.
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        for ((kind, tint) in listOf(
                            (Icons.Filled.Image to IconRole.IMAGE) to p.kindImage, (Icons.Filled.Movie to IconRole.VIDEO) to p.kindVideo,
                            (Icons.Filled.MusicNote to IconRole.AUDIO) to p.kindAudio, (Icons.Filled.Description to IconRole.TEXT) to p.kindDocument,
                            (Icons.Filled.Archive to IconRole.ARCHIVE) to p.kindArchive,
                        )) {
                            // A skin with its own icons shows them, as it will on Home.
                            val own = rememberSkinPackIcon(skin, dark, kind.second, p.background.toColor(), accent)
                            if (own != null) androidx.compose.foundation.Image(own, contentDescription = null, modifier = Modifier.size(18.dp))
                            else MiniBadge(skin, kind.first, if (skin.layout.oneKindColor) accent else tint.toColor(), 16.dp)
                        }
                    }
                }
                // The file list on the skin's card, one row picked in the skin's own way.
                Column(
                    Modifier.fillMaxWidth().clip(cardShape)
                        .background(p.card.toColor().copy(alpha = if (glass) skin.surface.cardOpacity else skin.surface.cardOpacity))
                        .then(if (skin.surface.outline > 0f) Modifier.border(0.5.dp, p.line.toColor(), cardShape) else Modifier)
                        .padding(3.dp),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    val rows = listOf(
                        Triple("Camera", "12 items", Icons.Filled.Folder to p.folder),
                        Triple("Holiday.jpg", "2.4 MB", Icons.Filled.Image to p.kindImage),
                        Triple("Report.pdf", "860 KB", Icons.Filled.Description to p.kindDocument),
                        Triple("Song.mp3", "5.1 MB", Icons.Filled.MusicNote to p.kindAudio),
                    )
                    for ((name, detail, look) in if (compact) rows.take(3) else rows) {
                        val picked = name == "Report.pdf"
                        val role = when (name) { "Camera" -> IconRole.FOLDER; "Holiday.jpg" -> IconRole.IMAGE; "Report.pdf" -> IconRole.PDF; else -> IconRole.AUDIO }
                        val own = rememberSkinPackIcon(skin, dark, role, p.card.toColor(), accent)
                        MiniRow(skin, p, name, detail, look.first, if (skin.layout.oneKindColor && look.first != Icons.Filled.Folder) accent else look.second.toColor(), picked, bodyFont, own)
                    }
                }
            }
            // The bottom bar: Home, Browse (in use) and More.
            Row(
                Modifier.fillMaxWidth().background(p.bar.toColor().copy(alpha = if (glass) skin.surface.barOpacity else 1f)).padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                val barOn = if (coloured) onBar else accent
                val barOff = if (coloured) onBar.copy(alpha = 0.7f) else soft
                for ((icon, label) in listOf(Icons.Filled.Home to "Home", Icons.Filled.Folder to "Browse", Icons.Filled.MoreHoriz to "More")) {
                    val on = label == "Browse"
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier.clip(CircleShape).background(if (on) barOn.copy(alpha = 0.18f) else androidx.compose.ui.graphics.Color.Transparent)
                                .padding(horizontal = 6.dp, vertical = 1.dp),
                        ) { Icon(icon, contentDescription = null, tint = if (on) barOn else barOff, modifier = Modifier.size(9.dp)) }
                        Text(label, color = if (on) (if (coloured) onBar else text) else barOff, fontFamily = bodyFont, fontSize = 5.sp, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** A kind's icon as the skin draws it: plain, on a soft tile or on a solid tile, in its icon shape. */
@Composable
private fun MiniBadge(skin: Skin, icon: androidx.compose.ui.graphics.vector.ImageVector, tint: androidx.compose.ui.graphics.Color, size: androidx.compose.ui.unit.Dp) {
    val shape = RoundedCornerShape((skin.shape.thumbnail / 3f).dp)
    when (skin.layout.iconStyle) {
        IconStyle.PLAIN, IconStyle.OUTLINED -> Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size))
        IconStyle.TONAL -> Box(Modifier.size(size).clip(shape).background(tint.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.62f))
        }
        else -> Box(Modifier.size(size).clip(shape).background(tint), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(size * 0.62f))
        }
    }
}

/** One file in the little list; [picked] shows the skin's selection, with the tick on the icon. */
@Composable
private fun MiniRow(
    skin: Skin, p: Palette, name: String, detail: String, icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: androidx.compose.ui.graphics.Color, picked: Boolean, font: androidx.compose.ui.text.font.FontFamily,
    picture: androidx.compose.ui.graphics.ImageBitmap? = null,
) {
    val accent = (p.parts[Part.SELECTED_ROW] ?: p.accent).toColor()
    val shape = RoundedCornerShape((skin.shape.card / 4f).dp)
    val solid = picked && skin.layout.selected == SelectedRow.SOLID
    val look = if (!picked) Modifier else when (skin.layout.selected) {
        SelectedRow.WASH -> Modifier.background(accent.copy(alpha = 0.10f), shape).border(1.dp, accent, shape)
        SelectedRow.SOLID -> Modifier.background(accent, shape)
        SelectedRow.OUTLINE -> Modifier.border(1.dp, accent, shape)
        SelectedRow.BAR -> Modifier.background(accent.copy(alpha = 0.10f), shape).drawBehind {
            drawRect(accent, size = androidx.compose.ui.geometry.Size(2.dp.toPx(), size.height))
        }
    }
    val onSolid = androidx.compose.ui.graphics.Color(app.strata.skin.Colors.onColor(accent.toArgb()))
    Row(Modifier.fillMaxWidth().then(look).padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Box {
            if (picture != null) androidx.compose.foundation.Image(picture, contentDescription = null, modifier = Modifier.size(14.dp))
            else MiniBadge(skin, icon, if (solid) onSolid else tint, 13.dp)
            if (picked) Box(
                Modifier.align(Alignment.BottomEnd).offset(2.dp, 2.dp).size(6.dp).clip(CircleShape)
                    .background(if (solid) onSolid else accent),
            )
        }
        Spacer(Modifier.width(4.dp))
        Column {
            Text(name, color = if (solid) onSolid else p.text.toColor(), fontFamily = font, fontSize = 7.sp, lineHeight = 8.sp, maxLines = 1)
            Text(detail, color = if (solid) onSolid.copy(alpha = 0.8f) else p.textSecondary.toColor(), fontFamily = font, fontSize = 5.sp, lineHeight = 6.sp, maxLines = 1)
        }
    }
}

/** A switch with a title and a short note, for the Make it yours card. */
@Composable
private fun LookSwitch(title: String, note: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val colors = LocalSkin.current.colors
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Text(note, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
        }
        androidx.compose.material3.Switch(checked = checked, onCheckedChange = onChange)
    }
}

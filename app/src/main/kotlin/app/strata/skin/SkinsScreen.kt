package app.strata.skin

import app.strata.feel.unspoken
import app.strata.feel.slides
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import app.strata.feel.ChoiceChip
import app.strata.feel.turns
import app.strata.motion.foldIn
import app.strata.motion.foldOut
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
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreVert

import kotlin.math.roundToInt

import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.semantics.clearAndSetSemantics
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
                        TextButton(colors = app.strata.skin.barTextButtonColors(), onClick = { importer.launch(arrayOf("application/json", "text/plain", "*/*")) }) {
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
                    // Solid, also in a skin whose page is a little see-through.
                    containerColor = LocalSkin.current.colors.background.copy(alpha = 1f),
                    contentColor = LocalSkin.current.colors.text,
                ) {
                    Text(name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 16.dp))
                    Text(
                        "${members.size} choices. Tap one to put it on.",
                        style = MaterialTheme.typography.bodySmall, color = LocalSkin.current.colors.textSecondary,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    LazyVerticalGrid(
                        columns = tileColumns(),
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
                    // Solid, also in a skin whose page is a little see-through.
                    containerColor = LocalSkin.current.colors.background.copy(alpha = 1f),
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
                columns = tileColumns(),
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
                        look = rememberStill(remember(current, tweaks) { tweaks.applyTo(current) }, previewDark, tweaks.accent, tweaks.trueBlack),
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
                            ChoiceChip(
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

/** Three small phones across on a phone; two where large text needs the room for their names. */
@Composable
private fun tileColumns(): GridCells = GridCells.Adaptive(if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.2f) 150.dp else 100.dp)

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

/** The skin in use on a small phone, with its name, its colours and what can be done to it beside it. */
@Composable
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
private fun CurrentSkinCard(
    skin: Skin,
    /** The skin as it is really in use: with the person's own icons, font, accent and the rest laid over it. */
    look: ActiveSkin,
    /** How day and night share the skins, when dark mode has one of its own. */
    nightNote: String?,
    onEdit: () -> Unit,
    night: @Composable () -> Unit,
) {
    val colors = LocalSkin.current.colors
    // On its side a phone is about 360 dp high: a smaller picture leaves room for the skins under it.
    val low = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 480
    val large = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f
    val picture: @Composable () -> Unit = {
        // The phone stands on a wash of its own colours.
        Box(
            Modifier.clip(Corner.TILE.shape)
                .background(Brush.linearGradient(listOf(look.colors.accent.copy(alpha = 0.22f), look.colors.accent2.copy(alpha = 0.16f))))
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) { SkinMiniature(look, Modifier.width(if (low) 72.dp else 104.dp), corner = 13.dp) }
    }
    val words: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier) {
            Text("In use", style = MaterialTheme.typography.labelLarge, color = colors.accent)
            Text(
                if (skin.family != null && skin.variant != null) "${skin.family} \u00b7 ${skin.variant}" else skin.name,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (skin.description.isNotBlank()) {
                Text(
                    skin.description, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary,
                    maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp),
                )
            }
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy((-4).dp)) {
                val c = look.colors
                for (colour in listOf(c.background, c.accent, c.accent2, c.folder, c.kindImage)) {
                    Box(Modifier.size(16.dp).clip(CircleShape).background(colors.line).padding(1.dp).clip(CircleShape).background(colour))
                }
            }
            androidx.compose.foundation.layout.FlowRow(
                Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            ) { Pill("Edit", null, onEdit); night() }
        }
    }
    Column(Modifier.fillMaxWidth().skinCard().padding(12.dp)) {
        // With large text the words need the whole width, so they go underneath.
        if (large) {
            picture()
            words(Modifier.fillMaxWidth().padding(top = 12.dp))
        } else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            picture()
            words(Modifier.weight(1f))
        }
        if (nightNote != null) {
            Text(nightNote, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, modifier = Modifier.padding(top = 10.dp))
        }
    }
}

/** A small rounded button for the card of the skin in use. */
@Composable
private fun Pill(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector?, onClick: () -> Unit) {
    val colors = LocalSkin.current.colors
    Row(
        Modifier.clip(pillShape).background(colors.accent.copy(alpha = 0.16f)).clickable(role = Role.Button, onClick = onClick)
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
                Modifier.fillMaxWidth().clip(Corner.ROW.shape)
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
        AnimatedVisibility(visible = open, enter = foldIn(LocalMotion.current), exit = foldOut(LocalMotion.current)) {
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
                        ChoiceChip(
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
                        ChoiceChip(
                            selected = tweaks.corners == null,
                            onClick = { onChange(tweaks.copy(corners = null)) },
                            label = { Text("From the skin") },
                        )
                    }
                    var corners by remember(tweaks.corners) { mutableStateOf(tweaks.corners ?: 1f) }
                    val words = when ((corners * 4).roundToInt()) {
                        0 -> "Square corners everywhere"
                        1 -> "Much tighter than ${skin.name}"
                        2 -> "Tighter than ${skin.name}"
                        3 -> "A little tighter than ${skin.name}"
                        4 -> "As round as ${skin.name} draws them"
                        5 -> "A little rounder than ${skin.name}"
                        6 -> "Rounder than ${skin.name}"
                        7 -> "Much rounder than ${skin.name}"
                        else -> "As round as they go"
                    }
                    androidx.compose.material3.Slider(
                        value = corners,
                        onValueChange = { corners = (it * 4).roundToInt() / 4f },
                        onValueChangeFinished = { onChange(tweaks.copy(corners = corners)) },
                        valueRange = 0f..2f,
                        steps = 7,
                        modifier = Modifier.slides("Corners", words),
                    )
                    Text(
                        words,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        modifier = Modifier.unspoken(),
                    )
                }
                if (skin.style == SkinStyle.GLASS) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Glass", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            ChoiceChip(
                                selected = tweaks.glass == null,
                                onClick = { onChange(tweaks.copy(glass = null)) },
                                label = { Text("From the skin") },
                            )
                        }
                        var frost by remember(tweaks.glass) { mutableStateOf(tweaks.glass ?: 1f) }
                        val words = when ((frost * 2).roundToInt()) {
                            0 -> "Clearest: the files show through the bars"
                            1 -> "Clearer than ${skin.name}"
                            2 -> "As ${skin.name} makes it"
                            3 -> "More frosted than ${skin.name}"
                            else -> "Most frosted: soft and milky, easiest to read over"
                        } + ". Bars turn solid while the phone saves power."
                        androidx.compose.material3.Slider(
                            value = frost,
                            onValueChange = { frost = (it * 2).roundToInt() / 2f },
                            onValueChangeFinished = { onChange(tweaks.copy(glass = frost)) },
                            valueRange = 0f..2f,
                            steps = 3,
                            modifier = Modifier.slides("Glass", words),
                        )
                        Text(
                            words,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                            modifier = Modifier.unspoken(),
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
                ChoiceRow(
                    title = "Progress bars",
                    note = "Storage in use, copies and other jobs. A wave shows no colours for kinds of file.",
                    options = listOf<ProgressBars?>(null) + ProgressBars.entries,
                    selected = tweaks.progress,
                    label = { it?.label ?: "From the skin" },
                    onPick = { onChange(tweaks.copy(progress = it)) },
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
        ChoiceChip(selected = chosen == null, onClick = { onPick(null) }, label = { Text(none) })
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
                ChoiceChip(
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

/** A skin in the list: Strata on a small phone in its look, and under it its name and the heart. */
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
    val motion = LocalMotion.current
    val press = rememberPressFeel(rest = Corner.TILE.size, held = Corner.TILE.size * 0.6f)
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
            .combinedClickable(
                interactionSource = press.interaction, indication = LocalIndication.current,
                onLongClickLabel = "More for ${skin.name}", onLongClick = { menu = true }, onClick = onClick,
            )
            // Said in one go: the name, whether it is the one in use, what it is about, and how many choices it has.
            .semantics {
                role = Role.RadioButton
                this.selected = selected
                contentDescription = listOfNotNull(
                    when {
                        compact -> skin.variant ?: skin.name
                        choices.size > 1 -> skin.family ?: skin.name
                        else -> skin.name
                    },
                    skin.description.trimEnd('.').ifBlank { null },
                    if (!compact && choices.size > 1) "${choices.size} choices" else null,
                ).joinToString(". ")
            },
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
        // Strata's Home in the skin's colours, fonts, icons and shapes: the side the moon button picks (a skin with only
        // one side shows that one).
        Box(Modifier.fillMaxWidth()) {
            SkinMiniature(rememberStill(skin, previewDark), Modifier.fillMaxWidth().border(edge.coerceAtLeast(0.5.dp), border, outer), corner = press.corner, search = !selected)
            if (selected) {
                Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).size(20.dp)
                        .background(LocalSkin.current.colors.onAccent, CircleShape),
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f).padding(top = 7.dp, bottom = 6.dp).clearAndSetSemantics {}, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    when {
                        compact -> skin.variant ?: skin.name
                        choices.size > 1 -> skin.family ?: skin.name
                        else -> skin.name
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = LocalSkin.current.colors.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                // A tile that holds several looks shows a dot for the first few and how many there are.
                if (!compact && choices.size > 1) {
                    // Each dot shows whichever of the theme's colours differs most between its choices (some
                    // share an accent). If they look alike in this mode, the dots use the other mode.
                    val (sign, dotsDark) = remember(choices, systemDark) {
                        val parts = listOf<(Palette) -> String>({ it.accent }, { it.folder }, { it.bar }, { it.accent2 }, { it.background })
                        parts.flatMap { part -> listOf(systemDark, !systemDark).map { mode -> Triple(part, mode, choices.map { part(it.palette(mode)) }.distinct().size) } }
                            .maxBy { it.third }.let { it.first to it.second }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        for (choice in choices.take(3)) {
                            Box(
                                Modifier.size(12.dp).clip(CircleShape).background(LocalSkin.current.colors.line)
                                    .padding(1.dp).clip(CircleShape).background(sign(choice.palette(dotsDark)).toColor()),
                            )
                        }
                        Text("${choices.size}", style = MaterialTheme.typography.labelSmall, color = LocalSkin.current.colors.textSecondary, modifier = Modifier.padding(start = 2.dp))
                    }
                }
            }
            // The heart keeps the skin under Favourites. It has its own place, clear of the picture.
            if (onFavourite != null) Box(
                Modifier.size(width = 34.dp, height = 40.dp).clip(CircleShape)
                    .clickable(onClickLabel = if (favourite) "Remove ${skin.name} from Favourites" else "Add ${skin.name} to Favourites", onClick = onFavourite),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (favourite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    contentDescription = if (favourite) "${skin.name} is a favourite" else "${skin.name} is not a favourite",
                    tint = if (favourite) Color(0xFFE5484D) else LocalSkin.current.colors.textSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/** A switch with a title and a short note, for the Make it yours card. */
@Composable
private fun LookSwitch(title: String, note: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val colors = LocalSkin.current.colors
    Row(
        Modifier.fillMaxWidth().turns(checked, onChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Text(note, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
        }
        app.strata.feel.FeelSwitch(checked = checked, onCheckedChange = null)
    }
}

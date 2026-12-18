package app.strata.skin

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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
    val daySkin by store.current.collectAsStateWithLifecycle()
    val nightSkin by store.night.collectAsStateWithLifecycle()
    // The skin on screen now: in dark mode that is the night skin, if one is set.
    val current = if (systemDark) nightSkin ?: daySkin else daySkin
    // The skin on the editor's bench, as text so it survives a screen rotation.
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val editingSkin = remember(editing) { editing?.let { runCatching { SkinJson.decode(it) }.getOrNull() } }
    // The skin being looked at full screen before it is used, and the search over the skin list.
    var showcase by remember { mutableStateOf<Skin?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    // The long sections the user has opened in full.
    var unfolded by rememberSaveable { mutableStateOf(listOf<String>()) }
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

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val message = try {
                val bytes = context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                // A Strata skin is JSON. A MiXplorer skin is a .mit file (a zip) or its properties.xml: its colours are taken over.
                if (SkinPack.isPack(bytes)) {
                    val added = store.importPack(bytes)
                    store.choose(added.last(), systemDark)
                    scope.launch { snackbar.showSnackbar(if (added.size == 1) "Added ${added[0].name}" else "Added ${added.size} skins") }
                    return@rememberLauncherForActivityResult
                }
                val text = when {
                    MixSkin.isZip(bytes) -> SkinJson.encode(MixSkin.fromMit(bytes, "MiXplorer skin"))
                    MixSkin.isProperties(bytes.decodeToString()) -> SkinJson.encode(MixSkin.fromProperties(bytes.decodeToString(), "MiXplorer skin"))
                    else -> bytes.decodeToString()
                }
                val skin = store.import(text)
                store.choose(skin, systemDark)
                "Added ${skin.name}"
            } catch (e: Exception) {
                e.message ?: "Couldn't read that file"
            }
            scope.launch { snackbar.showSnackbar(message) }
        }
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
                        IconButton(onClick = { importer.launch(arrayOf("application/json", "text/plain", "*/*")) }) {
                            Icon(Icons.Filled.FileDownload, contentDescription = "Import a skin file (Strata or MiXplorer)")
                        }
                        IconButton(onClick = { share(current) }) {
                            PackIcon(IconRole.SHARE, Icons.Filled.Share, contentDescription = "Share the current skin")
                        }
                        IconButton(onClick = { exportMenu = true }) {
                            Icon(Icons.Filled.FileUpload, contentDescription = "Export skins")
                            DropdownMenu(expanded = exportMenu, onDismissRequest = { exportMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text("Export ${current.name}") },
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
                                    text = { Text("Export all my skins") },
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
            LazyVerticalGrid(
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
                item(key = "\u0000motion", span = { GridItemSpan(maxLineSpan) }) {
                    LookPicker(tweaks, current, onChange = store::setTweaks)
                }
                item(key = "\u0000edit", span = { GridItemSpan(maxLineSpan) }) {
                    val builtIn = store.isBuiltIn(current)
                    Row(Modifier.fillMaxWidth().skinCard().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Customise ${current.name}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                if (builtIn) "Opens a copy in the editor: colours, shapes, fonts, icons and more. The original stays as it is."
                                else "Opens your skin in the editor: colours, shapes, fonts, icons and more.",
                                style = MaterialTheme.typography.bodySmall,
                                color = LocalSkin.current.colors.textSecondary,
                            )
                        }
                        FilledTonalButton(
                            onClick = {
                                val copy = if (builtIn) current.copy(name = "${current.name} (mine)", author = "", description = "") else current
                                editing = SkinJson.encode(copy)
                            },
                            modifier = Modifier.padding(start = 12.dp),
                        ) { Text("Edit") }
                    }
                }
                item(key = "\u0000night", span = { GridItemSpan(maxLineSpan) }) {
                    NightSkinCard(
                        all = BuiltInSkins.all + userSkins,
                        day = daySkin,
                        night = nightSkin,
                        systemDark = systemDark,
                        onPick = store::setNight,
                    )
                }
                item(key = "\u0000mix", span = { GridItemSpan(maxLineSpan) }) {
                    // MiXplorer themes (.mit) already on the phone, taken over in one go.
                    var finding by remember { mutableStateOf(false) }
                    Row(Modifier.fillMaxWidth().skinCard().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("MiXplorer themes", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Finds the .mit theme files on this phone and adds their colours as skins.",
                                style = MaterialTheme.typography.bodySmall,
                                color = LocalSkin.current.colors.textSecondary,
                            )
                        }
                        FilledTonalButton(
                            enabled = !finding,
                            onClick = {
                                finding = true
                                scope.launch {
                                    val found = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { MixThemes.find() }
                                    // Themes taken over before are read again, so they pick up a better reading.
                                    val have = store.userSkins.value.map { it.id }.toSet()
                                    var added = 0
                                    var refreshed = 0
                                    for (file in found) {
                                        try {
                                            val skin = MixSkin.fromMit(file.readBytes(), file.nameWithoutExtension)
                                            if (skin.id in have) refreshed++ else added++
                                            store.import(SkinJson.encode(skin))
                                        } catch (_: Exception) { }
                                    }
                                    finding = false
                                    snackbar.showSnackbar(
                                        when {
                                            found.isEmpty() -> "No MiXplorer themes found"
                                            added == 0 -> "Read $refreshed MiXplorer themes again; none were new"
                                            else -> "Added $added MiXplorer theme" + (if (added == 1) "" else "s") + ". They're under Your skins."
                                        },
                                    )
                                }
                            },
                            modifier = Modifier.padding(start = 12.dp),
                        ) { Text(if (finding) "Looking…" else "Find") }
                    }
                }
                item(key = "\u0000search", span = { GridItemSpan(maxLineSpan) }) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        placeholder = { Text("Search skins") },
                        leadingIcon = { PackIcon(IconRole.SEARCH, Icons.Filled.Search, contentDescription = null) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(LocalSkin.current.skin.shape.button.dp),
                    )
                }
                val matches: (Skin) -> Boolean = { skin ->
                    query.isBlank() || skin.name.contains(query.trim(), ignoreCase = true) || skin.description.contains(query.trim(), ignoreCase = true)
                }
                // Strata's own skins change the whole look; colour themes only the colours. Kept apart so neither buries the other.
                val (themes, own) = BuiltInSkins.all.partition { it.id.startsWith("theme-") }
                val sections = listOf("Skins" to own.filter(matches), "Colour themes" to themes.filter(matches), "Your skins" to userSkins.filter(matches))
                if (sections.all { it.second.isEmpty() }) {
                    item(key = "\u0000none", span = { GridItemSpan(maxLineSpan) }) {
                        Text("No skins match \u201c${query.trim()}\u201d", color = LocalSkin.current.colors.textSecondary, modifier = Modifier.padding(8.dp))
                    }
                }
                for ((title, skins) in sections) {
                    if (skins.isEmpty()) continue
                    // A long section is one row to swipe sideways until "See all" opens it. A search shows every match.
                    val long = skins.size > FOLD_ABOVE
                    val folded = long && query.isBlank() && title !in unfolded
                    item(key = "\u0000head$title", span = { GridItemSpan(maxLineSpan) }) {
                        Row(Modifier.fillMaxWidth().padding(top = 4.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text("  ${skins.size}", style = MaterialTheme.typography.bodySmall, color = LocalSkin.current.colors.textSecondary, modifier = Modifier.weight(1f))
                            if (long && query.isBlank()) {
                                TextButton(onClick = { unfolded = if (folded) unfolded + title else unfolded - title }) { Text(if (folded) "See all" else "Show fewer") }
                            }
                        }
                    }
                    @Composable
                    fun tile(skin: Skin, modifier: Modifier, compact: Boolean = false) = SkinTile(
                        compact = compact,
                        skin = skin,
                        systemDark = systemDark,
                        selected = skin.id == current.id,
                        onClick = { haptics.tick(); store.choose(skin, systemDark) },
                        onDelete = if (store.isBuiltIn(skin)) null else ({ store.delete(skin) }),
                        onPreview = { showcase = skin },
                        modifier = modifier,
                    )
                    if (folded) {
                        item(key = "\u0000row$title", span = { GridItemSpan(maxLineSpan) }) {
                            // The chosen skin comes first, so it is in view without swiping.
                            val ordered = remember(skins, current.id) { skins.sortedByDescending { it.id == current.id } }
                            androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(ordered.size, key = { ordered[it].id }) { i -> tile(ordered[i], Modifier.width(148.dp), compact = true) }
                            }
                        }
                    } else {
                        items(skins, key = { it.id }) { skin -> tile(skin, if (motion.enabled) Modifier.animateItem() else Modifier) }
                    }
                }
            }
        }
    }
}

/** A section with more skins than this is shown as one sideways row until opened. */
private const val FOLD_ABOVE = 6

/** Lets dark mode have a skin of its own, for example a bright skin by day and a glass one at night. */
@Composable
private fun NightSkinCard(all: List<Skin>, day: Skin, night: Skin?, systemDark: Boolean, onPick: (Skin?) -> Unit) {
    val colors = LocalSkin.current.colors
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().skinCard().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Skin in dark mode", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
                when {
                    night == null -> "The same skin day and night. Pick another one here for when the phone is in dark mode."
                    systemDark -> "${night.name} is in use now. By day it is ${day.name}. Tapping a skin below changes the dark-mode one."
                    else -> "${day.name} by day, ${night.name} in dark mode. Tapping a skin below changes the daytime one."
                },
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
        }
        FilledTonalButton(onClick = { menu = true }, modifier = Modifier.padding(start = 12.dp)) {
            Text(night?.name ?: "Same skin", maxLines = 1, overflow = TextOverflow.Ellipsis)
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Same skin as by day") }, onClick = { menu = false; onPick(null) })
                for (skin in all) {
                    DropdownMenuItem(text = { Text(skin.name) }, onClick = { menu = false; onPick(skin) })
                }
            }
        }
    }
}

/**
 * "Make it yours": choices laid over whichever skin is in use. Folded away until asked for; each
 * row starts with "From the skin", which hands that choice back to the skin.
 */
@Composable
private fun LookPicker(tweaks: Tweaks, skin: Skin, onChange: (Tweaks) -> Unit) {
    val systemMotionOff = app.strata.motion.rememberSystemMotionOff()
    val active = LocalSkin.current
    val colors = active.colors
    val motion = LocalMotion.current
    var open by rememberSaveable { mutableStateOf(false) }
    val turn by animateFloatAsState(if (open) 180f else 0f, motion.spatial(), label = "arrow")
    Column(Modifier.fillMaxWidth().skinCard()) {
        Row(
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
                ChoiceRow(
                    title = "Icons",
                    note = "The drawing of each file icon. Big Sur (Mac-like), Eleven (Windows 11, 3D folders), Eleven flat, Yaru (Ubuntu), Papirus and Material colour are full icon packs: their own folders, file types and buttons.",
                    options = listOf<IconSet?>(null) + IconSet.entries,
                    selected = tweaks.iconSet,
                    label = { it?.label ?: "From the skin" },
                    icon = {
                        when (it) {
                            IconSet.FILLED -> Icons.Filled.Folder
                            IconSet.OUTLINED -> Icons.Outlined.Folder
                            IconSet.ROUNDED -> Icons.Rounded.Folder
                            IconSet.SHARP -> Icons.Sharp.Folder
                            IconSet.TWO_TONE -> Icons.TwoTone.Folder
                            IconSet.MAC -> Icons.Rounded.Folder
                            IconSet.WINDOWS -> Icons.Outlined.Folder
                            IconSet.UBUNTU -> Icons.Filled.Folder
                            IconSet.PAPIRUS -> Icons.Filled.Folder
                            IconSet.MATERIAL_COLOR -> Icons.Rounded.Folder
                            IconSet.ELEVEN_FLAT -> Icons.Outlined.Folder
                            IconSet.CUSTOM -> Icons.Rounded.Folder
                            null -> null
                        }
                    },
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
private fun SkinTile(
    skin: Skin,
    systemDark: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onDelete: (() -> Unit)?,
    onPreview: () -> Unit,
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
    Column(
        modifier
            .squeeze(press)
            .clip(outer)
            .border(edge.coerceAtLeast(0.5.dp), border, outer)
            .clickable(interactionSource = press.interaction, indication = LocalIndication.current, onClick = onClick),
    ) {
        // A small picture of the real screen in the skin's colours. A skin with both a light and a dark
        // side shows them next to each other, so neither is a surprise when the phone changes mode.
        Box(Modifier.fillMaxWidth().height(if (compact) 120.dp else 152.dp)) {
            val light = skin.light
            val dark = skin.dark
            Row(Modifier.matchParentSize()) {
                if (light != null && dark != null) {
                    MiniScreen(skin, light, Modifier.weight(1f).fillMaxHeight(), fab = false)
                    MiniScreen(skin, dark, Modifier.weight(1f).fillMaxHeight(), fab = true)
                } else {
                    MiniScreen(skin, p, Modifier.weight(1f).fillMaxHeight(), fab = true)
                }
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
        Row(
            Modifier.fillMaxWidth().background(LocalSkin.current.colors.card).padding(start = 12.dp, top = 8.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    skin.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = skin.type.titleFont.family(),
                    maxLines = if (compact) 1 else Int.MAX_VALUE,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!compact) Text(
                    skin.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalSkin.current.colors.textSecondary,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onPreview) { PackIcon(IconRole.HIDDEN, Icons.Filled.Visibility, contentDescription = "Preview ${skin.name}") }
            if (onDelete != null && !compact) {
                IconButton(onClick = onDelete) { PackIcon(IconRole.DELETE, Icons.Filled.Delete, contentDescription = "Delete ${skin.name}") }
            }
        }
    }
}

/** One side of a skin's small picture: a bar, a row of folders, two file rows and the round button, in [p]'s colours. */
@Composable
private fun MiniScreen(skin: Skin, p: Palette, modifier: Modifier = Modifier, fab: Boolean) {
    Box(modifier.background(p.background.toColor())) {
        if (skin.backdrop.kind == BackdropKind.GRADIENT && skin.backdrop.colors.size >= 2) {
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(skin.backdrop.colors.map { it.toColor() })))
            Box(Modifier.matchParentSize().background(p.background.toColor().copy(alpha = skin.backdrop.dim)))
        }
        Column(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // The top bar: the menu and a title.
            Row(
                Modifier.fillMaxWidth().height(16.dp)
                    .clip(RoundedCornerShape((skin.shape.button / 3).dp))
                    .background(p.bar.toColor().copy(alpha = if (skin.style == SkinStyle.GLASS) skin.surface.barOpacity else 1f))
                    .padding(horizontal = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(p.text.toColor()))
                Spacer(Modifier.width(5.dp))
                Box(Modifier.width(28.dp).height(4.dp).clip(CircleShape).background(p.text.toColor()))
            }
            // Folders, in the skin's folder colour.
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                repeat(3) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Filled.Folder, contentDescription = null, tint = p.folder.toColor(), modifier = Modifier.size(22.dp))
                        Box(Modifier.width(16.dp).height(3.dp).clip(CircleShape).background(p.textSecondary.toColor()))
                    }
                }
            }
            // File rows on the skin's cards, with its corner and outline.
            val rowShape = RoundedCornerShape((skin.shape.card / 2.5f).dp)
            for (tint in listOf(p.kindImage, p.kindDocument)) {
                Row(
                    Modifier.fillMaxWidth().height(24.dp).clip(rowShape)
                        .background(p.card.toColor().copy(alpha = skin.surface.cardOpacity))
                        .then(if (skin.surface.outline > 0f) Modifier.border(1.dp, p.line.toColor(), rowShape) else Modifier)
                        .padding(horizontal = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(12.dp).clip(RoundedCornerShape((skin.shape.thumbnail / 2).dp)).background(tint.toColor()))
                    Spacer(Modifier.width(5.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Box(Modifier.width(34.dp).height(4.dp).clip(CircleShape).background(p.text.toColor()))
                        Box(Modifier.width(20.dp).height(3.dp).clip(CircleShape).background(p.textSecondary.toColor()))
                    }
                }
            }
        }
        if (fab) {
            Box(
                Modifier.align(Alignment.BottomEnd).padding(8.dp).size(20.dp)
                    .clip(RoundedCornerShape((skin.shape.button / 2).dp)).background(p.accent.toColor()),
            )
        }
    }
}

/** Where MiXplorer themes usually sit, and the search through them. */
private object MixThemes {
    private val roots = listOf("MIX", "MiXplorer", "Download", "Documents", "Themes").map {
        java.io.File(android.os.Environment.getExternalStorageDirectory(), it)
    }

    /** The .mit files under the usual folders, a few levels deep, at most 200. */
    fun find(): List<java.io.File> {
        val out = ArrayList<java.io.File>()
        fun walk(dir: java.io.File, depth: Int) {
            if (out.size >= 200) return
            val children = dir.listFiles() ?: return
            for (f in children) {
                if (f.isDirectory) { if (depth < 4 && !f.name.startsWith('.')) walk(f, depth + 1) }
                else if (f.name.endsWith(".mit", ignoreCase = true) && f.length() < 20_000_000) out += f
            }
        }
        roots.filter { it.isDirectory }.forEach { walk(it, 0) }
        return out.distinctBy { it.canonicalPath }
    }
}

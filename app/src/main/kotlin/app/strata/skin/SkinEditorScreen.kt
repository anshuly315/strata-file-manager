package app.strata.skin

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.strata.feel.unspoken
import app.strata.feel.slides
import app.strata.feel.ChoiceChip
import app.strata.feel.turns
import app.strata.browser.rowTextColors
import app.strata.browser.selectedLook
import androidx.compose.ui.graphics.RectangleShape
import app.strata.motion.BackSwipe
import app.strata.motion.LocalMotion
import app.strata.motion.foldIn
import app.strata.motion.foldOut
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import app.strata.motion.MovingDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import app.strata.feel.FeelSwitch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.strata.browser.KindIcon
import app.strata.vfs.FileEntry
import kotlin.math.roundToInt

private val SkinSaver = Saver<Skin, String>(save = { SkinJson.encode(it) }, restore = { runCatching { SkinJson.decode(it) }.getOrNull() })

/**
 * Edits a copy of a skin with a live preview on top: colours, look, shape, backdrop, type,
 * lists and icons, motion, and the raw JSON. Nothing changes until Save.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SkinEditorScreen(start: Skin, systemDark: Boolean, onSave: (Skin) -> Unit, onClose: () -> Unit) {
    var draft by rememberSaveable(stateSaver = SkinSaver) { mutableStateOf(start) }
    // Which set of colours is on the bench: a skin can carry light colours, dark colours or both.
    var editDark by rememberSaveable { mutableStateOf(start.isDark(systemDark)) }
    var confirmClose by remember { mutableStateOf(false) }
    var json by remember { mutableStateOf(false) }
    val colors = LocalSkin.current.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // A picked photo is copied into the app's storage first, so the skin keeps it if the original goes.
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val kept = withContext(Dispatchers.IO) { BackdropPhotos.keep(context, uri) }
                if (kept != null) draft = draft.copy(backdrop = draft.backdrop.copy(kind = BackdropKind.PHOTO, image = kept))
            }
        }
    }
    val dirty = draft != start
    val palette = (if (editDark) draft.dark else draft.light) ?: draft.palette(editDark)
    fun setPalette(p: Palette) {
        draft = if (editDark) draft.copy(dark = p) else draft.copy(light = p)
    }
    val close: () -> Unit = {
        if (dirty) {
            confirmClose = true
        } else {
            onClose()
        }
    }

    BackHandler(dirty, onBack = close)
    BackSwipe(enabled = !dirty, onBack = close)

    SkinBackdrop {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = colors.text,
            topBar = {
                TopAppBar(
                    colors = skinTopBarColors(),
                    navigationIcon = { IconButton(onClick = close) { PackIcon(IconRole.CLOSE, Icons.Filled.Close, contentDescription = "Close the editor") } },
                    title = { Text(barTitle("Edit skin")) },
                    actions = {
                        TextButton(onClick = { onSave(draft) }, enabled = draft.name.isNotBlank(), colors = barTextButtonColors()) { Text("Save") }
                    },
                )
            },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                SkinListPreview(draft, editDark, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Section("About", startOpen = true) {
                        OutlinedTextField(
                            value = draft.name,
                            onValueChange = { draft = draft.copy(name = it.take(40)) },
                            label = { Text("Name") },
                            singleLine = true,
                            isError = draft.name.isBlank(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            ChoiceChip(selected = !editDark, enabled = draft.light != null, onClick = { editDark = false }, label = { Text("Light colours") })
                            ChoiceChip(selected = editDark, enabled = draft.dark != null, onClick = { editDark = true }, label = { Text("Dark colours") })
                        }
                        val missingDark = draft.dark == null
                        if (missingDark || draft.light == null) {
                            TextButton(onClick = {
                                val made = derive(palette, toDark = missingDark)
                                draft = if (missingDark) draft.copy(dark = made) else draft.copy(light = made)
                                editDark = missingDark
                            }) { Text(if (missingDark) "Add dark colours" else "Add light colours") }
                            Text(
                                if (missingDark) "This skin is light only: it stays light when the phone is in dark mode." else "This skin is dark only: it stays dark in light mode.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary,
                            )
                        }
                    }

                    Section(if (editDark) "Colours (dark)" else "Colours (light)", startOpen = true) {
                        val suggestions = remember(palette) {
                            listOf(palette.accent, palette.accent2, palette.accent3, palette.background, palette.card, palette.text).distinct()
                        }
                        ColourRow("Background", palette.background, suggestions) { setPalette(palette.copy(background = it)) }
                        ColourRow("Cards", palette.card, suggestions) { setPalette(palette.copy(card = it)) }
                        ColourRow("Bars", palette.bar, suggestions) { setPalette(palette.copy(bar = it)) }
                        ColourRow("Text", palette.text, suggestions) { setPalette(palette.copy(text = it)) }
                        ColourRow("Secondary text", palette.textSecondary, suggestions) { setPalette(palette.copy(textSecondary = it)) }
                        ColourRow("Lines", palette.line, suggestions) { setPalette(palette.copy(line = it)) }
                        ColourRow("Accent", palette.accent, suggestions) { setPalette(palette.copy(accent = it)) }
                        ColourRow("Text on accent", palette.onAccent, suggestions) { setPalette(palette.copy(onAccent = it)) }
                        ColourRow("Second accent", palette.accent2, suggestions) { setPalette(palette.copy(accent2 = it)) }
                        ColourRow("Third accent", palette.accent3, suggestions) { setPalette(palette.copy(accent3 = it)) }
                        ColourRow("Folders", palette.folder, suggestions) { setPalette(palette.copy(folder = it)) }
                        ColourRow("Errors", palette.error, suggestions) { setPalette(palette.copy(error = it)) }
                        val issues = remember(palette) { ContrastCheck.issues(palette) }
                        if (issues.isEmpty()) {
                            Text("Contrast is fine: all text is easy to read.", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                        } else {
                            Text(
                                "Hard to read: " + issues.joinToString(", ") { "${it.what} (%.1f:1)".format(it.ratio) },
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.error,
                            )
                            SkinTonalButton(onClick = { setPalette(ContrastCheck.fix(palette)) }) { Text("Fix contrast") }
                        }
                        Switch2("Take the accent from the wallpaper", "Android 12 and newer. The accent colours above are then ignored.", draft.dynamicColor) {
                            draft = draft.copy(dynamicColor = it)
                        }
                    }

                    Section(if (editDark) "Every part (dark)" else "Every part (light)") {
                        Text(
                            "Give any part of the screen a colour of its own. A part left alone follows the colours above.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                        )
                        val ready = remember(palette) {
                            listOf(palette.accent, palette.onAccent, palette.text, palette.textSecondary, palette.background, palette.card, palette.bar).distinct()
                        }
                        for ((group, parts) in Part.entries.groupBy { it.group }) {
                            Text(group, style = MaterialTheme.typography.labelLarge, color = colors.accent, modifier = Modifier.padding(top = 8.dp))
                            for (part in parts) {
                                PartRow(part.label, palette.parts[part], ready) { picked ->
                                    setPalette(palette.copy(parts = if (picked == null) palette.parts - part else palette.parts + (part to picked)))
                                }
                            }
                        }
                        if (palette.parts.isNotEmpty()) {
                            TextButton(onClick = { setPalette(palette.copy(parts = emptyMap())) }) { Text("Hand every part back to the skin") }
                        }
                    }

                    Section("File kind colours") {
                        val none = emptyList<String>()
                        ColourRow("Images", palette.kindImage, none) { setPalette(palette.copy(kindImage = it)) }
                        ColourRow("Videos", palette.kindVideo, none) { setPalette(palette.copy(kindVideo = it)) }
                        ColourRow("Audio", palette.kindAudio, none) { setPalette(palette.copy(kindAudio = it)) }
                        ColourRow("Documents", palette.kindDocument, none) { setPalette(palette.copy(kindDocument = it)) }
                        ColourRow("Archives", palette.kindArchive, none) { setPalette(palette.copy(kindArchive = it)) }
                        ColourRow("Apps", palette.kindApp, none) { setPalette(palette.copy(kindApp = it)) }
                        ColourRow("Code", palette.kindCode, none) { setPalette(palette.copy(kindCode = it)) }
                        ColourRow("Other files", palette.kindOther, none) { setPalette(palette.copy(kindOther = it)) }
                    }

                    Section("Look") {
                        Chips("Style", SkinStyle.entries.toList(), draft.style, { styleLabel(it) }) { draft = draft.copy(style = it) }
                        if (draft.style == SkinStyle.GLASS) {
                            val looks = listOf("Soft" to Glass.Soft, "Frosted" to Glass.Frosted, "Crystal" to Glass.Crystal, "Liquid" to Glass.Liquid)
                            Chips("Glass", looks, looks.firstOrNull { it.second == draft.glass }, { it?.first ?: "Custom" }) {
                                if (it != null) draft = draft.copy(glass = it.second)
                            }
                            Text("Glass needs Android 13. Lower the bar opacity so the files show through.", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                        }
                        Slide("Card opacity", draft.surface.cardOpacity, 0.2f..1f, { "${(it * 100).roundToInt()}%" }) {
                            draft = draft.copy(surface = draft.surface.copy(cardOpacity = it))
                        }
                        Slide("Bar opacity", draft.surface.barOpacity, 0.2f..1f, { "${(it * 100).roundToInt()}%" }) {
                            draft = draft.copy(surface = draft.surface.copy(barOpacity = it))
                        }
                        Slide("Outline around cards", draft.surface.outline, 0f..3f, { if (it < 0.05f) "None" else "%.1f".format(it) }) {
                            draft = draft.copy(surface = draft.surface.copy(outline = (it * 2).roundToInt() / 2f))
                        }
                        Slide("Accent tint on cards and bars", draft.surface.tonalTint, 0f..0.3f, { "${(it * 100).roundToInt()}%" }) {
                            draft = draft.copy(surface = draft.surface.copy(tonalTint = it))
                        }
                    }

                    Section("Bars") {
                        Switch2(
                            "Title bar filled with the accent",
                            if (draft.style == SkinStyle.GLASS) "Glass skins keep their glass bar, so this has no effect here." else "The title and buttons turn to the colour that reads on it.",
                            draft.bars.accentTitle,
                        ) { draft = draft.copy(bars = draft.bars.copy(accentTitle = it)) }
                        Switch2("Titles and tab names in capitals", null, draft.bars.upperCase) { draft = draft.copy(bars = draft.bars.copy(upperCase = it)) }
                        Switch2("Search field as a pill", "Off: a box with the skin's corners.", draft.bars.searchPill) {
                            draft = draft.copy(bars = draft.bars.copy(searchPill = it))
                        }
                    }

                    Section("Shape") {
                        Slide("Card corners", draft.shape.card.toFloat(), 0f..32f, { "${it.roundToInt()}" }) {
                            draft = draft.copy(shape = draft.shape.copy(card = it.roundToInt()))
                        }
                        Slide("Icon corners", draft.shape.thumbnail.toFloat(), 0f..24f, { "${it.roundToInt()}" }) {
                            draft = draft.copy(shape = draft.shape.copy(thumbnail = it.roundToInt()))
                        }
                        Slide("Button corners", draft.shape.button.toFloat(), 0f..28f, { "${it.roundToInt()}" }) {
                            draft = draft.copy(shape = draft.shape.copy(button = it.roundToInt()))
                        }
                        Slide("Dialog corners", draft.shape.dialog.toFloat(), 0f..36f, { "${it.roundToInt()}" }) {
                            draft = draft.copy(shape = draft.shape.copy(dialog = it.roundToInt()))
                        }
                    }

                    Section("Backdrop") {
                        Chips("Behind everything", BackdropKind.entries.toList(), draft.backdrop.kind, { backdropLabel(it) }) { kind ->
                            when (kind) {
                                BackdropKind.NONE -> draft = draft.copy(backdrop = draft.backdrop.copy(kind = kind))
                                BackdropKind.GRADIENT -> {
                                    val stops = draft.backdrop.colors.takeIf { it.size >= 2 } ?: listOf(palette.accent, palette.background)
                                    draft = draft.copy(backdrop = draft.backdrop.copy(kind = kind, colors = stops))
                                }
                                // A photo already chosen comes back; otherwise ask for one.
                                BackdropKind.PHOTO -> if (draft.backdrop.image.isNotEmpty()) {
                                    draft = draft.copy(backdrop = draft.backdrop.copy(kind = kind))
                                } else {
                                    photoPicker.launch("image/*")
                                }
                            }
                        }
                        when (draft.backdrop.kind) {
                            BackdropKind.GRADIENT -> {
                                val stops = draft.backdrop.colors
                                val ready = listOf(palette.accent, palette.accent2, palette.accent3, palette.background)
                                stops.forEachIndexed { index, stop ->
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(Modifier.weight(1f)) {
                                            ColourRow(
                                                when (index) {
                                                    0 -> "Top"
                                                    stops.lastIndex -> "Bottom"
                                                    else -> "Middle $index"
                                                },
                                                stop, ready,
                                            ) { picked ->
                                                draft = draft.copy(backdrop = draft.backdrop.copy(colors = stops.toMutableList().also { it[index] = picked }))
                                            }
                                        }
                                        if (index != 0 && index != stops.lastIndex) {
                                            IconButton(onClick = {
                                                draft = draft.copy(backdrop = draft.backdrop.copy(colors = stops.filterIndexed { i, _ -> i != index }))
                                            }) { PackIcon(IconRole.CLOSE, Icons.Filled.Close, contentDescription = "Remove this colour") }
                                        }
                                    }
                                }
                                if (stops.size < 5) {
                                    TextButton(onClick = {
                                        // The new colour goes in before the bottom one, half way between its neighbours.
                                        val between = Colors.toHex(Colors.mix(Colors.parse(stops[stops.lastIndex - 1]) ?: 0, Colors.parse(stops.last()) ?: 0, 0.5f))
                                        draft = draft.copy(backdrop = draft.backdrop.copy(colors = stops.dropLast(1) + between + stops.last()))
                                    }) { Text("Add a colour") }
                                }
                            }
                            BackdropKind.PHOTO -> {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SkinTonalButton(onClick = { photoPicker.launch("image/*") }) { Text("Change photo") }
                                    TextButton(onClick = {
                                        scope.launch {
                                            val pixels = withContext(Dispatchers.IO) { BackdropPhotos.pixels(draft.backdrop.image) }
                                            if (pixels != null) {
                                                draft = draft.copy(
                                                    light = if (draft.light != null) PhotoPalette.from(pixels, dark = false).copy(parts = draft.light?.parts.orEmpty()) else null,
                                                    dark = if (draft.dark != null) PhotoPalette.from(pixels, dark = true).copy(parts = draft.dark?.parts.orEmpty()) else null,
                                                    dynamicColor = false,
                                                )
                                            }
                                        }
                                    }) { Text("Take colours from the photo") }
                                }
                                Slide("Blur", draft.backdrop.blur.toFloat(), 0f..40f, { if (it < 1f) "Off" else "${it.roundToInt()}" }) {
                                    draft = draft.copy(backdrop = draft.backdrop.copy(blur = it.roundToInt()))
                                }
                                Text("Blur needs Android 12. The photo stays on this phone: a shared skin file doesn't carry it.", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                            }
                            BackdropKind.NONE -> Unit
                        }
                        if (draft.backdrop.kind != BackdropKind.NONE) {
                            Slide("Fade toward the background", draft.backdrop.dim, 0f..0.9f, { "${(it * 100).roundToInt()}%" }) {
                                draft = draft.copy(backdrop = draft.backdrop.copy(dim = it))
                            }
                        }
                        Chips("Drawing on top", Scene.entries.toList(), draft.backdrop.scene, { it.label }) {
                            draft = draft.copy(backdrop = draft.backdrop.copy(scene = it))
                        }
                        Text("Lower the card and bar opacity under Look to let the backdrop show.", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                    }

                    Section("Type") {
                        Chips("Titles", FontChoice.entries.toList(), draft.type.titleFont, { it.label }, font = { it.family() }) {
                            draft = draft.copy(type = draft.type.copy(titleFont = it))
                        }
                        Chips("Text", FontChoice.entries.toList(), draft.type.bodyFont, { it.label }, font = { it.family() }) {
                            draft = draft.copy(type = draft.type.copy(bodyFont = it))
                        }
                        Slide("Text size", draft.type.scale, 0.85f..1.3f, { "${(it * 100).roundToInt()}%" }) {
                            draft = draft.copy(type = draft.type.copy(scale = (it * 20).roundToInt() / 20f))
                        }
                    }

                    Section("Lists and icons") {
                        Slide("Row height", draft.layout.rowHeight.toFloat(), 44f..88f, { "${it.roundToInt()}" }) {
                            draft = draft.copy(layout = draft.layout.copy(rowHeight = it.roundToInt()))
                        }
                        Switch2("Each row on its own card", null, draft.layout.rowCards) { draft = draft.copy(layout = draft.layout.copy(rowCards = it)) }
                        Switch2("Lines between rows", null, draft.layout.dividers) { draft = draft.copy(layout = draft.layout.copy(dividers = it)) }
                        Switch2(
                            "Rows joined into one rounded list",
                            "Each row on its own surface, big corners outside and small ones between rows. Used when rows are neither cards nor lined, and the card corner is 8 or more.",
                            draft.layout.rowJoined,
                        ) { draft = draft.copy(layout = draft.layout.copy(rowJoined = it)) }
                        Switch2("Names in bold", null, draft.layout.boldNames) { draft = draft.copy(layout = draft.layout.copy(boldNames = it)) }
                        Chips("Selected row", SelectedRow.entries.toList(), draft.layout.selected, { it.label }) {
                            draft = draft.copy(layout = draft.layout.copy(selected = it))
                        }
                        Chips("Progress bars", ProgressBars.entries.toList(), draft.progressBars, { it.label }) {
                            draft = draft.copy(layout = draft.layout.copy(progress = it))
                        }
                        Slide("Icon size", draft.layout.iconScale, 0.7f..1.4f, { "${(it * 100).roundToInt()}%" }) {
                            draft = draft.copy(layout = draft.layout.copy(iconScale = (it * 20).roundToInt() / 20f))
                        }
                        Switch2("One colour for every file type", "All file icons take the accent colour. Folders keep theirs. Icon pack pictures turn one-colour too.", draft.layout.oneKindColor) {
                            draft = draft.copy(layout = draft.layout.copy(oneKindColor = it))
                        }
                        Chips("Icons", IconSet.entries.filter { IconPacks.available(LocalContext.current, it) }, draft.layout.iconSet, { it.label }) { draft = draft.copy(layout = draft.layout.copy(iconSet = it)) }
                        if (!draft.layout.iconSet.drawn) {
                            Chips("Icon badge", IconStyle.entries.toList(), draft.layout.iconStyle, { it.label }) {
                                draft = draft.copy(layout = draft.layout.copy(iconStyle = it))
                            }
                            Chips("Icon shape", IconShape.entries.toList(), draft.layout.iconShape, { it.label }) {
                                draft = draft.copy(layout = draft.layout.copy(iconShape = it))
                            }
                            Switch2("Folders without a badge", "Just a larger folder icon, like a desktop.", draft.layout.bareFolders) {
                                draft = draft.copy(layout = draft.layout.copy(bareFolders = it))
                            }
                            Switch2("Files without a badge", "Just a larger type icon. Photos and videos keep their thumbnails.", draft.layout.bareFiles) {
                                draft = draft.copy(layout = draft.layout.copy(bareFiles = it))
                            }
                            if (draft.layout.iconStyle == IconStyle.TONAL) {
                                Slide("Badge colour strength", draft.layout.badgeStrength, 0.3f..3f, { "${(it * 100).roundToInt()}%" }) {
                                    draft = draft.copy(layout = draft.layout.copy(badgeStrength = (it * 10).roundToInt() / 10f))
                                }
                            }
                        }
                    }

                    Section("Motion") {
                        Chips("Movement", MotionStyle.entries.toList(), draft.motion.style, { motionLabel(it) }) {
                            draft = draft.copy(motion = draft.motion.copy(style = it))
                        }
                        Slide("Speed", draft.motion.speed, 0.5f..2f, { "%.2f×".format(it) }) {
                            draft = draft.copy(motion = draft.motion.copy(speed = (it * 20).roundToInt() / 20f))
                        }
                    }

                    Section("Advanced") {
                        Text(
                            "Every setting of the skin as text, including the ones without a control here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                        )
                        SkinTonalButton(onClick = { json = true }) { Text("Edit as JSON") }
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }

    if (json) {
        JsonDialog(draft, onDismiss = { json = false }) {
            draft = it
            if (it.light == null) editDark = true
            if (it.dark == null) editDark = false
            json = false
        }
    }
    if (confirmClose) {
        MovingDialog(
            onDismissRequest = { confirmClose = false },
            title = { Text("Discard your changes?") },
            text = { Text("Your edits to this skin will be lost.") },
            confirmButton = { TextButton(onClick = { confirmClose = false; onClose() }) { Text("Discard") } },
            dismissButton = { TextButton(onClick = { confirmClose = false }) { Text("Keep editing") } },
        )
    }
}

private fun styleLabel(style: SkinStyle) = when (style) {
    SkinStyle.MATERIAL -> "Material"
    SkinStyle.EXPRESSIVE -> "Expressive"
    SkinStyle.GLASS -> "Glass"
    SkinStyle.FLAT -> "Flat"
    SkinStyle.SOFT -> "Soft raised"
}

private fun backdropLabel(kind: BackdropKind) = when (kind) {
    BackdropKind.NONE -> "Plain background"
    BackdropKind.GRADIENT -> "Gradient"
    BackdropKind.PHOTO -> "Photo"
}

private fun motionLabel(style: MotionStyle) = when (style) {
    MotionStyle.NONE -> "Still"
    MotionStyle.SMOOTH -> "Smooth"
    MotionStyle.SPRINGY -> "Springy"
}

/** A starting point for the missing light or dark colours: neutral surfaces, the same accents, readable text. */
private fun derive(from: Palette, toDark: Boolean): Palette = ContrastCheck.fix(
    if (toDark) {
        from.copy(background = "#121316", card = "#1E2025", bar = "#1E2025", text = "#ECEDF0", textSecondary = "#B4B7BE", line = "#3A3D44")
    } else {
        from.copy(background = "#FCFCFE", card = "#F1F2F6", bar = "#F1F2F6", text = "#1B1C1F", textSecondary = "#50535A", line = "#CDD0D6")
    },
)

/** A small file list drawn with the draft skin, in the colours being edited. */
@Composable
internal fun SkinListPreview(skin: Skin, dark: Boolean, modifier: Modifier = Modifier, height: androidx.compose.ui.unit.Dp = 236.dp, files: List<FileEntry>? = null) {
    // Showing only one set of colours makes the theme use it whatever mode the phone is in.
    val shown = remember(skin, dark) {
        if (dark && skin.dark != null) skin.copy(light = null) else if (!dark && skin.light != null) skin.copy(dark = null) else skin
    }
    val samples = files ?: remember {
        listOf(
            FileEntry("/preview/Photos", "Photos", true, 0, 0),
            FileEntry("/preview/Report.pdf", "Report.pdf", false, 0, 0),
            FileEntry("/preview/Song.mp3", "Song.mp3", false, 0, 0),
        )
    }
    SkinTheme(shown) {
        val active = LocalSkin.current
        val colors = active.colors
        SkinBackdrop(modifier.fillMaxWidth().height(height).clip(Corner.TILE.shape).border(1.dp, colors.line, Corner.TILE.shape)) {
            Column {
                Row(
                    Modifier.fillMaxWidth().background(skinBarColor()).padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        barTitle(skin.name.ifBlank { "Skin" }),
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.barText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    PackIcon(IconRole.SEARCH, Icons.Filled.Search, contentDescription = null, tint = colors.barIcons)
                }
                Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Internal storage  ›  ", style = MaterialTheme.typography.labelMedium, color = colors.pathText)
                    Text("Download", style = MaterialTheme.typography.labelMedium, color = colors.pathCurrent, fontWeight = FontWeight.SemiBold)
                }
                val joined = Joined.on(active.skin)
                Column(
                    Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(if (active.skin.layout.rowCards) 6.dp else if (joined) Joined.Gap else 0.dp),
                ) {
                    for ((index, entry) in samples.withIndex()) {
                        // The last row is shown selected, so the skin's way of marking a selection can be seen.
                        val selected = index == samples.lastIndex
                        val shape: androidx.compose.ui.graphics.Shape = when {
                            active.skin.layout.rowCards -> RoundedCornerShape(active.skin.shape.card.dp)
                            joined -> Joined.shape(index, samples.size, active.skin.shape.card, small = true)
                            else -> RectangleShape
                        }
                        val (nameColor, detailColor) = rowTextColors(selected)
                        val row = Modifier.fillMaxWidth().heightIn(min = 40.dp)
                        Row(
                            (if (active.skin.layout.rowCards) row.skinCard() else if (joined) row.joinedRow(shape) else row)
                                .selectedLook(selected, shape).padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            KindIcon(entry, selected, 32.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    entry.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = nameColor,
                                    fontWeight = if (active.skin.layout.boldNames) FontWeight.SemiBold else null,
                                    maxLines = 1,
                                )
                                Text(if (index == 0) "12 items" else "2.4 MB", style = MaterialTheme.typography.bodySmall, color = detailColor, maxLines = 1)
                            }
                            if (index == 1) {
                                Box(
                                    Modifier.clip(RoundedCornerShape(active.skin.shape.button.dp)).background(colors.accent).padding(horizontal = 12.dp, vertical = 6.dp),
                                ) { Text("Open", color = colors.onAccent, style = MaterialTheme.typography.labelLarge) }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A card that folds: title on top, controls underneath. */
@Composable
private fun Section(title: String, startOpen: Boolean = false, content: @Composable () -> Unit) {
    var open by rememberSaveable(title) { mutableStateOf(startOpen) }
    Column(Modifier.fillMaxWidth().skinCard()) {
        Row(
            Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Icon(
                Icons.Filled.ExpandMore,
                contentDescription = if (open) "Fold" else "Open",
                modifier = Modifier.graphicsLayer { rotationZ = if (open) 180f else 0f },
            )
        }
        AnimatedVisibility(visible = open, enter = foldIn(LocalMotion.current), exit = foldOut(LocalMotion.current)) {
            Column(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) { content() }
        }
    }
}

@Composable
private fun <T> Chips(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    font: (T) -> FontFamily? = { null },
    onPick: (T) -> Unit,
) {
    Column {
        Text(title, style = MaterialTheme.typography.labelLarge)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (option in options) {
                ChoiceChip(selected = option == selected, onClick = { onPick(option) }, label = { Text(label(option), fontFamily = font(option)) })
            }
        }
    }
}

@Composable
private fun Slide(title: String, value: Float, range: ClosedFloatingPointRange<Float>, show: (Float) -> String, onChange: (Float) -> Unit) {
    Column {
        Row(Modifier.unspoken()) {
            Text(title, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            Text(show(value), style = MaterialTheme.typography.labelLarge, color = LocalSkin.current.colors.textSecondary)
        }
        Slider(value = value.coerceIn(range.start, range.endInclusive), onValueChange = onChange, valueRange = range, modifier = Modifier.slides(title, show(value)))
    }
}

@Composable
private fun Switch2(title: String, note: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.turns(checked, onChange = onChange), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = LocalSkin.current.colors.textSecondary)
        }
        FeelSwitch(checked = checked, onCheckedChange = null, modifier = Modifier.padding(start = 12.dp))
    }
}

/** One colour of the skin: a dot, its name and its code. A tap opens the colour picker. */
@Composable
private fun ColourRow(label: String, hex: String, suggestions: List<String>, onChange: (String) -> Unit) {
    val colors = LocalSkin.current.colors
    var picking by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clip(Corner.SMALL.shape).clickable { picking = true }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(28.dp).clip(CircleShape).background(hex.toColor()).border(1.dp, colors.line, CircleShape))
        Spacer(Modifier.width(12.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(hex.uppercase(), style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, fontFamily = FontFamily.Monospace)
    }
    if (picking) {
        ColourDialog(label, hex, suggestions, onDismiss = { picking = false }) {
            onChange(it)
            picking = false
        }
    }
}

/** One part of the screen: its own colour if it has one, with a cross to hand it back to the skin. */
@Composable
private fun PartRow(label: String, hex: String?, suggestions: List<String>, onChange: (String?) -> Unit) {
    val colors = LocalSkin.current.colors
    var picking by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clip(Corner.SMALL.shape).clickable { picking = true }.padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(28.dp).clip(CircleShape).background(hex?.toColor() ?: Color.Transparent).border(1.dp, colors.line, CircleShape),
        )
        Spacer(Modifier.width(12.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        if (hex == null) {
            Text("From the skin", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, modifier = Modifier.padding(vertical = 14.dp))
        } else {
            Text(hex.uppercase(), style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, fontFamily = FontFamily.Monospace)
            IconButton(onClick = { onChange(null) }) { PackIcon(IconRole.CLOSE, Icons.Filled.Close, contentDescription = "Hand $label back to the skin") }
        }
    }
    if (picking) {
        ColourDialog(label, hex ?: suggestions.firstOrNull() ?: "#808080", suggestions, onDismiss = { picking = false }) {
            onChange(it)
            picking = false
        }
    }
}

/** Pick a colour by hue, strength and brightness, by its code, or from a row of ready ones. */
@Composable
private fun ColourDialog(title: String, initial: String, suggestions: List<String>, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val colors = LocalSkin.current.colors
    val start = remember(initial) { FloatArray(3).also { android.graphics.Color.colorToHSV(Colors.parse(initial) ?: 0, it) } }
    var hue by remember { mutableFloatStateOf(start[0]) }
    var strength by remember { mutableFloatStateOf(start[1]) }
    var brightness by remember { mutableFloatStateOf(start[2]) }
    val argb = android.graphics.Color.HSVToColor(floatArrayOf(hue, strength, brightness))
    val hex = "#%06X".format(argb and 0xFFFFFF)
    var typed by remember { mutableStateOf(hex) }
    fun take(code: String) {
        val parsed = Colors.parse(code) ?: return
        val hsv = FloatArray(3).also { android.graphics.Color.colorToHSV(parsed, it) }
        hue = hsv[0]; strength = hsv[1]; brightness = hsv[2]
        typed = "#%06X".format(parsed and 0xFFFFFF)
    }
    MovingDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.fillMaxWidth().height(44.dp).clip(Corner.ROW.shape).background(Color(argb)).border(1.dp, colors.line, Corner.ROW.shape))
                Text("Hue", style = MaterialTheme.typography.labelMedium, modifier = Modifier.unspoken())
                Slider(value = hue, onValueChange = { hue = it; typed = hexOf(it, strength, brightness) }, valueRange = 0f..360f, modifier = Modifier.slides("Hue"))
                Text("Strength", style = MaterialTheme.typography.labelMedium, modifier = Modifier.unspoken())
                Slider(value = strength, onValueChange = { strength = it; typed = hexOf(hue, it, brightness) }, modifier = Modifier.slides("Strength"))
                Text("Brightness", style = MaterialTheme.typography.labelMedium, modifier = Modifier.unspoken())
                Slider(value = brightness, onValueChange = { brightness = it; typed = hexOf(hue, strength, it) }, modifier = Modifier.slides("Brightness"))
                OutlinedTextField(
                    value = typed,
                    onValueChange = { text ->
                        typed = text.take(7)
                        if (text.length == 7) take(text)
                    },
                    label = { Text("Code") },
                    singleLine = true,
                    isError = Colors.parse(typed) == null,
                )
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                    for (code in (suggestions + NamedColours.map { it.second } + listOf("#FFFFFF", "#000000")).distinct()) {
                        val name = NamedColours.firstOrNull { it.second == code }?.first ?: when (code) { "#FFFFFF" -> "White"; "#000000" -> "Black"; else -> "Colour $code" }
                        // A small dot with a finger's room round it.
                        Box(
                            Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) { take(code) }.semantics { contentDescription = name },
                            contentAlignment = Alignment.Center,
                        ) { Box(Modifier.size(32.dp).clip(CircleShape).background(code.toColor()).border(1.dp, colors.line, CircleShape)) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onPick(hex) }) { Text("Use") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun hexOf(hue: Float, strength: Float, brightness: Float): String =
    "#%06X".format(android.graphics.Color.HSVToColor(floatArrayOf(hue, strength, brightness)) and 0xFFFFFF)

/** The whole skin as text. Apply checks it first and says what is wrong. */
@Composable
private fun JsonDialog(skin: Skin, onDismiss: () -> Unit, onApply: (Skin) -> Unit) {
    var text by remember { mutableStateOf(SkinJson.encode(skin)) }
    var problem by remember { mutableStateOf<String?>(null) }
    MovingDialog(
        onDismissRequest = onDismiss,
        title = { Text("Skin as JSON") },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it; problem = null },
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    isError = problem != null,
                    modifier = Modifier.fillMaxWidth().height(360.dp),
                )
                problem?.let { Text(it, color = LocalSkin.current.colors.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                try {
                    // The id stays the skin's own, so saving still replaces the same skin.
                    onApply(SkinJson.decode(text).copy(id = skin.id))
                } catch (e: IllegalArgumentException) {
                    problem = e.message
                }
            }) { Text("Apply") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

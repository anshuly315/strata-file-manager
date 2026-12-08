package app.strata.skin

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.strata.motion.LocalMotion
import app.strata.motion.MotionChoice
import app.strata.motion.rememberPressFeel
import app.strata.motion.squeeze
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SkinsScreen(store: SkinStore, onBack: () -> Unit) {
    val current by store.current.collectAsStateWithLifecycle()
    val userSkins by store.userSkins.collectAsStateWithLifecycle()
    val motionChoice by store.motion.collectAsStateWithLifecycle()
    val motion = LocalMotion.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val systemDark = isSystemInDarkTheme()

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val message = try {
                val text = context.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }
                val skin = store.import(text)
                store.select(skin)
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

    SkinBackdrop {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = LocalSkin.current.colors.text,
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = skinBarColor()),
                    navigationIcon = {
                        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                    },
                    title = { Text("Skins") },
                    actions = {
                        IconButton(onClick = { importer.launch(arrayOf("application/json", "text/plain", "*/*")) }) {
                            Icon(Icons.Filled.FileDownload, contentDescription = "Import skin file")
                        }
                        IconButton(onClick = { exporter.launch("${current.id}.strataskin.json") }) {
                            Icon(Icons.Filled.FileUpload, contentDescription = "Export current skin")
                        }
                    },
                )
            },
        ) { padding ->
            LazyVerticalGrid(
                columns = GridCells.Adaptive(160.dp),
                contentPadding = PaddingValues(
                    start = 12.dp, end = 12.dp, top = padding.calculateTopPadding() + 12.dp,
                    bottom = padding.calculateBottomPadding() + 24.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "\u0000motion", span = { GridItemSpan(maxLineSpan) }) {
                    MotionPicker(motionChoice, current, onPick = store::setMotion)
                }
                items(BuiltInSkins.all + userSkins, key = { it.id }) { skin ->
                    SkinTile(
                        skin = skin,
                        systemDark = systemDark,
                        selected = skin.id == current.id,
                        onClick = { store.select(skin) },
                        onDelete = if (store.isBuiltIn(skin)) null else ({ store.delete(skin) }),
                        modifier = if (motion.enabled) Modifier.animateItem() else Modifier,
                    )
                }
            }
        }
    }
}

/** How things move: as the skin says, or always off, calm or lively. */
@Composable
private fun MotionPicker(choice: MotionChoice, skin: Skin, onPick: (MotionChoice) -> Unit) {
    val colors = LocalSkin.current.colors
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
        Text("Motion", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (option in MotionChoice.entries) {
                FilterChip(selected = option == choice, onClick = { onPick(option) }, label = { Text(option.label) })
            }
        }
        Text(
            when (choice) {
                MotionChoice.SKIN -> when (skin.motion.style) {
                    MotionStyle.NONE -> "${skin.name} keeps everything still."
                    MotionStyle.SMOOTH -> "${skin.name} glides without a bounce."
                    MotionStyle.SPRINGY -> "${skin.name} is springy: things land a little past and settle."
                }
                MotionChoice.OFF -> "Nothing moves, in every skin."
                MotionChoice.CALM -> "Everything glides without a bounce, in every skin."
                MotionChoice.LIVELY -> "Everything is springy, in every skin."
            },
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
        )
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
    modifier: Modifier = Modifier,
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
        Box(Modifier.fillMaxWidth().height(132.dp).background(p.background.toColor())) {
            if (skin.backdrop.kind == BackdropKind.GRADIENT && skin.backdrop.colors.size >= 2) {
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(skin.backdrop.colors.map { it.toColor() })))
                Box(Modifier.matchParentSize().background(p.background.toColor().copy(alpha = skin.backdrop.dim)))
            }
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    Modifier.fillMaxWidth().height(18.dp)
                        .clip(RoundedCornerShape((skin.shape.button / 3).dp))
                        .background(p.bar.toColor().copy(alpha = skin.surface.barOpacity)),
                )
                val rowShape = RoundedCornerShape((skin.shape.card / 2).dp)
                for (tint in listOf(p.folder, p.kindImage, p.accent2)) {
                    Row(
                        Modifier.fillMaxWidth().height(24.dp).clip(rowShape)
                            .background(p.card.toColor().copy(alpha = skin.surface.cardOpacity))
                            .then(
                                if (skin.surface.outline > 0f) Modifier.border(1.dp, p.line.toColor(), rowShape) else Modifier,
                            )
                            .padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.size(12.dp)
                                .clip(RoundedCornerShape((skin.shape.thumbnail / 2).dp))
                                .background(tint.toColor()),
                        )
                        Spacer(Modifier.width(6.dp))
                        Box(Modifier.width(64.dp).height(5.dp).clip(CircleShape).background(p.text.toColor()))
                    }
                }
            }
            Box(
                Modifier.align(Alignment.BottomEnd).padding(10.dp).size(22.dp)
                    .clip(RoundedCornerShape((skin.shape.button / 2).dp)).background(p.accent.toColor()),
            )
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
                Text(skin.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    skin.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalSkin.current.colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (onDelete != null) {
                IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, contentDescription = "Delete ${skin.name}") }
            } else {
                Spacer(Modifier.width(12.dp))
            }
        }
    }
}

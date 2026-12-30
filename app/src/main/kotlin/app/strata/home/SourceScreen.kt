package app.strata.home

import android.text.format.Formatter
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.EmojiEmotions
import androidx.compose.material.icons.rounded.Gif
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Timelapse
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.strata.browser.KindIcon
import app.strata.browser.openWithOtherApp
import app.strata.skin.Corner
import app.strata.skin.IconRole
import app.strata.skin.LocalSkin
import app.strata.skin.PackIcon
import app.strata.skin.SkinBackdrop
import app.strata.skin.Vivid
import app.strata.skin.barTitle
import app.strata.skin.skinCard
import app.strata.skin.skinTopBarColors
import app.strata.vfs.FileEntry
import app.strata.vfs.SourceGroup
import app.strata.vfs.SourceGroups
import app.strata.vfs.SourceShelf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Shelves whose files are best seen as pictures rather than as a list. */
private val PICTURE_SHELVES = setOf(
    SourceGroup.IMAGES, SourceGroup.VIDEOS, SourceGroup.STATUS, SourceGroup.STICKERS,
    SourceGroup.GIFS, SourceGroup.WALLPAPERS, SourceGroup.PROFILE,
)

private fun SourceGroup.look(): Triple<ImageVector, Color, Color> = when (this) {
    SourceGroup.IMAGES -> Triple(Icons.Rounded.Image, Vivid.BLUE.light, Vivid.BLUE.deep)
    SourceGroup.VIDEOS -> Triple(Icons.Rounded.PlayArrow, Vivid.CORAL.light, Vivid.CORAL.deep)
    SourceGroup.AUDIO -> Triple(Icons.Rounded.MusicNote, Vivid.PINK.light, Vivid.PINK.deep)
    SourceGroup.VOICE -> Triple(Icons.Rounded.Mic, Vivid.GREEN.light, Vivid.GREEN.deep)
    SourceGroup.DOCUMENTS -> Triple(Icons.Rounded.Description, Vivid.AMBER.light, Vivid.AMBER.deep)
    SourceGroup.STATUS -> Triple(Icons.Rounded.Timelapse, Vivid.TEAL.light, Vivid.TEAL.deep)
    SourceGroup.STICKERS -> Triple(Icons.Rounded.EmojiEmotions, Vivid.HONEY.light, Vivid.HONEY.deep)
    SourceGroup.GIFS -> Triple(Icons.Rounded.Gif, Vivid.VIOLET.light, Vivid.VIOLET.deep)
    SourceGroup.WALLPAPERS -> Triple(Icons.Rounded.Wallpaper, Vivid.INDIGO.light, Vivid.INDIGO.deep)
    SourceGroup.PROFILE -> Triple(Icons.Rounded.AccountCircle, Vivid.HAZE.light, Vivid.HAZE.deep)
    SourceGroup.ARCHIVES -> Triple(Icons.Rounded.Inventory2, Vivid.LILAC.light, Vivid.LILAC.deep)
    SourceGroup.APPS -> Triple(Icons.Rounded.Android, Vivid.MINT.light, Vivid.MINT.deep)
    SourceGroup.OTHER -> Triple(Icons.AutoMirrored.Rounded.InsertDriveFile, Vivid.GREY.light, Vivid.GREY.deep)
}

/**
 * What a chat or social app has kept (WhatsApp, Telegram…), sorted onto shelves: images, videos,
 * voice notes, stickers, wallpapers, documents. The raw folder is one tap away in the bar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SourceScreen(
    label: String,
    path: String,
    onBack: () -> Unit,
    onOpenFolder: (String) -> Unit,
    onOpenFile: (FileEntry) -> Boolean,
) {
    val context = LocalContext.current
    val colors = LocalSkin.current.colors
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val shelves by produceState<List<SourceShelf>?>(null, path) {
        value = withContext(Dispatchers.IO) { SourceGroups.scan(File(path)) }
    }
    var chosen by rememberSaveable(path) { mutableStateOf<String?>(null) }
    val list = shelves
    val shelf = list?.firstOrNull { it.group.name == chosen } ?: list?.firstOrNull()

    fun open(file: FileEntry) {
        if (!onOpenFile(file)) openWithOtherApp(context, file)?.let { problem -> scope.launch { snackbar.showSnackbar(problem) } }
    }

    SkinBackdrop {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = colors.text,
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                TopAppBar(
                    colors = skinTopBarColors(),
                    navigationIcon = { IconButton(onClick = onBack) { PackIcon(IconRole.BACK, Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
                    title = { Text(barTitle(label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    actions = {
                        IconButton(onClick = { onOpenFolder(path) }) { Icon(Icons.Filled.FolderOpen, contentDescription = "Open the folder itself") }
                    },
                )
            },
        ) { padding ->
            val pictures = shelf != null && shelf.group in PICTURE_SHELVES
            LazyVerticalGrid(
                columns = GridCells.Fixed(if (pictures) 3 else 1),
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "shelves") {
                    when {
                        list == null -> Column(Modifier.fillMaxWidth().skinCard().padding(16.dp)) {
                            Text("Sorting $label…", color = colors.textSecondary)
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(Modifier.fillMaxWidth(), color = colors.progress, trackColor = colors.progressTrack)
                        }
                        list.isEmpty() -> Text("Nothing here yet.", color = colors.textSecondary, modifier = Modifier.padding(8.dp))
                        else -> Column(Modifier.fillMaxWidth().skinCard().padding(horizontal = 4.dp, vertical = 8.dp)) {
                            // Rows of four, kept even so a short last row is centred rather than ragged.
                            for (row in list.chunked(4)) {
                                Row(Modifier.fillMaxWidth()) {
                                    val gap = (4 - row.size) / 2f
                                    if (gap > 0f) Spacer(Modifier.weight(gap))
                                    for (s in row) ShelfBadge(s, s === shelf, Modifier.weight(1f)) { chosen = s.group.name }
                                    if (gap > 0f) Spacer(Modifier.weight(gap))
                                }
                            }
                        }
                    }
                }
                if (shelf != null) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "heading:${shelf.group}") {
                        Text(
                            "${shelf.group.label} · ${shelf.files.size} · ${app.strata.settings.Sizes.short(context, shelf.bytes)}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 2.dp),
                        )
                    }
                    if (pictures) {
                        items(shelf.files, key = { it.path }) { file ->
                            Box(
                                Modifier.fillMaxWidth().aspectRatio(1f).clip(Corner.ROW.shape)
                                    .background(colors.card).clickable { open(file) },
                                contentAlignment = Alignment.Center,
                            ) {
                                KindIcon(file, selected = false, base = 104.dp)
                            }
                        }
                    } else {
                        items(shelf.files, key = { it.path }) { file ->
                            HomeFileRow(file, selected = false) { open(file) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShelfBadge(shelf: SourceShelf, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = LocalSkin.current.colors
    val (symbol, light, deep) = shelf.group.look()
    Column(
        modifier.clip(Corner.TILE.shape)
            .background(if (selected) colors.accent.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(indication = LocalIndication.current, interactionSource = null, onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(48.dp).clip(CircleShape).background(Brush.linearGradient(listOf(light, deep)))
                .then(if (selected) Modifier.border(2.dp, colors.accent, CircleShape) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Icon(symbol, contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(shelf.group.label, style = MaterialTheme.typography.labelMedium, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("${shelf.files.size}", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
    }
}

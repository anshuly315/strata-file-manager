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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import app.strata.skin.IconRole
import app.strata.skin.LocalSkin
import app.strata.skin.PackIcon
import app.strata.skin.SkinBackdrop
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
    SourceGroup.IMAGES -> Triple(Icons.Rounded.Image, Color(0xFF4FB6FF), Color(0xFF1F7AEC))
    SourceGroup.VIDEOS -> Triple(Icons.Rounded.PlayArrow, Color(0xFFFF8A5C), Color(0xFFF2512A))
    SourceGroup.AUDIO -> Triple(Icons.Rounded.MusicNote, Color(0xFFFF6FA5), Color(0xFFE0267A))
    SourceGroup.VOICE -> Triple(Icons.Rounded.Mic, Color(0xFF5FD67B), Color(0xFF239B4E))
    SourceGroup.DOCUMENTS -> Triple(Icons.Rounded.Description, Color(0xFFFFC53D), Color(0xFFF68B0B))
    SourceGroup.STATUS -> Triple(Icons.Rounded.Timelapse, Color(0xFF35C9C1), Color(0xFF0E9AA7))
    SourceGroup.STICKERS -> Triple(Icons.Rounded.EmojiEmotions, Color(0xFFFFD45C), Color(0xFFE8A20C))
    SourceGroup.GIFS -> Triple(Icons.Rounded.Gif, Color(0xFFA98BF5), Color(0xFF6C47D9))
    SourceGroup.WALLPAPERS -> Triple(Icons.Rounded.Wallpaper, Color(0xFF8C9BFF), Color(0xFF4B5BE0))
    SourceGroup.PROFILE -> Triple(Icons.Rounded.AccountCircle, Color(0xFF7FC4FF), Color(0xFF3A86D6))
    SourceGroup.ARCHIVES -> Triple(Icons.Rounded.Inventory2, Color(0xFFB79BFF), Color(0xFF7A55E0))
    SourceGroup.APPS -> Triple(Icons.Rounded.Android, Color(0xFF6EDC8C), Color(0xFF2AA457))
    SourceGroup.OTHER -> Triple(Icons.AutoMirrored.Rounded.InsertDriveFile, Color(0xFF9AA8B6), Color(0xFF5F6E7E))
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
                                Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp))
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
        modifier.clip(RoundedCornerShape(18.dp))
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

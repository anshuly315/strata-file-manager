package app.strata.browser

import app.strata.skin.IconRole
import app.strata.skin.PackIcon
import app.strata.skin.barTitle
import app.strata.skin.skinTopBarColors
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.RestoreFromTrash
import app.strata.motion.MovingDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.strata.skin.LocalSkin
import app.strata.skin.SkinBackdrop
import app.strata.skin.skinBarColor
import app.strata.vfs.Paths

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashScreen(vm: BrowserViewModel, onBack: () -> Unit) {
    val items by vm.trashItems.collectAsStateWithLifecycle()
    val colors = LocalSkin.current.colors
    val context = LocalContext.current
    var selected by remember { mutableStateOf(setOf<String>()) }
    var confirm by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var bySize by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.loadTrash() }
    val chosen = items.filter { it.id in selected }

    SkinBackdrop {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = LocalSkin.current.colors.text,
            topBar = {
                TopAppBar(
                    colors = skinTopBarColors(),
                    navigationIcon = {
                        IconButton(onClick = onBack) { PackIcon(IconRole.BACK, Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                    },
                    title = { Text(barTitle(if (chosen.isEmpty()) "Recycle bin" else "${chosen.size} selected")) },
                    actions = {
                        if (chosen.isNotEmpty()) {
                            IconButton(onClick = { vm.restore(chosen); selected = emptySet() }) {
                                PackIcon(IconRole.UNDO, Icons.Filled.RestoreFromTrash, contentDescription = "Restore")
                            }
                            IconButton(onClick = { confirm = "selected" }) {
                                PackIcon(IconRole.DELETE, Icons.Filled.DeleteForever, contentDescription = "Delete permanently")
                            }
                        } else if (items.isNotEmpty()) {
                            IconButton(onClick = { confirm = "all" }) {
                                PackIcon(IconRole.CLEAN, Icons.Filled.DeleteSweep, contentDescription = "Empty recycle bin")
                            }
                        }
                    },
                )
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                if (items.isEmpty()) {
                    Text(
                        "The recycle bin is empty.\n${if (app.strata.settings.AppSettings.binDays > 0) "Deleted files stay here for ${app.strata.settings.AppSettings.binDays} days." else "Deleted files stay here until you empty it."}",
                        modifier = Modifier.align(Alignment.Center).padding(32.dp),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.textSecondary,
                        textAlign = TextAlign.Center,
                    )
                } else Column {
                    val shown = remember(items, query, bySize) {
                        items.filter { query.isBlank() || it.name.contains(query.trim(), ignoreCase = true) || it.originalPath.contains(query.trim(), ignoreCase = true) }
                            .let { list -> if (bySize) list.sortedByDescending { it.size } else list }
                    }
                    androidx.compose.material3.OutlinedTextField(
                        // What is hidden by the search must not stay picked, or Delete would take it too.
                        query, { query = it; selected = emptySet() }, placeholder = { Text("Search the recycle bin") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                    Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${if (shown.size == 1) "1 item" else "${shown.size} items"}, ${app.strata.settings.Sizes.short(context, shown.sumOf { it.size })}", style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary, modifier = Modifier.weight(1f))
                        TextButton(onClick = { bySize = !bySize }) { Text(if (bySize) "Newest first" else "Largest first") }
                    }
                    LazyColumn {
                        items(shown, key = { it.id }) { item ->
                            val isSelected = item.id in selected
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .background(if (isSelected) colors.accent.copy(alpha = 0.18f) else Color.Transparent)
                                    .clickable { selected = if (isSelected) selected - item.id else selected + item.id }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    when {
                                        isSelected -> Icons.Filled.CheckCircle
                                        item.isDirectory -> Icons.Filled.Folder
                                        else -> Icons.AutoMirrored.Filled.InsertDriveFile
                                    },
                                    contentDescription = null,
                                    tint = if (isSelected) colors.accent else if (item.isDirectory) colors.folder else colors.kindOther,
                                    modifier = Modifier.size(32.dp),
                                )
                                Spacer(Modifier.width(16.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(item.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "From ${Paths.parent(item.originalPath) ?: "/"}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        "${app.strata.settings.Sizes.short(context, item.size)}  ·  deleted ${
                                            if (System.currentTimeMillis() - item.deletedAt < 60_000) "just now" else DateUtils.getRelativeTimeSpanString(item.deletedAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
                                        }",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.textSecondary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    confirm?.let { what ->
        val all = what == "all"
        MovingDialog(
            onDismissRequest = { confirm = null },
            title = { Text(if (all) "Empty the recycle bin?" else "Delete ${chosen.size} permanently?") },
            text = { Text("This can't be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    if (all) vm.emptyTrash() else vm.deleteForever(chosen)
                    selected = emptySet()
                    confirm = null
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
    }
}

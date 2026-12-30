package app.strata.ops

import app.strata.feel.ChoiceChip
import androidx.compose.material.icons.outlined.SwapVert
import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.strata.motion.LocalMotion
import app.strata.motion.ProgressLine
import app.strata.motion.foldIn
import app.strata.motion.foldOut
import app.strata.skin.IconRole
import app.strata.skin.LocalSkin
import app.strata.skin.PackIcon
import app.strata.skin.SkinBackdrop
import app.strata.skin.barTitle
import app.strata.skin.skinCard
import app.strata.skin.skinTopBarColors
import app.strata.vfs.Paths

/**
 * Every copy and move, newest first: what is running, what is waiting, and what ended and how. A transfer
 * that was paused, interrupted or left items behind can be gone on with from here; it picks up where it stopped.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransfersScreen(onBack: () -> Unit, onOpenFolder: (String) -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { TransferLog.open(context) }
    val records by TransferLog.records.collectAsStateWithLifecycle()
    val active by Operations.active.collectAsStateWithLifecycle()
    val colors = LocalSkin.current.colors
    var open by remember { mutableStateOf<Long?>(null) }
    var showChanges by rememberSaveable { mutableStateOf(false) }
    val changes by ChangeLog.changes.collectAsStateWithLifecycle()
    val header: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceChip(selected = !showChanges, onClick = { showChanges = false }, label = { Text("Transfers") })
            ChoiceChip(selected = showChanges, onClick = { showChanges = true }, label = { Text("Recent changes") })
        }
    }

    SkinBackdrop {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = colors.text,
            topBar = {
                TopAppBar(
                    colors = skinTopBarColors(),
                    navigationIcon = {
                        IconButton(onClick = onBack) { PackIcon(IconRole.BACK, Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                    },
                    title = { Text(barTitle("Transfers")) },
                    actions = {
                        if (if (showChanges) changes.isNotEmpty() else records.any { !it.state.active }) {
                            IconButton(onClick = { if (showChanges) ChangeLog.clear() else TransferLog.clearEnded() }) {
                                PackIcon(IconRole.CLEAN, Icons.Filled.DeleteSweep, contentDescription = "Clear the list")
                            }
                        }
                    },
                )
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                if (showChanges) ChangesList(header)
                else if (records.isEmpty()) {
                    // At least as tall as the screen, so the words sit in the middle, and longer when large text needs it.
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) { header(); ScreenOffCard() }
                        app.strata.ui.EmptyState(
                            androidx.compose.material.icons.Icons.Outlined.SwapVert,
                            "No transfers yet",
                            "Copies and moves show here while they run and after they finish. One that stops part way can be resumed from here.",
                        )
                        Box(Modifier)
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item(key = "header") { header() }
                        item(key = "screen-off") { ScreenOffCard() }
                        items(records, key = { it.id }) { r ->
                            Surface(
                                color = Color.Transparent,
                                contentColor = colors.text,
                                modifier = Modifier.fillMaxWidth().then(if (LocalMotion.current.enabled) Modifier.animateItem() else Modifier).skinCard(),
                            ) {
                                Column(Modifier.clickable { open = if (open == r.id) null else r.id }.padding(16.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text(r.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                            Text(
                                                "To ${Paths.name(r.target).ifEmpty { "/" }}  ·  ${
                                                    DateUtils.getRelativeTimeSpanString(r.startedAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
                                                }",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colors.textSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Text(
                                            r.state.label,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = when (r.state) {
                                                TransferState.DONE -> colors.accent
                                                TransferState.PARTLY, TransferState.FAILED, TransferState.INTERRUPTED -> colors.error
                                                else -> colors.textSecondary
                                            },
                                        )
                                    }
                                    if (r.state == TransferState.RUNNING) {
                                        val p = active.firstOrNull { it.id == r.id }?.progress
                                        ProgressLine(
                                            fraction = p?.takeIf { it.bytesTotal > 0 }?.fraction,
                                            color = colors.progress,
                                            trackColor = colors.progressTrack,
                                            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                                        )
                                        if (p != null && p.currentName.isNotEmpty()) {
                                            Text(
                                                "${p.filesDone} of ${p.filesTotal}  ·  ${p.currentName}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colors.textSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(top = 6.dp),
                                            )
                                        }
                                    } else if (!r.state.active) {
                                        val counts = buildList {
                                            if (r.done > 0) add("${r.done} done")
                                            if (r.skipped > 0) add("${r.skipped} skipped")
                                            if (r.failed.isNotEmpty()) add("${r.failed.size} failed")
                                        }
                                        val line = (counts.joinToString("  ·  ") + if (r.note.isNotEmpty()) "  ${r.note}" else "").trim()
                                        if (line.isNotEmpty()) {
                                            Text(line, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, modifier = Modifier.padding(top = 6.dp))
                                        }
                                    }
                                    AnimatedVisibility(visible = open == r.id, enter = foldIn(LocalMotion.current), exit = foldOut(LocalMotion.current)) {
                                        Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text("Into ${r.target}", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                                            // What failed and why comes first; otherwise what was asked for.
                                            if (r.failed.isNotEmpty()) {
                                                r.failed.take(20).forEach { (path, why) ->
                                                    Text("${Paths.name(path)}: $why", style = MaterialTheme.typography.bodySmall, color = colors.error)
                                                }
                                                if (r.failed.size > 20) Text("and ${r.failed.size - 20} more", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                                            } else {
                                                r.sources.take(8).forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                                if (r.sources.size > 8) Text("and ${r.sources.size - 8} more", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                                            }
                                        }
                                    }
                                    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End) {
                                        when {
                                            r.state == TransferState.RUNNING -> {
                                                TextButton(onClick = { Operations.pause(r.id) }) { Text("Pause") }
                                                TextButton(onClick = { Operations.cancel(r.id) }) { Text("Cancel") }
                                            }
                                            r.state == TransferState.WAITING -> Unit
                                            else -> {
                                                TextButton(onClick = { TransferLog.remove(r.id) }) { Text("Remove") }
                                                TextButton(onClick = { onOpenFolder(r.target) }) { Text("Show folder") }
                                                if (r.state.canResume) {
                                                    TextButton(onClick = { Operations.resume(context, r) }) {
                                                        Text(if (r.state == TransferState.PARTLY || r.state == TransferState.FAILED) "Try again" else "Go on")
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

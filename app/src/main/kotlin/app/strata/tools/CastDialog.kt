package app.strata.tools

import app.strata.feel.slidesAlong
import app.strata.feel.slides
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.strata.motion.MovingDialog
import app.strata.net.CastStatus
import app.strata.net.Casting
import app.strata.net.LocalAddresses
import app.strata.net.Television
import app.strata.net.TvCast
import app.strata.skin.LocalSkin
import app.strata.vfs.Paths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Shown over any screen while [Casting.open]: first the televisions to choose from, then the chosen one's controls. */
@Composable
fun CastDialog() {
    if (!Casting.open) return
    if (Casting.tv == null) ChooseTv() else Remote()
}

@Composable
private fun ChooseTv() {
    val colors = LocalSkin.current.colors
    val scope = rememberCoroutineScope()
    val found = remember { mutableStateListOf<Television>() }
    var round by remember { mutableIntStateOf(0) }
    var searching by remember { mutableStateOf(true) }
    var offline by remember { mutableStateOf(false) }
    LaunchedEffect(round) {
        searching = true
        found.clear()
        offline = withContext(Dispatchers.IO) { LocalAddresses.find().isEmpty() }
        if (!offline) runCatching { TvCast.find { tv -> scope.launch { if (found.none { it.udn == tv.udn }) found += tv } } }
        searching = false
    }
    MovingDialog(
        onDismissRequest = { Casting.open = false }, title = { Text("Play on a TV") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Casting.problem?.let { Text(it, color = colors.error) }
                for (tv in found) Row(Modifier.fillMaxWidth().clickable { Casting.start(tv) }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Tv, contentDescription = null, tint = colors.accent)
                    Spacer(Modifier.width(14.dp))
                    Text(tv.name, style = MaterialTheme.typography.bodyLarge)
                }
                if (searching) Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("Looking for TVs on this Wi-Fi…", color = colors.textSecondary)
                } else if (offline) Text("Connect this phone to the TV's Wi-Fi first.")
                else if (found.isEmpty()) Text("No TV answered. It has to be on, on the same Wi-Fi, and take DLNA, as most Samsung, LG and Sony sets do. A Chromecast alone doesn't.", color = colors.textSecondary)
            }
        },
        confirmButton = { TextButton(onClick = { Casting.open = false }) { Text("Close") } },
        dismissButton = { TextButton(enabled = !searching, onClick = { round++ }) { Text("Look again") } },
    )
}

private fun clock(ms: Long): String = (ms / 1000).let { if (it >= 3600) "%d:%02d:%02d".format(it / 3600, it / 60 % 60, it % 60) else "%d:%02d".format(it / 60, it % 60) }

@Composable
private fun Remote() {
    val colors = LocalSkin.current.colors
    val status = Casting.status
    var dragging by remember { mutableStateOf<Float?>(null) }
    var loudness by remember { mutableStateOf<Float?>(null) }
    MovingDialog(
        onDismissRequest = { Casting.open = false }, title = { Text(Casting.tv?.name.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(Casting.now?.let(Paths::name).orEmpty(), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                val many = if (Casting.files.size > 1) "${Casting.at + 1} of ${Casting.files.size} · " else ""
                Text(
                    Casting.problem ?: (many + when (status?.state) {
                        CastStatus.State.PLAYING -> "Playing"
                        CastStatus.State.PAUSED -> "Paused"
                        CastStatus.State.STOPPED -> "Stopped"
                        else -> "Starting…"
                    }),
                    color = if (Casting.problem != null) colors.error else colors.textSecondary, style = MaterialTheme.typography.bodySmall,
                )
                val length = status?.durationMs ?: 0
                if (length > 0) {
                    Slider(
                        value = dragging ?: status!!.positionMs.toFloat().coerceIn(0f, length.toFloat()), onValueChange = { dragging = it }, valueRange = 0f..length.toFloat(),
                        onValueChangeFinished = { dragging?.let { Casting.seek(it.toLong()) }; dragging = null },
                        modifier = Modifier.slidesAlong(
                            "Place", status!!.positionMs.toFloat() / length, "${clock(status!!.positionMs)} of ${clock(length)}",
                            words = { clock((it * length).toLong()) },
                        ) { Casting.seek((it * length).toLong()) },
                    )
                    Row {
                        Text(clock(dragging?.toLong() ?: status!!.positionMs), style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                        Text(clock(length), style = MaterialTheme.typography.labelMedium)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                    if (Casting.files.size > 1) IconButton(enabled = Casting.at > 0, onClick = { Casting.step(-1) }) { Icon(Icons.Filled.SkipPrevious, contentDescription = "Previous") }
                    val playing = status?.state == CastStatus.State.PLAYING
                    FilledIconButton(
                        onClick = { Casting.toggle() }, modifier = Modifier.size(56.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                    ) { Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, contentDescription = if (playing) "Pause" else "Play") }
                    if (Casting.files.size > 1) IconButton(enabled = Casting.at < Casting.files.lastIndex, onClick = { Casting.step(1) }) { Icon(Icons.Filled.SkipNext, contentDescription = "Next") }
                }
                Casting.volume?.let { level ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, tint = colors.textSecondary)
                        Spacer(Modifier.width(10.dp))
                        Slider(value = loudness ?: level.toFloat(), onValueChange = { loudness = it }, valueRange = 0f..100f, onValueChangeFinished = { loudness?.let { Casting.setVolume(it.toInt()) }; loudness = null }, modifier = Modifier.slides("Volume"))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { Casting.open = false }) { Text("Hide") } },
        dismissButton = { TextButton(onClick = { Casting.open = false; Casting.stop() }) { Text("Stop") } },
    )
}

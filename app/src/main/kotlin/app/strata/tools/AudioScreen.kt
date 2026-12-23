package app.strata.tools

import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Equalizer
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.strata.ops.Operations
import app.strata.skin.LocalSkin
import app.strata.vfs.FileTypes
import app.strata.vfs.NaturalOrder
import app.strata.vfs.Paths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun clockOf(millis: Int): String {
    val seconds = (millis / 1000).coerceAtLeast(0)
    val h = seconds / 3600
    val m = seconds % 3600 / 60
    val s = seconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/** What a song file says about itself. */
private class Song(val title: String?, val artist: String?, val album: String?, val art: ImageBitmap?)

private fun readSong(file: java.io.File): Song {
    val reader = MediaMetadataRetriever()
    return try {
        reader.setDataSource(file.path)
        val art = reader.embeddedPicture?.let { bytes ->
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1200) sample *= 2
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
        }
        Song(
            reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() },
            reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() },
            reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.takeIf { it.isNotBlank() },
            art,
        )
    } catch (_: Throwable) {
        Song(null, null, null, null)
    } finally {
        runCatching { reader.release() }
    }
}

/** The words of the song at [path]: from a .lrc file of the same name beside it, or from the song itself. */
private suspend fun readWords(path: String, file: java.io.File): Pair<List<Pair<Long, String>>, String>? {
    val beside = path.substringBeforeLast('.') + ".lrc"
    val text = runCatching { if (Operations.fs.stat(beside) == null) null else Operations.fs.openInput(beside).use { it.readBytes().decodeToString() } }.getOrNull()
        ?: runCatching { app.strata.vfs.SongTagFiles.read(file).lyrics }.getOrNull()
    return text?.takeIf { it.isNotBlank() }?.let { app.strata.vfs.Lyrics.timed(it) to it.trim() }
}

private enum class Again { OFF, ALL, ONE }

/**
 * A plain music player for the sound files in one folder, or the songs of a playlist (.m3u8): play, pause, seek, previous and next,
 * shuffle and repeat. Delete removes the song at once, with no question, and plays the next one;
 * with the recycle bin on it can still be brought back from there.
 */
@Composable
fun AudioScreen(
    path: String,
    onBack: () -> Unit,
    onOpenElsewhere: (String) -> Unit,
    onDelete: ((String) -> Unit)? = null,
    binOn: Boolean = true,
) {
    val context = LocalContext.current
    val colors = LocalSkin.current.colors
    val scope = rememberCoroutineScope()
    // A playlist plays the songs it lists; anything else plays the folder it is in.
    val isList = Paths.name(path).substringAfterLast('.').lowercase() in app.strata.vfs.Playlists.types
    var listed by remember(path) { mutableStateOf<List<String>?>(null) }
    var listProblem by remember(path) { mutableStateOf<String?>(null) }
    LaunchedEffect(path) {
        if (isList) try {
            listed = app.strata.tools.PlaylistFiles.read(path)
            if (listed.isNullOrEmpty()) listProblem = "There are no songs in this playlist"
        } catch (e: Exception) { listProblem = e.message ?: "Couldn't read this playlist" }
    }
    val inFolder by produceState<List<String>?>(null, path) {
        value = if (isList) null else withContext(Dispatchers.IO) {
            val folder = Paths.parent(path)
            val found = try {
                if (folder == null) null else Operations.fs.list(folder)
            } catch (_: Exception) {
                null
            }
            found?.filter { !it.isDirectory && it.extension in Tools.audioTypes }
                ?.sortedWith { a, b -> NaturalOrder.compare(a.name.lowercase(), b.name.lowercase()) }
                ?.map { it.path }
                ?.takeIf { path in it }
                ?: listOf(path)
        }
    }
    val all = if (isList) listed else inFolder
    var gone by remember { mutableStateOf(emptySet<String>()) }
    var now by rememberSaveable(path) { mutableStateOf(if (isList) "" else path) }
    LaunchedEffect(listed) { if (isList && now.isEmpty()) listed?.firstOrNull()?.let { now = it } }
    var shuffle by rememberSaveable { mutableStateOf(false) }
    var again by rememberSaveable { mutableStateOf(Again.OFF) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember { mutableStateOf(false) }
    var wantPlay by remember { mutableStateOf(true) }
    var lengthMs by remember { mutableIntStateOf(0) }
    var positionMs by remember { mutableIntStateOf(0) }
    var dragging by remember { mutableStateOf<Float?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var song by remember { mutableStateOf<Song?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var tagging by remember { mutableStateOf<String?>(null) }
    /** Goes up when the song's tags were changed, so they are read again. */
    var retold by remember { mutableIntStateOf(0) }
    /** The song's words: timed lines, or plain text with no times. */
    var words by remember { mutableStateOf<Pair<List<Pair<Long, String>>, String>?>(null) }
    var showWords by rememberSaveable { mutableStateOf(false) }
    var showQueue by rememberSaveable(path) { mutableStateOf(false) }
    var adding by remember { mutableStateOf<String?>(null) }
    var tuning by remember { mutableStateOf(false) }
    // One sound session for every song, so the equaliser stays on it.
    val session = remember { context.getSystemService(android.media.AudioManager::class.java).generateAudioSessionId() }
    val equaliser = remember { Equaliser(context, session) }
    DisposableEffect(Unit) { onDispose { equaliser.release() } }

    val songs = remember(all, gone) { all.orEmpty().filter { it !in gone } }

    fun release() {
        player?.let { p -> runCatching { p.stop() }; runCatching { p.release() } }
        player = null
        playing = false
    }
    /** The song [by] places on from the one playing, or null at an end of the list with repeat off. */
    fun step(by: Int, wrap: Boolean): String? {
        if (songs.isEmpty()) return null
        if (shuffle && songs.size > 1) return songs.filter { it != now }.random()
        val at = songs.indexOf(now)
        val to = at + by
        return when {
            to in songs.indices -> songs[to]
            wrap -> songs[(to % songs.size + songs.size) % songs.size]
            else -> null
        }
    }

    DisposableEffect(Unit) { onDispose { release() } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        player?.let { if (it.isPlaying) it.pause() }
        playing = false
    }

    LaunchedEffect(now) {
        release()
        problem = null
        song = null
        positionMs = 0
        lengthMs = 0
        if (now.isEmpty()) return@LaunchedEffect
        val file = try {
            localCopy(context, now)
        } catch (e: Exception) {
            problem = e.message ?: "Couldn't open this file"
            return@LaunchedEffect
        }
        try {
            val made = MediaPlayer()
            made.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            made.audioSessionId = session
            made.setDataSource(file.path)
            made.setOnPreparedListener { p ->
                lengthMs = p.duration.coerceAtLeast(0)
                if (wantPlay) { p.start(); playing = true }
            }
            made.setOnCompletionListener {
                playing = false
                when {
                    again == Again.ONE -> { it.seekTo(0); it.start(); playing = true }
                    else -> step(1, wrap = again == Again.ALL)?.let { next -> wantPlay = true; if (next == now) { it.seekTo(0); it.start(); playing = true } else now = next }
                }
            }
            made.setOnErrorListener { _, _, _ -> problem = "Android can't play this file. Try another app."; playing = false; true }
            player = made
            made.prepareAsync()
        } catch (e: Exception) {
            problem = "Android can't play this file. Try another app."
        }
    }
    LaunchedEffect(now, retold) {
        words = null
        if (now.isEmpty()) return@LaunchedEffect
        val file = runCatching { localCopy(context, now) }.getOrNull() ?: return@LaunchedEffect
        song = withContext(Dispatchers.IO) { readSong(file) }
        words = withContext(Dispatchers.IO) { readWords(now, file) }
    }
    LaunchedEffect(player, playing) {
        while (playing) {
            if (dragging == null) player?.let { p -> runCatching { positionMs = p.currentPosition } }
            delay(250)
        }
    }
    LaunchedEffect(note) { if (note != null) { delay(2500); note = null } }

    fun toggle() {
        val p = player ?: return
        if (p.isPlaying) { p.pause(); playing = false; wantPlay = false } else { runCatching { p.start() }; playing = true; wantPlay = true }
    }

    tagging?.let { target -> SongTagDialog(listOf(target), onDismiss = { tagging = null }, onDone = { note = it; tagging = null; retold++ }) }
    adding?.let { target -> PlaylistDialog(listOf(target), onDismiss = { adding = null }, onDone = { note = it; adding = null }) }
    if (tuning) EqualiserDialog(equaliser) { tuning = false }

    /** Changes the playlist itself, on the screen and in its file. */
    fun rewrite(list: List<String>) {
        listed = list
        scope.launch { runCatching { PlaylistFiles.write(java.io.File(path), list) }.onFailure { note = it.message ?: "Couldn't save the playlist" } }
    }
    val canChange = isList && !Operations.fs.needsCopyToOpen(path)
    val at = songs.indexOf(now)
    ViewerScaffold(
        title = if (isList) Paths.name(path).substringBeforeLast('.') else Paths.name(now),
        subtitle = note ?: if (songs.size > 1 && at >= 0) "${at + 1} of ${songs.size}" else null,
        onBack = onBack,
        actions = {
            IconButton(onClick = { showQueue = !showQueue }) {
                Icon(Icons.AutoMirrored.Outlined.QueueMusic, contentDescription = if (showQueue) "Show the cover" else "Show the songs", tint = if (showQueue) colors.accent else colors.barText)
            }
            IconButton(onClick = { tuning = true }) { Icon(Icons.Outlined.Equalizer, contentDescription = "Equaliser", tint = if (equaliser.on) colors.accent else colors.barText) }
            if (words != null) IconButton(onClick = { showWords = !showWords; showQueue = false }) {
                Icon(Icons.Outlined.Lyrics, contentDescription = if (showWords) "Show the cover" else "Show the lyrics", tint = if (showWords) colors.accent else colors.barText)
            }
            if (now.isNotEmpty() && app.strata.vfs.SongTagFiles.canEdit(now) && !Operations.fs.needsCopyToOpen(now)) {
                IconButton(onClick = { tagging = now }) { Icon(Icons.Outlined.Edit, contentDescription = "Edit tags") }
            }
            IconButton(onClick = { onOpenElsewhere(now) }) { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "Open with another app") }
        },
    ) {
        Column(
            Modifier.fillMaxSize().navigationBarsPadding().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                val art = song?.art
                val said = words
                if (showQueue) SongQueue(
                    songs, now, onPlay = { wantPlay = true; if (it != now) now = it },
                    onUp = if (canChange) ({ i -> listed?.let { l -> rewrite(l.toMutableList().apply { val a = l.indexOf(songs[i]); val b = l.indexOf(songs[i - 1]); this[a] = l[b]; this[b] = l[a] }) } }) else null,
                    onRemove = if (canChange) ({ i -> listed?.let { l -> rewrite(l - songs[i]) } }) else null,
                )
                else if (showWords && said != null) SongWords(said.first, said.second, positionMs) { at -> runCatching { player?.seekTo(at.toInt()) }; positionMs = at.toInt() }
                else Box(
                    Modifier.widthIn(max = 340.dp).fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(28.dp)).background(colors.card),
                    contentAlignment = Alignment.Center,
                ) {
                    if (art != null) {
                        Image(art, contentDescription = "Cover picture", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    } else {
                        Icon(Icons.Filled.MusicNote, contentDescription = null, tint = colors.kindAudio, modifier = Modifier.size(96.dp))
                    }
                }
            }
            Text(
                song?.title ?: Paths.name(now).substringBeforeLast('.').takeIf { now.isNotEmpty() }.orEmpty(),
                style = MaterialTheme.typography.titleLarge,
                color = colors.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            val by = listOfNotNull(song?.artist, song?.album).joinToString(" · ")
            Text(
                listProblem ?: problem ?: by.ifEmpty { " " },
                style = MaterialTheme.typography.bodyMedium,
                color = if (listProblem != null || problem != null) colors.error else colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp),
            )
            Slider(
                value = dragging ?: if (lengthMs > 0) positionMs.toFloat() / lengthMs else 0f,
                onValueChange = { dragging = it },
                onValueChangeFinished = {
                    dragging?.let { spot ->
                        val to = (spot * lengthMs).toInt()
                        runCatching { player?.seekTo(to) }
                        positionMs = to
                    }
                    dragging = null
                },
                enabled = lengthMs > 0,
                colors = SliderDefaults.colors(thumbColor = colors.accent, activeTrackColor = colors.accent),
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(clockOf(dragging?.let { (it * lengthMs).toInt() } ?: positionMs), style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                Text(clockOf(lengthMs), style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { shuffle = !shuffle }) {
                    Icon(Icons.Filled.Shuffle, contentDescription = if (shuffle) "Shuffle is on" else "Shuffle is off", tint = if (shuffle) colors.accent else colors.textSecondary)
                }
                IconButton(enabled = songs.size > 1, onClick = {
                    // Well into a song, Previous goes back to its start first.
                    if (positionMs > 4000) { runCatching { player?.seekTo(0) }; positionMs = 0 } else step(-1, wrap = true)?.let { now = it }
                }) { Icon(Icons.Filled.SkipPrevious, contentDescription = "Previous", modifier = Modifier.size(36.dp)) }
                FilledIconButton(
                    onClick = ::toggle,
                    enabled = player != null && problem == null,
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                    modifier = Modifier.size(72.dp),
                ) {
                    Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, contentDescription = if (playing) "Pause" else "Play", modifier = Modifier.size(40.dp))
                }
                IconButton(enabled = songs.size > 1, onClick = { step(1, wrap = true)?.let { now = it } }) {
                    Icon(Icons.Filled.SkipNext, contentDescription = "Next", modifier = Modifier.size(36.dp))
                }
                IconButton(onClick = { again = Again.entries[(again.ordinal + 1) % Again.entries.size] }) {
                    Icon(
                        if (again == Again.ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                        contentDescription = when (again) { Again.OFF -> "Repeat is off"; Again.ALL -> if (isList) "Repeating the playlist" else "Repeating the folder"; Again.ONE -> "Repeating this song" },
                        tint = if (again == Again.OFF) colors.textSecondary else colors.accent,
                    )
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                if (now.isNotEmpty()) ViewerAction("Playlist", Icons.AutoMirrored.Outlined.PlaylistAdd) { adding = now }
                if (now.isNotEmpty()) ViewerAction("Share", Icons.Outlined.Share) {
                    val target = now
                    scope.launch {
                        val entry = withContext(Dispatchers.IO) { runCatching { Operations.fs.stat(target) }.getOrNull() }
                        if (entry != null) app.strata.browser.shareFiles(context, listOf(entry))?.let { note = it }
                    }
                }
                if (onDelete != null && now.isNotEmpty()) ViewerAction("Delete", Icons.Outlined.Delete) {
                    // No question asked: the song goes at once and the next one plays.
                    val target = now
                    val next = songs.getOrNull(at + 1) ?: songs.getOrNull(at - 1)
                    release()
                    gone = gone + target
                    onDelete(target)
                    if (next == null) onBack() else { note = if (binOn) "Moved ${Paths.name(target)} to the recycle bin" else "Deleted ${Paths.name(target)}"; now = next }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

/** The songs that will play, the one playing lit. A playlist's can be moved up and taken out. */
@Composable
private fun SongQueue(songs: List<String>, now: String, onPlay: (String) -> Unit, onUp: ((Int) -> Unit)?, onRemove: ((Int) -> Unit)?) {
    val colors = LocalSkin.current.colors
    val list = androidx.compose.foundation.lazy.rememberLazyListState((songs.indexOf(now) - 2).coerceAtLeast(0))
    androidx.compose.foundation.lazy.LazyColumn(state = list, modifier = Modifier.fillMaxSize()) {
        items(songs.size) { i ->
            val song = songs[i]
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onPlay(song) }.padding(start = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    Paths.name(song).substringBeforeLast('.'), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (song == now) colors.accent else colors.text, modifier = Modifier.weight(1f).padding(vertical = 14.dp),
                )
                if (onUp != null && i > 0) IconButton(onClick = { onUp(i) }) { Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Move ${Paths.name(song)} up", tint = colors.textSecondary) }
                if (onRemove != null) IconButton(onClick = { onRemove(i) }) { Icon(Icons.Filled.Close, contentDescription = "Take ${Paths.name(song)} out of the playlist", tint = colors.textSecondary) }
            }
        }
    }
}

/** The song's words. Timed ones follow the music, with the line being sung lit; a tap on a line plays from there. */
@Composable
private fun SongWords(lines: List<Pair<Long, String>>, plain: String, positionMs: Int, onSeek: (Long) -> Unit) {
    val colors = LocalSkin.current.colors
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    val at = app.strata.vfs.Lyrics.at(lines, positionMs.toLong())
    LaunchedEffect(at) { if (at >= 0 && !list.isScrollInProgress) list.animateScrollToItem((at - 3).coerceAtLeast(0)) }
    androidx.compose.foundation.lazy.LazyColumn(state = list, modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (lines.isEmpty()) item { Text(plain, style = MaterialTheme.typography.bodyLarge, color = colors.text, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) }
        else items(lines.size) { i ->
            Text(
                lines[i].second.ifEmpty { "♪" },
                style = MaterialTheme.typography.titleMedium,
                color = if (i == at) colors.accent else colors.textSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { onSeek(lines[i].first) }.padding(vertical = 8.dp),
            )
        }
    }
}

/** A labelled button under a viewer, in the skin's colours. */
@Composable
fun ViewerAction(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    val colors = LocalSkin.current.colors
    androidx.compose.material3.TextButton(onClick = onClick) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, contentDescription = null, tint = colors.text)
            Text(label, color = colors.text, style = MaterialTheme.typography.labelMedium)
        }
    }
}

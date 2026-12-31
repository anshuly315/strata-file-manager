package app.strata.tools

import app.strata.skin.ClockOver
import app.strata.skin.UnderClock
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import app.strata.feel.unspoken
import app.strata.feel.slidesAlong
import app.strata.motion.LocalMotion
import app.strata.skin.Corner
import app.strata.skin.IconRole
import app.strata.skin.PackIcon
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.media.MediaPlayer
import android.provider.Settings
import android.view.WindowManager
import android.widget.VideoView
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.TextButton
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.roundToInt
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.strata.vfs.Paths
import app.strata.vfs.Cue
import app.strata.vfs.Subtitles
import app.strata.vfs.TextFiles
import app.strata.ops.Operations
import android.app.PictureInPictureParams
import android.os.Build
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.geometry.Offset
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.util.Consumer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import app.strata.skin.SkinTonalButton

private fun clock(millis: Int): String {
    val seconds = (millis / 1000).coerceAtLeast(0)
    val h = seconds / 3600
    val m = seconds % 3600 / 60
    val s = seconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/** The video player, going from one video of the folder to the next and back. */
@Composable
fun VideoScreen(
    path: String,
    onBack: () -> Unit,
    onOpenElsewhere: (String) -> Unit,
    onDelete: ((String) -> Unit)? = null,
) {
    ClockOver(UnderClock.BLACK)
    var now by rememberSaveable(path) { mutableStateOf(path) }
    // These hold from one video to the next.
    val speed = rememberSaveable { mutableStateOf(1f) }
    val fill = rememberSaveable { mutableStateOf(false) }
    val repeat = rememberSaveable { mutableStateOf(false) }
    var folderVideos by remember { mutableStateOf(listOf<String>()) }
    LaunchedEffect(path) {
        folderVideos = withContext(Dispatchers.IO) {
            try {
                Paths.parent(path)?.let { Operations.fs.list(it) }.orEmpty()
                    .filter { !it.isDirectory && Tools.viewerFor(it) == BuiltIn.VIDEO }
                    .sortedWith { a, b -> app.strata.vfs.NaturalOrder.compare(a.name.lowercase(), b.name.lowercase()) }
                    .map { it.path }
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
    val activity = androidx.activity.compose.LocalActivity.current as? ComponentActivity
    // The screen's own brightness and turning go back to the phone's on leaving the player.
    DisposableEffect(activity) {
        val turned = activity?.requestedOrientation
        onDispose {
            activity?.window?.let { w -> w.attributes = w.attributes.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE } }
            if (turned != null) activity.requestedOrientation = turned
        }
    }
    val at = folderVideos.indexOf(now)
    key(now) {
        OneVideo(
            path = now,
            onBack = onBack,
            onOpenElsewhere = { onOpenElsewhere(now) },
            onDelete = onDelete?.let { delete -> { delete(now) } },
            onPrevious = folderVideos.getOrNull(at - 1)?.takeIf { at > 0 }?.let { p -> { now = p } },
            onNext = folderVideos.getOrNull(at + 1)?.takeIf { at >= 0 }?.let { p -> { now = p } },
            speed = speed, fill = fill, repeat = repeat,
        )
    }
}

/**
 * One video on Android's own player. A tap hides or shows the controls, a double tap at a side jumps ten
 * seconds, a swipe seeks or changes brightness and volume. What Android can't play is offered to another app.
 */
@Composable
private fun OneVideo(
    path: String,
    onBack: () -> Unit,
    onOpenElsewhere: () -> Unit,
    /** Deletes the video (to the recycle bin when it is on) at once, with no question; the player then closes. */
    onDelete: (() -> Unit)?,
    onPrevious: (() -> Unit)?,
    onNext: (() -> Unit)?,
    speed: MutableState<Float>,
    fill: MutableState<Boolean>,
    repeat: MutableState<Boolean>,
) {
    val context = LocalContext.current
    var media by remember { mutableStateOf<MediaPlayer?>(null) }
    // The numbers of the video's sound tracks, with a name each, when it has more than one.
    var sounds by remember { mutableStateOf(listOf<Pair<Int, String>>()) }
    var sound by remember { mutableStateOf<Int?>(null) }
    var locked by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    var speedMenu by remember { mutableStateOf(false) }
    // A word in the middle of the picture about what a touch just did.
    var said by remember { mutableStateOf<String?>(null) }
    // Subtitles shown later (above 0) or sooner than their file says.
    var shiftMs by remember { mutableIntStateOf(0) }
    val volume = remember { context.getSystemService(AudioManager::class.java) }
    var player by remember(path) { mutableStateOf<VideoView?>(null) }
    var playing by remember(path) { mutableStateOf(false) }
    var failed by remember(path) { mutableStateOf(false) }
    var lengthMs by remember(path) { mutableIntStateOf(0) }
    var positionMs by remember(path) { mutableIntStateOf(0) }
    // Where the finger is on the seek bar; null when it isn't being dragged.
    var dragging by remember { mutableStateOf<Float?>(null) }
    var controls by remember { mutableStateOf(true) }
    val castContext = LocalContext.current
    val activity = androidx.activity.compose.LocalActivity.current as? ComponentActivity
    // Floating over other apps in a small window (picture in picture).
    var floating by remember { mutableStateOf(activity?.isInPictureInPictureMode == true) }
    var videoSize by remember(path) { mutableStateOf<Rational?>(null) }
    // Subtitle files in the video's folder, the matching ones first, and the one shown.
    var subtitleFiles by remember(path) { mutableStateOf(listOf<String>()) }
    var subtitleName by remember(path) { mutableStateOf<String?>(null) }
    var cues by remember(path) { mutableStateOf(listOf<Cue>()) }
    var subtitleMenu by remember { mutableStateOf(false) }
    val folder = remember(path) { Paths.parent(path) }

    // Setting a speed starts Android's player, so it is only set while the video plays.
    // It also makes the screen wait for the player, so it is only sent when it changes something.
    var speedNow by remember { mutableFloatStateOf(1f) }
    fun applySpeed() {
        val made = media ?: return
        if (speedNow == speed.value) return
        runCatching { made.playbackParams = made.playbackParams.setSpeed(speed.value) }.onSuccess { speedNow = speed.value }
    }
    fun play() {
        val view = player ?: return
        // Play again from the start once the end has been reached.
        if (lengthMs > 0 && positionMs >= lengthMs - 500) view.seekTo(0)
        view.start()
        playing = true
        applySpeed()
    }
    fun goTo(target: Int) {
        val to = target.coerceIn(0, lengthMs)
        // Exactly there, not at the nearest full picture before it.
        runCatching { media?.seekTo(to.toLong(), MediaPlayer.SEEK_CLOSEST) ?: player?.seekTo(to) }
        positionMs = to
    }
    LaunchedEffect(said) {
        if (said != null) {
            delay(900)
            said = null
        }
    }
    DisposableEffect(Unit) { onDispose { if (lengthMs > 0) VideoPlaces.keep(context, path, VideoTouch.placeToKeep(positionMs, lengthMs)) } }

    suspend fun loadSubtitles(name: String?) {
        subtitleName = name
        cues = if (name == null || folder == null) emptyList() else withContext(Dispatchers.IO) {
            try {
                val bytes = Operations.fs.openInput(Paths.join(folder, name)).use { TextFiles.readAll(it, 8 * 1024 * 1024) }
                Subtitles.parse(TextFiles.decode(bytes).text, name.substringAfterLast('.', ""))
            } catch (_: Exception) {
                emptyList()
            }
        }
    }

    LaunchedEffect(path) {
        val names = withContext(Dispatchers.IO) {
            try {
                folder?.let { Operations.fs.list(it) }.orEmpty().filter { !it.isDirectory }.map { it.name }
            } catch (_: Exception) {
                emptyList()
            }
        }
        val matching = Subtitles.matching(Paths.name(path), names)
        val others = names.filter { it.substringAfterLast('.', "").lowercase() in Subtitles.endings && it !in matching }.sorted()
        subtitleFiles = matching + others
        // A file named like the video is shown from the start.
        loadSubtitles(matching.firstOrNull())
    }

    DisposableEffect(activity) {
        val listener = Consumer<PictureInPictureModeChangedInfo> { info ->
            floating = info.isInPictureInPictureMode
            if (floating) controls = false
        }
        activity?.addOnPictureInPictureModeChangedListener(listener)
        onDispose {
            activity?.removeOnPictureInPictureModeChangedListener(listener)
            // Leaving the player: going home no longer turns the app into a floating window.
            if (activity != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching { activity.setPictureInPictureParams(PictureInPictureParams.Builder().setAutoEnterEnabled(false).build()) }
            }
        }
    }
    // While a video plays, going home floats it in a small window (Android 12 and later do this by themselves).
    LaunchedEffect(playing, videoSize) {
        if (activity != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { activity.setPictureInPictureParams(pipParams(videoSize, autoEnter = playing)) }
        }
    }

    LaunchedEffect(player, playing) {
        while (playing) {
            player?.let { positionMs = it.currentPosition }
            // Subtitles need a finer step to change on time.
            delay(if (cues.isEmpty()) 250 else 100)
        }
    }
    // The controls step aside a few seconds after playback starts, but not from under a screen reader stepping through them.
    val reading = app.strata.ScreenReaderPlace.reading
    LaunchedEffect(playing, controls, more, speedMenu, subtitleMenu, dragging, reading) {
        if (!reading && playing && controls && dragging == null && !more && !speedMenu && !subtitleMenu) {
            delay(3500)
            controls = false
        }
    }
    // Floating in its small window the video goes on; otherwise leaving the app pauses it.
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        if (activity?.isInPictureInPictureMode != true) {
            player?.pause()
            playing = false
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        if (lengthMs > 0) VideoPlaces.keep(context, path, VideoTouch.placeToKeep(positionMs, lengthMs))
        player?.pause()
        playing = false
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clipToBounds()
            .semantics {
                contentDescription = "Video"
                onClick(if (controls) "hide the controls" else "show the controls") { controls = !controls; true }
            }
            .pointerInput(locked) {
                detectTapGestures(
                    onTap = { controls = !controls },
                    onDoubleTap = { spot ->
                        if (locked || failed) return@detectTapGestures
                        when {
                            spot.x < size.width / 3f -> { goTo(positionMs - VideoTouch.JUMP_MS); said = "\u2212 10 s" }
                            spot.x > size.width * 2 / 3f -> { goTo(positionMs + VideoTouch.JUMP_MS); said = "+ 10 s" }
                            playing -> { player?.pause(); playing = false }
                            else -> play()
                        }
                    },
                )
            }
            .pointerInput(locked) {
                if (locked) return@pointerInput
                var kind: VideoSwipe? = null
                var startX = 0f
                var moved = Offset.Zero
                var from = 0f
                detectDragGestures(
                    onDragStart = { spot -> kind = null; startX = spot.x; moved = Offset.Zero },
                    onDragEnd = {
                        if (kind == VideoSwipe.SEEK) dragging?.let { goTo(it.toInt()) }
                        dragging = null
                    },
                    onDragCancel = { dragging = null },
                ) { change, by ->
                    change.consume()
                    moved += by
                    val loudest = volume.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                    val what = kind ?: VideoTouch.swipe(moved.x, moved.y, startX, size.width.toFloat()).also { chosen ->
                        kind = chosen
                        from = when (chosen) {
                            VideoSwipe.SEEK -> positionMs.toFloat()
                            VideoSwipe.BRIGHTNESS -> activity?.window?.attributes?.screenBrightness?.takeIf { it >= 0f }
                                ?: (Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f).coerceIn(0f, 1f)
                            VideoSwipe.VOLUME -> volume.getStreamVolume(AudioManager.STREAM_MUSIC) / loudest.toFloat()
                        }
                    }
                    when (what) {
                        VideoSwipe.SEEK -> if (lengthMs > 0) {
                            val to = VideoTouch.seek(from.toInt(), moved.x / size.width, lengthMs)
                            dragging = to.toFloat()
                            said = clock(to)
                        }
                        VideoSwipe.BRIGHTNESS -> {
                            val level = VideoTouch.level(from, -moved.y / size.height).coerceAtLeast(0.01f)
                            activity?.window?.let { w -> w.attributes = w.attributes.apply { screenBrightness = level } }
                            said = "Brightness ${(level * 100).toInt()}%"
                        }
                        VideoSwipe.VOLUME -> {
                            val level = VideoTouch.level(from, -moved.y / size.height)
                            runCatching { volume.setStreamVolume(AudioManager.STREAM_MUSIC, (level * loudest).roundToInt(), 0) }
                            said = "Volume ${(level * 100).toInt()}%"
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        // The picture fits the screen, also when it is smaller than it; filling, it grows past the edges until no black bar is left.
        val picture = videoSize?.toFloat()
        val room = maxWidth / maxHeight
        val shape = when {
            picture == null -> Modifier.fillMaxSize()
            (picture > room) == (fill.value && !floating) -> Modifier.requiredSize(maxHeight * picture, maxHeight)
            else -> Modifier.requiredSize(maxWidth, maxWidth / picture)
        }
        if (failed) {
            Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Android's own player can't play this video.", color = Color.White, textAlign = TextAlign.Center)
                SkinTonalButton(onClick = onOpenElsewhere) { Text("Open with…") }
            }
        } else {
            AndroidView(
                modifier = shape,
                factory = { context ->
                    VideoView(context).apply {
                        // The box around it speaks for the video; the view itself would be a stop that says nothing.
                        importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
                        setOnPreparedListener { made ->
                            media = made
                            speedNow = 1f
                            lengthMs = made.duration.coerceAtLeast(0)
                            if (made.videoWidth > 0 && made.videoHeight > 0) videoSize = Rational(made.videoWidth, made.videoHeight)
                            val tracks = runCatching { made.trackInfo }.getOrNull().orEmpty()
                            sounds = tracks.withIndex().filter { it.value.trackType == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO }
                                .mapIndexed { n, track ->
                                    val language = track.value.language.takeIf { it.isNotBlank() && it != "und" }?.let { java.util.Locale.forLanguageTag(it).displayLanguage }
                                    track.index to (language?.let { "Sound ${n + 1}: $it" } ?: "Sound ${n + 1}")
                                }.takeIf { it.size > 1 }.orEmpty()
                            sound = runCatching { made.getSelectedTrack(MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO) }.getOrNull()
                            // Carry on where it was left; after leaving the app and coming back, where it is now.
                            val place = if (positionMs > 0) positionMs else VideoPlaces.get(context, path)
                            if (place in 1 until lengthMs) {
                                if (positionMs == 0) said = "From ${clock(place)}"
                                // The nearest full picture will do here; finding the exact one takes long in some videos.
                                seekTo(place)
                                positionMs = place
                            }
                            play()
                        }
                        setOnCompletionListener {
                            if (repeat.value) {
                                positionMs = 0
                                start()
                                applySpeed()
                            } else {
                                playing = false
                                positionMs = lengthMs
                                controls = true
                            }
                        }
                        setOnErrorListener { _, _, _ ->
                            failed = true
                            playing = false
                            true
                        }
                        setVideoPath(path)
                        player = this
                    }
                },
                update = { it.keepScreenOn = playing },
                onRelease = {
                    media = null
                    it.stopPlayback()
                },
            )
        }

        val line = if (cues.isEmpty()) null else Subtitles.at(cues, (dragging?.toLong() ?: positionMs.toLong()) - shiftMs)
        if (line != null && !failed) {
            Text(
                line,
                color = Color.White,
                textAlign = TextAlign.Center,
                style = (if (floating) MaterialTheme.typography.labelSmall else MaterialTheme.typography.titleMedium).merge(
                    TextStyle(shadow = Shadow(Color.Black, Offset(0f, 2f), blurRadius = 6f)),
                ),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = if (controls && !locked) 128.dp else if (floating) 4.dp else 24.dp, start = 16.dp, end = 16.dp)
                    .background(Color.Black.copy(alpha = 0.35f))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }

        said?.takeIf { !floating }?.let { word ->
            Text(
                word, color = Color.White, style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.background(Color.Black.copy(alpha = 0.55f), Corner.TILE.shape).padding(horizontal = 18.dp, vertical = 10.dp),
            )
        }

        if (locked && controls && !floating) {
            SkinTonalButton(onClick = { locked = false }, modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 24.dp)) {
                Icon(Icons.Filled.LockOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("Unlock the screen", modifier = Modifier.padding(start = 8.dp))
            }
        }

        AnimatedVisibility(controls && !floating && !locked, enter = fadeIn(LocalMotion.current.effect()), exit = fadeOut(LocalMotion.current.effect()), modifier = Modifier.align(Alignment.TopCenter)) {
            Row(
                Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.55f)).statusBarsPadding().padding(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) { PackIcon(IconRole.BACK, Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White) }
                Text(
                    Paths.name(path),
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (subtitleFiles.isNotEmpty()) {
                    Box {
                        IconButton(onClick = { subtitleMenu = true }) {
                            Icon(
                                Icons.Filled.ClosedCaption,
                                contentDescription = "Subtitles",
                                tint = if (subtitleName != null) Color.White else Color.White.copy(alpha = 0.5f),
                            )
                        }
                        val scope = androidx.compose.runtime.rememberCoroutineScope()
                        DropdownMenu(expanded = subtitleMenu, onDismissRequest = { subtitleMenu = false }, modifier = Modifier.widthIn(max = 320.dp)) {
                            DropdownMenuItem(text = { Text("No subtitles") }, onClick = { subtitleMenu = false; scope.launch { loadSubtitles(null) } })
                            for (name in subtitleFiles) {
                                DropdownMenuItem(
                                    text = { TickText(name == subtitleName, name) },
                                    onClick = { subtitleMenu = false; scope.launch { loadSubtitles(name) } },
                                )
                            }
                        }
                    }
                }
                // Also for a film this phone can't show itself: the television may know it.
                if (app.strata.settings.Features.on(app.strata.settings.Feature.CAST) && app.strata.net.Casting.canCast(path)) IconButton(onClick = {
                    runCatching { player?.pause() }
                    playing = false
                    app.strata.net.Casting.offer(castContext, listOf(path))
                }) { Icon(Icons.Filled.Tv, contentDescription = "Play on a TV", tint = Color.White) }
                if (activity != null && !failed) {
                    IconButton(onClick = {
                        runCatching { activity.enterPictureInPictureMode(pipParams(videoSize, autoEnter = playing)) }
                    }) {
                        Icon(Icons.Filled.PictureInPictureAlt, contentDescription = "Float in a small window", tint = Color.White)
                    }
                }
                if (!failed) Box {
                    IconButton(onClick = { more = true }) { PackIcon(IconRole.MORE, Icons.Filled.MoreVert, contentDescription = "More", tint = Color.White) }
                    DropdownMenu(expanded = more, onDismissRequest = { more = false }, modifier = Modifier.widthIn(max = 320.dp)) {
                        DropdownMenuItem(text = { TickText(fill.value, "Fill the screen") }, onClick = { more = false; fill.value = !fill.value })
                        DropdownMenuItem(text = { TickText(repeat.value, "Repeat") }, onClick = { more = false; repeat.value = !repeat.value })
                        if (activity != null) DropdownMenuItem(text = { Text("Turn the screen") }, onClick = {
                            more = false
                            val wide = activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
                            activity.requestedOrientation = if (wide) ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                        })
                        DropdownMenuItem(text = { Text("Lock the screen") }, onClick = { more = false; locked = true })
                        if (cues.isNotEmpty()) {
                            // These stay open, to be tapped until the words fit the voices.
                            val shown = if (shiftMs == 0) "" else " (now %+.1f s)".format(shiftMs / 1000f)
                            DropdownMenuItem(text = { Text("Subtitles later$shown") }, onClick = { shiftMs += 500 })
                            DropdownMenuItem(text = { Text("Subtitles sooner$shown") }, onClick = { shiftMs -= 500 })
                        }
                        for ((track, name) in sounds) {
                            DropdownMenuItem(text = { TickText(track == sound, name) }, onClick = {
                                more = false
                                if (runCatching { media?.selectTrack(track) }.isSuccess) sound = track else said = "Couldn't change the sound"
                            })
                        }
                    }
                }
                if (onDelete != null) IconButton(onClick = {
                    runCatching { player?.stopPlayback() }
                    onDelete()
                    onBack()
                }) {
                    Icon(androidx.compose.material.icons.Icons.Outlined.Delete, contentDescription = "Delete", tint = Color.White)
                }
                IconButton(onClick = onOpenElsewhere) {
                    PackIcon(IconRole.OPEN_WITH, Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "Open with another app", tint = Color.White)
                }
            }
        }

        AnimatedVisibility(controls && !failed && !floating && !locked, enter = fadeIn(LocalMotion.current.effect()), exit = fadeOut(LocalMotion.current.effect()), modifier = Modifier.align(Alignment.BottomCenter)) {
            Column(Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.55f)).navigationBarsPadding().padding(horizontal = 12.dp, vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(clock(dragging?.toInt() ?: positionMs), color = Color.White, style = MaterialTheme.typography.labelMedium, modifier = Modifier.unspoken())
                Slider(
                    value = dragging ?: positionMs.toFloat(),
                    onValueChange = { dragging = it },
                    onValueChangeFinished = {
                        dragging?.let { goTo(it.toInt()) }
                        dragging = null
                    },
                    valueRange = 0f..lengthMs.coerceAtLeast(1).toFloat(),
                    enabled = lengthMs > 0,
                    colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color.White.copy(alpha = 0.3f)),
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                        .slidesAlong(
                            "Place in the video", if (lengthMs > 0) positionMs.toFloat() / lengthMs else 0f, "${clock(positionMs)} of ${clock(lengthMs)}",
                            words = { clock((it * lengthMs).toInt()) },
                        ) { goTo((it * lengthMs).toInt()) },
                )
                Text(clock(lengthMs), color = Color.White, style = MaterialTheme.typography.labelMedium, modifier = Modifier.unspoken())
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    TextButton(onClick = { speedMenu = true }, modifier = Modifier.semantics { contentDescription = "Speed" }) { Text("${speed.value.toString().removeSuffix(".0")}\u00d7", color = Color.White) }
                    DropdownMenu(expanded = speedMenu, onDismissRequest = { speedMenu = false }) {
                        for (choice in VideoTouch.speeds) {
                            DropdownMenuItem(
                                text = { TickText(choice == speed.value, choice.toString().removeSuffix(".0") + "\u00d7") },
                                onClick = { speedMenu = false; speed.value = choice; if (playing) applySpeed() },
                            )
                        }
                    }
                }
                val faint = Color.White.copy(alpha = 0.35f)
                IconButton(onClick = { onPrevious?.invoke() }, enabled = onPrevious != null) {
                    Icon(Icons.Filled.SkipPrevious, contentDescription = "Previous video", tint = if (onPrevious != null) Color.White else faint)
                }
                IconButton(onClick = {
                    if (playing) {
                        player?.pause()
                        playing = false
                    } else {
                        play()
                    }
                }, modifier = Modifier.size(56.dp)) {
                    Icon(
                        if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (playing) "Pause" else "Play",
                        tint = Color.White,
                        modifier = Modifier.size(40.dp),
                    )
                }
                IconButton(onClick = { onNext?.invoke() }, enabled = onNext != null) {
                    Icon(Icons.Filled.SkipNext, contentDescription = "Next video", tint = if (onNext != null) Color.White else faint)
                }
                Box(Modifier.weight(1f))
            }
            }
        }
    }
}

/** The floating window takes the video's shape, kept within what Android allows (between 1:2.39 and 2.39:1). */
private fun pipParams(size: Rational?, autoEnter: Boolean): PictureInPictureParams {
    val shape = size?.let {
        val ratio = it.toFloat()
        when {
            ratio > 2.39f -> Rational(239, 100)
            ratio < 1 / 2.39f -> Rational(100, 239)
            else -> it
        }
    } ?: Rational(16, 9)
    val builder = PictureInPictureParams.Builder().setAspectRatio(shape)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) builder.setAutoEnterEnabled(autoEnter).setSeamlessResizeEnabled(true)
    return builder.build()
}

/** A menu's line with a tick before it while it is on; TalkBack hears "Ticked" or "Not ticked" instead of the mark. */
@Composable
private fun TickText(on: Boolean, words: String) = Text(
    (if (on) "\u2713 " else "") + words, maxLines = 1, overflow = TextOverflow.Ellipsis,
    modifier = Modifier.clearAndSetSemantics { text = AnnotatedString(words); stateDescription = if (on) "Ticked" else "Not ticked" },
)

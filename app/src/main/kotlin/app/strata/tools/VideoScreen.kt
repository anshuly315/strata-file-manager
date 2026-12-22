package app.strata.tools

import app.strata.skin.IconRole
import app.strata.skin.PackIcon
import android.widget.VideoView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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

private fun clock(millis: Int): String {
    val seconds = (millis / 1000).coerceAtLeast(0)
    val h = seconds / 3600
    val m = seconds % 3600 / 60
    val s = seconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/**
 * A basic video player on Android's own player: play, pause and a bar to seek with. A tap hides
 * or shows the controls. What Android can't play is offered to another app.
 */
@Composable
fun VideoScreen(
    path: String,
    onBack: () -> Unit,
    onOpenElsewhere: () -> Unit,
    /** Deletes the video (to the recycle bin when it is on) at once, with no question; the player then closes. */
    onDelete: (() -> Unit)? = null,
) {
    var player by remember(path) { mutableStateOf<VideoView?>(null) }
    var playing by remember(path) { mutableStateOf(false) }
    var failed by remember(path) { mutableStateOf(false) }
    var lengthMs by remember(path) { mutableIntStateOf(0) }
    var positionMs by remember(path) { mutableIntStateOf(0) }
    // Where the finger is on the seek bar; null when it isn't being dragged.
    var dragging by remember { mutableStateOf<Float?>(null) }
    var controls by remember { mutableStateOf(true) }
    val activity = LocalContext.current as? ComponentActivity
    // Floating over other apps in a small window (picture in picture).
    var floating by remember { mutableStateOf(activity?.isInPictureInPictureMode == true) }
    var videoSize by remember(path) { mutableStateOf<Rational?>(null) }
    // Subtitle files in the video's folder, the matching ones first, and the one shown.
    var subtitleFiles by remember(path) { mutableStateOf(listOf<String>()) }
    var subtitleName by remember(path) { mutableStateOf<String?>(null) }
    var cues by remember(path) { mutableStateOf(listOf<Cue>()) }
    var subtitleMenu by remember { mutableStateOf(false) }
    val folder = remember(path) { Paths.parent(path) }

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
    // The controls step aside a few seconds after playback starts.
    LaunchedEffect(playing, controls) {
        if (playing && controls && dragging == null) {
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
        player?.pause()
        playing = false
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { controls = !controls },
        contentAlignment = Alignment.Center,
    ) {
        if (failed) {
            Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Android's own player can't play this video.", color = Color.White, textAlign = TextAlign.Center)
                FilledTonalButton(onClick = onOpenElsewhere) { Text("Open with…") }
            }
        } else {
            AndroidView(
                factory = { context ->
                    VideoView(context).apply {
                        setOnPreparedListener { media ->
                            lengthMs = media.duration.coerceAtLeast(0)
                            if (media.videoWidth > 0 && media.videoHeight > 0) videoSize = Rational(media.videoWidth, media.videoHeight)
                            start()
                            playing = true
                        }
                        setOnCompletionListener {
                            playing = false
                            positionMs = lengthMs
                            controls = true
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
                onRelease = { it.stopPlayback() },
            )
        }

        val line = if (cues.isEmpty()) null else Subtitles.at(cues, (dragging?.toLong() ?: positionMs.toLong()))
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
                    .padding(bottom = if (controls) 72.dp else if (floating) 4.dp else 24.dp, start = 16.dp, end = 16.dp)
                    .background(Color.Black.copy(alpha = 0.35f))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }

        AnimatedVisibility(controls && !floating, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopCenter)) {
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
                                    text = { Text((if (name == subtitleName) "✓ " else "") + name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    onClick = { subtitleMenu = false; scope.launch { loadSubtitles(name) } },
                                )
                            }
                        }
                    }
                }
                if (activity != null && !failed) {
                    IconButton(onClick = {
                        runCatching { activity.enterPictureInPictureMode(pipParams(videoSize, autoEnter = playing)) }
                    }) {
                        Icon(Icons.Filled.PictureInPictureAlt, contentDescription = "Float in a small window", tint = Color.White)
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

        AnimatedVisibility(controls && !failed && !floating, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.BottomCenter)) {
            Row(
                Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.55f)).navigationBarsPadding().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = {
                    val view = player ?: return@IconButton
                    if (playing) {
                        view.pause()
                        playing = false
                    } else {
                        // Play again from the start once the end has been reached.
                        if (lengthMs > 0 && positionMs >= lengthMs - 500) view.seekTo(0)
                        view.start()
                        playing = true
                    }
                }) {
                    Icon(
                        if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (playing) "Pause" else "Play",
                        tint = Color.White,
                        modifier = Modifier.size(32.dp),
                    )
                }
                Text(clock(dragging?.toInt() ?: positionMs), color = Color.White, style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = dragging ?: positionMs.toFloat(),
                    onValueChange = { dragging = it },
                    onValueChangeFinished = {
                        dragging?.let { target ->
                            player?.seekTo(target.toInt())
                            positionMs = target.toInt()
                        }
                        dragging = null
                    },
                    valueRange = 0f..lengthMs.coerceAtLeast(1).toFloat(),
                    enabled = lengthMs > 0,
                    colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color.White.copy(alpha = 0.3f)),
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                )
                Text(clock(lengthMs), color = Color.White, style = MaterialTheme.typography.labelMedium)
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

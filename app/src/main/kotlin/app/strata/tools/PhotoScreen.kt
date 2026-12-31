package app.strata.tools

import app.strata.skin.ClockOver
import app.strata.skin.UnderClock
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import app.strata.feel.announced
import app.strata.motion.LocalMotion
import app.strata.skin.Corner
import kotlinx.coroutines.launch
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.outlined.Share
import app.strata.skin.IconRole
import app.strata.skin.PackIcon
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import app.strata.feel.LocalFeel
import app.strata.feel.LocalHaptics
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalDensity
import app.strata.ops.Operations
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material.icons.filled.Wallpaper
import app.strata.browser.setPictureAs
import app.strata.vfs.Paths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Photos are read at up to this many pixels on the longer side: sharp when zoomed, light on memory. */
private const val LONGEST = 2560

internal fun decodePhoto(path: String): ImageBitmap? = try {
    val fs = Operations.fs
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    fs.openInput(path).use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > LONGEST) sample *= 2
    val raw = fs.openInput(path).use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
    // Camera photos are often stored sideways with a note saying how to turn them.
    val turn = try {
        when (fs.openInput(path).use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
    } catch (_: Exception) {
        0f
    }
    val upright = if (raw == null || turn == 0f) raw else Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postRotate(turn) }, true)
    upright?.asImageBitmap()
} catch (_: Throwable) {
    null
}

/** Where a photo was taken, as the camera wrote it into the file, or null when it didn't. */
private fun placeOf(path: String): Pair<Double, Double>? = try {
    val spot = FloatArray(2)
    val found = Operations.fs.openInput(path).use { ExifInterface(it).getLatLong(spot) }
    if (found && (spot[0] != 0f || spot[1] != 0f)) spot[0].toDouble() to spot[1].toDouble() else null
} catch (_: Throwable) {
    null
}

/** How long each picture stays up in a slide show. */
private const val SLIDE_MILLIS = 3500L

/**
 * A simple photo preview: the picture on black, pinch or double tap to zoom, swipe to the
 * next picture in the same folder. A tap hides or shows the bar. Slide show plays the folder,
 * Map shows where a photo was taken, and Delete removes it at once, with no question.
 */
@Composable
fun PhotoScreen(
    path: String,
    onBack: () -> Unit,
    onOpenElsewhere: (String) -> Unit,
    /** Deletes one picture (to the recycle bin when [binOn]); the viewer moves on to the next. */
    onDelete: ((String) -> Unit)? = null,
    binOn: Boolean = true,
) {
    ClockOver(UnderClock.BLACK)
    // The other pictures in the folder, in name order, so a swipe moves between them.
    val photos by produceState<List<String>?>(null, path) {
        value = withContext(Dispatchers.IO) {
            val folder = Paths.parent(path)
            val found = try {
                if (folder == null) null else Operations.fs.list(folder)
            } catch (_: Exception) {
                null
            }
            found?.filter { !it.isDirectory && it.extension in Tools.photoTypes }
                ?.sortedBy { it.name.lowercase() }
                ?.map { it.path }
                ?.takeIf { path in it }
                ?: listOf(path)
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val list = photos
        if (list != null) PhotoPager(list, list.indexOf(path).coerceAtLeast(0), onBack, onOpenElsewhere, onDelete, binOn)
    }
}

@Composable
private fun PhotoPager(
    all: List<String>,
    start: Int,
    onBack: () -> Unit,
    onOpenElsewhere: (String) -> Unit,
    onDelete: ((String) -> Unit)?,
    binOn: Boolean,
) {
    // Pictures deleted from here leave the row at once; the deletion itself runs in the queue.
    var gone by remember { mutableStateOf(emptySet<String>()) }
    // Copies made by the editor join the row beside the photo they came from.
    var made by remember { mutableStateOf(emptyMap<String, String>()) }
    /** Goes up when a photo was changed in place, so it is read again. */
    var changed by remember { mutableStateOf(emptyMap<String, Int>()) }
    var editing by remember { mutableStateOf<String?>(null) }
    var notes by remember { mutableStateOf<String?>(null) }
    var goTo by remember { mutableStateOf<String?>(null) }
    val photos = remember(all, gone, made) {
        fun withCopies(p: String): List<String> = listOf(p) + made.filterValues { it == p }.keys.sorted().flatMap(::withCopies)
        all.flatMap(::withCopies).filter { it !in gone }
    }
    if (photos.isEmpty()) {
        androidx.compose.runtime.LaunchedEffect(Unit) { onBack() }
        return
    }
    val pager = rememberPagerState(initialPage = start) { photos.size }
    var bars by remember { mutableStateOf(true) }
    var details by remember { mutableStateOf<app.strata.vfs.FileEntry?>(null) }
    var playing by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(note) {
        if (note != null) {
            kotlinx.coroutines.delay(2500)
            note = null
        }
    }
    LaunchedEffect(goTo, photos) { goTo?.let { to -> photos.indexOf(to).takeIf { it >= 0 }?.let { pager.scrollToPage(it); goTo = null } } }
    val motion = LocalMotion.current
    // A slide show moves on by itself and starts again after the last picture; a tap stops it.
    LaunchedEffect(playing, photos.size) {
        if (!playing) return@LaunchedEffect
        bars = false
        while (true) {
            kotlinx.coroutines.delay(SLIDE_MILLIS)
            if (photos.size < 2) continue
            val next = (pager.currentPage + 1) % photos.size
            if (next == 0 || !motion.enabled) pager.scrollToPage(next) else pager.animateScrollToPage(next, animationSpec = motion.effect(600))
        }
    }
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.DisposableEffect(playing) {
        view.keepScreenOn = playing
        onDispose { view.keepScreenOn = false }
    }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val pageContext = LocalContext.current
    Box(Modifier.fillMaxSize()) {
        HorizontalPager(state = pager, modifier = Modifier.fillMaxSize(), key = { photos[it] }) { page ->
            PhotoPage(
                photos[page],
                version = changed[photos[page]] ?: 0,
                active = pager.settledPage == page,
                barsShown = bars,
                onTap = { if (playing) { playing = false; bars = true } else bars = !bars },
                onClose = onBack,
            )
        }
        AnimatedVisibility(bars, enter = fadeIn(motion.effect()), exit = fadeOut(motion.effect())) {
            Row(
                Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.55f)).statusBarsPadding().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) { PackIcon(IconRole.BACK, Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White) }
                Column(Modifier.weight(1f)) {
                    Text(
                        Paths.name(photos[pager.currentPage]),
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val said = note
                    if (said != null || photos.size > 1) {
                        Text(
                            said ?: "${pager.currentPage + 1} of ${photos.size}",
                            color = Color.White.copy(alpha = 0.7f),
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.announced(said != null),
                        )
                    }
                }
                val context = LocalContext.current
                // Editing, wallpaper and contact apps need the file itself, so not for pictures behind the helper or on a server.
                val local = !Operations.fs.needsCopyToOpen(photos[pager.currentPage])
                if (local) IconButton(onClick = { playing = false; editing = photos[pager.currentPage] }) {
                    Icon(Icons.Outlined.Edit, contentDescription = "Edit", tint = Color.White)
                }
                IconButton(onClick = { onOpenElsewhere(photos[pager.currentPage]) }) {
                    PackIcon(IconRole.OPEN_WITH, Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "Open with another app", tint = Color.White)
                }
                var menu by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "More", tint = Color.White) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (local) DropdownMenuItem(text = { Text("Use as…") }, leadingIcon = { Icon(Icons.Filled.Wallpaper, contentDescription = null) }, onClick = { menu = false; setPictureAs(context, photos[pager.currentPage]) })
                        DropdownMenuItem(text = { Text("Print") }, onClick = {
                            menu = false
                            val target = photos[pager.currentPage]
                            scope.launch {
                                val picture = withContext(Dispatchers.IO) { decodePhoto(target) }
                                note = Printing.print(context, java.io.File(target), Paths.name(target)) { picture?.let { it.asAndroidBitmap() } }
                            }
                        })
                        if (app.strata.settings.Features.on(app.strata.settings.Feature.CAST) && app.strata.net.Casting.canCast(photos[pager.currentPage])) DropdownMenuItem(text = { Text("Play on a TV") }, onClick = {
                            menu = false
                            playing = false
                            app.strata.net.Casting.offer(context, photos.filter { app.strata.net.Casting.canCast(it) }, photos[pager.currentPage])
                        })
                        if (local) DropdownMenuItem(text = { Text("Caption, date and place") }, onClick = { menu = false; notes = photos[pager.currentPage] })
                    }
                }
            }
        }
        // Share, details and delete along the bottom, within reach, as in the phone's own gallery.
        AnimatedVisibility(bars, enter = fadeIn(motion.effect()), exit = fadeOut(motion.effect()), modifier = Modifier.align(Alignment.BottomCenter)) {
            Row(
                Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.55f)).navigationBarsPadding().padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                fun current() = photos[pager.currentPage.coerceIn(0, photos.lastIndex)]
                PhotoAction("Share", Icons.Outlined.Share) {
                    scope.launch {
                        val entry = withContext(Dispatchers.IO) { runCatching { Operations.fs.stat(current()) }.getOrNull() }
                        if (entry != null) app.strata.browser.shareFiles(pageContext, listOf(entry))
                    }
                }
                if (photos.size > 1) PhotoAction("Slide show", Icons.Filled.Slideshow) { playing = true }
                PhotoAction("Map", Icons.Outlined.Place) {
                    val target = current()
                    scope.launch {
                        val place = withContext(Dispatchers.IO) { placeOf(target) }
                        note = if (place == null) "No place is saved in this photo" else app.strata.browser.showOnMap(pageContext, place.first, place.second, Paths.name(target))
                    }
                }
                PhotoAction("Details", Icons.Outlined.Info) {
                    scope.launch { details = withContext(Dispatchers.IO) { runCatching { Operations.fs.stat(current()) }.getOrNull() } }
                }
                // No question asked: the picture goes at once and the next one shows.
                if (onDelete != null) PhotoAction("Delete", Icons.Outlined.Delete) {
                    val target = current()
                    onDelete(target)
                    gone = gone + target
                    note = if (binOn) "Moved ${Paths.name(target)} to the recycle bin" else "Deleted ${Paths.name(target)}"
                }
            }
        }
    }
    notes?.let { target ->
        PhotoNotesDialog(target, onDismiss = { notes = null }, onDone = { note = it; notes = null })
    }
    editing?.let { target ->
        PhotoEditScreen(target, binOn = binOn, onClose = { editing = null }, onSaved = { path, said ->
            editing = null
            note = said
            if (path == target) changed = changed + (path to (changed[path] ?: 0) + 1) else { made = made + (path to target); goTo = path }
        })
    }
    details?.let { entry -> PropertiesDialog(listOf(entry)) { details = null } }
}

/** A labelled white button on the photo viewer's bottom bar. */
@Composable
private fun PhotoAction(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Column(
        Modifier.clip(Corner.ROW.shape).clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick).padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, tint = Color.White)
        Text(label, color = Color.White, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

@Composable
private fun PhotoPage(path: String, version: Int, active: Boolean, barsShown: Boolean, onTap: () -> Unit, onClose: () -> Unit) {
    // False until the first try has finished, so the spinner and "can't show" don't swap places.
    var tried by remember(path) { mutableStateOf(false) }
    val photo by produceState<ImageBitmap?>(null, path, version) {
        value = withContext(Dispatchers.IO) { decodePhoto(path) }
        tried = true
    }
    var scale by remember(path) { mutableFloatStateOf(1f) }
    var offset by remember(path) { mutableStateOf(Offset.Zero) }
    // Flick down to close: how far the picture has been pulled down, and the pull that counts.
    val feel = LocalFeel.current
    val haptics = LocalHaptics.current
    var pull by remember(path) { mutableFloatStateOf(0f) }
    val closeAt = with(LocalDensity.current) { 120.dp.toPx() }
    val pullState = rememberDraggableState { delta ->
        val before = pull >= closeAt
        pull = (pull + delta).coerceAtLeast(0f)
        if (pull >= closeAt && !before) haptics.threshold()
    }
    // Coming back to a picture shows it whole again.
    LaunchedEffect(active) {
        if (!active) {
            scale = 1f
            offset = Offset.Zero
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .draggable(
                state = pullState,
                orientation = Orientation.Vertical,
                enabled = feel.flickClose && scale <= 1f,
                onDragStopped = { velocity ->
                    if (pull >= closeAt || (pull > closeAt / 3f && velocity > 2000f)) {
                        onClose()
                    } else {
                        animate(pull, 0f) { value, _ -> pull = value }
                    }
                },
            )
            .semantics(mergeDescendants = true) { onClick(if (barsShown) "hide the buttons" else "show the buttons") { onTap(); true } }
            .pointerInput(path) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = {
                        scale = if (scale > 1f) 1f else 2.5f
                        offset = Offset.Zero
                    },
                )
            }
            .pointerInput(path) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        // One finger on a picture shown whole is left to the pager, so it can swipe to the next one.
                        if (event.changes.size > 1 || scale > 1f) {
                            scale = (scale * event.calculateZoom()).coerceIn(1f, 6f)
                            val reachX = size.width * (scale - 1f) / 2f
                            val reachY = size.height * (scale - 1f) / 2f
                            val moved = offset + event.calculatePan()
                            offset = Offset(moved.x.coerceIn(-reachX, reachX), moved.y.coerceIn(-reachY, reachY))
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val shown = photo
        when {
            shown != null -> Image(
                bitmap = shown,
                contentDescription = Paths.name(path),
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    // Pulled down, the picture shrinks a little and thins out, as if being put away.
                    val away = (pull / (closeAt * 2f)).coerceIn(0f, 1f)
                    scaleX = scale * (1f - 0.25f * away)
                    scaleY = scale * (1f - 0.25f * away)
                    translationX = offset.x
                    translationY = offset.y + pull
                    alpha = 1f - 0.5f * away
                },
            )
            tried -> Text("This picture can't be shown here.", color = Color.White.copy(alpha = 0.8f))
            else -> CircularProgressIndicator(color = Color.White)
        }
    }
}

/** The picture at [path] the right way up, at the viewer's size, or null when it can't be read. */
fun photoBitmap(path: String): Bitmap? = decodePhoto(path)?.asAndroidBitmap()

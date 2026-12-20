package app.strata.tools

import kotlinx.coroutines.launch
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Info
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

private fun decodePhoto(path: String): ImageBitmap? = try {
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

/**
 * A simple photo preview: the picture on black, pinch or double tap to zoom, swipe to the
 * next picture in the same folder. A tap hides or shows the bar.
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
    val photos = remember(all, gone) { all.filter { it !in gone } }
    if (photos.isEmpty()) {
        androidx.compose.runtime.LaunchedEffect(Unit) { onBack() }
        return
    }
    val pager = rememberPagerState(initialPage = start) { photos.size }
    var bars by remember { mutableStateOf(true) }
    var asking by remember { mutableStateOf<String?>(null) }
    var details by remember { mutableStateOf<app.strata.vfs.FileEntry?>(null) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val pageContext = LocalContext.current
    Box(Modifier.fillMaxSize()) {
        HorizontalPager(state = pager, modifier = Modifier.fillMaxSize(), key = { photos[it] }) { page ->
            PhotoPage(photos[page], active = pager.settledPage == page, onTap = { bars = !bars }, onClose = onBack)
        }
        AnimatedVisibility(bars, enter = fadeIn(), exit = fadeOut()) {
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
                    if (photos.size > 1) {
                        Text("${pager.currentPage + 1} of ${photos.size}", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall)
                    }
                }
                val context = LocalContext.current
                // Wallpaper and contact apps read the file itself, so not for pictures behind the helper or on a server.
                if (!Operations.fs.needsCopyToOpen(photos[pager.currentPage])) {
                    IconButton(onClick = { setPictureAs(context, photos[pager.currentPage]) }) {
                        Icon(Icons.Filled.Wallpaper, contentDescription = "Use as wallpaper", tint = Color.White)
                    }
                }
                IconButton(onClick = { onOpenElsewhere(photos[pager.currentPage]) }) {
                    PackIcon(IconRole.OPEN_WITH, Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "Open with another app", tint = Color.White)
                }
            }
        }
        // Share, details and delete along the bottom, within reach, as in the phone's own gallery.
        AnimatedVisibility(bars, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.BottomCenter)) {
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
                PhotoAction("Details", Icons.Outlined.Info) {
                    scope.launch { details = withContext(Dispatchers.IO) { runCatching { Operations.fs.stat(current()) }.getOrNull() } }
                }
                if (onDelete != null) PhotoAction("Delete", Icons.Outlined.Delete) { asking = current() }
            }
        }
    }
    details?.let { entry -> PropertiesDialog(listOf(entry)) { details = null } }
    asking?.let { target ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { asking = null },
            title = { Text(if (binOn) "Move to the recycle bin?" else "Delete this picture?") },
            text = { Text(if (binOn) "${Paths.name(target)} can be brought back from the recycle bin for 30 days." else "${Paths.name(target)} will be deleted for good.") },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    asking = null
                    onDelete?.invoke(target)
                    gone = gone + target
                }) { Text(if (binOn) "Move" else "Delete") }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { asking = null }) { Text("Cancel") } },
        )
    }
}

/** A labelled white button on the photo viewer's bottom bar. */
@Composable
private fun PhotoAction(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Column(
        Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, tint = Color.White)
        Text(label, color = Color.White, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun PhotoPage(path: String, active: Boolean, onTap: () -> Unit, onClose: () -> Unit) {
    // False until the first try has finished, so the spinner and "can't show" don't swap places.
    var tried by remember(path) { mutableStateOf(false) }
    val photo by produceState<ImageBitmap?>(null, path) {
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

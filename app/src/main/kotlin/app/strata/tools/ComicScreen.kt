package app.strata.tools

import app.strata.skin.ClockOver
import app.strata.skin.UnderClock
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import app.strata.feel.unspoken
import app.strata.feel.slides
import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.CompositionLocalProvider
import app.strata.skin.IconRole
import app.strata.skin.PackIcon
import app.strata.vfs.Comic
import app.strata.vfs.Paths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private fun decodePage(bytes: ByteArray): ImageBitmap? = try {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 3200) sample *= 2
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
} catch (_: Throwable) {
    null
}

private fun comicPrefs(context: Context) = context.getSharedPreferences("reader", Context.MODE_PRIVATE)

/**
 * Reads a comic book (.cbz, .cbr, .cb7, .cbt) a page at a time on black: swipe or tap the sides to
 * turn, pinch or double tap to zoom, tap the middle for the bars. Right-to-left turning is there
 * for manga. The page reached is kept for each book.
 */
@Composable
fun ComicScreen(path: String, onBack: () -> Unit, onOpenElsewhere: () -> Unit) {
    ClockOver(UnderClock.BLACK)
    val context = LocalContext.current
    val prefs = remember { comicPrefs(context) }
    var problem by remember(path) { mutableStateOf<String?>(null) }
    val comic by produceState<Comic?>(null, path) {
        val scratch = File(File(context.cacheDir, "comic"), System.nanoTime().toString())
        val opened = withContext(Dispatchers.IO) {
            try {
                // Books left unpacked by a reader that was closed abruptly are cleared first.
                scratch.parentFile?.listFiles()?.forEach { it.deleteRecursively() }
                Comic.open(localCopy(context, path, limit = 1024L shl 20), scratch).also {
                    if (it.pages.isEmpty()) { it.close(); throw IllegalArgumentException("This comic has no pictures in it") }
                }
            } catch (e: Exception) {
                problem = e.message ?: "Couldn't open this comic"
                null
            }
        }
        value = opened
        awaitDispose { runCatching { opened?.close() } }
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val open = comic
        when {
            open != null -> ComicPages(path, open, prefs.getInt("page:$path", 0), onBack, onOpenElsewhere)
            else -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (problem != null) Text(problem!!, color = Color.White.copy(alpha = 0.85f), modifier = Modifier.padding(32.dp)) else CircularProgressIndicator(color = Color.White)
                }
                IconButton(onClick = onBack, modifier = Modifier.statusBarsPadding().padding(4.dp)) {
                    PackIcon(IconRole.BACK, Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
            }
        }
    }
}

@Composable
private fun ComicPages(path: String, comic: Comic, start: Int, onBack: () -> Unit, onOpenElsewhere: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { comicPrefs(context) }
    val scope = rememberCoroutineScope()
    val count = comic.pages.size
    val pager = rememberPagerState(initialPage = start.coerceIn(0, count - 1)) { count }
    var bars by remember { mutableStateOf(true) }
    var menu by remember { mutableStateOf(false) }
    var rightToLeft by remember { mutableStateOf(prefs.getBoolean("rtl", false)) }
    var sliding by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(pager.settledPage) { prefs.edit().putInt("page:$path", pager.settledPage).apply() }
    fun turn(by: Int) {
        val to = (pager.currentPage + by).coerceIn(0, count - 1)
        if (to != pager.currentPage) scope.launch { pager.animateScrollToPage(to) }
    }
    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalLayoutDirection provides if (rightToLeft) LayoutDirection.Rtl else LayoutDirection.Ltr) {
            HorizontalPager(state = pager, modifier = Modifier.fillMaxSize(), beyondViewportPageCount = 1, key = { it }) { page ->
                ComicPage(
                    comic = comic,
                    index = page,
                    active = pager.settledPage == page,
                    barsShown = bars,
                    onBars = { bars = !bars },
                    onTurn = ::turn,
                    onTap = { x, width ->
                        // The left and right thirds turn the page; the middle shows or hides the bars.
                        val forward = if (rightToLeft) -1 else 1
                        when {
                            x < width / 3f -> turn(-forward)
                            x > width * 2f / 3f -> turn(forward)
                            else -> bars = !bars
                        }
                    },
                )
            }
        }
        if (bars) {
            Row(
                Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.6f)).statusBarsPadding().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) { PackIcon(IconRole.BACK, Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White) }
                Column(Modifier.weight(1f)) {
                    Text(Paths.name(path), color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Page ${pager.currentPage + 1} of $count", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall)
                }
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "More", tint = Color.White) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text("Right to left") },
                        trailingIcon = { if (rightToLeft) Icon(Icons.Filled.Check, contentDescription = "On") },
                        onClick = { menu = false; rightToLeft = !rightToLeft; prefs.edit().putBoolean("rtl", rightToLeft).apply() },
                    )
                    DropdownMenuItem(text = { Text("Open with…") }, onClick = { menu = false; onOpenElsewhere() })
                }
            }
            if (count > 1) {
                Row(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.6f)).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val shown = sliding ?: pager.currentPage.toFloat()
                    Text("${shown.toInt() + 1}", color = Color.White, style = MaterialTheme.typography.labelLarge, modifier = Modifier.unspoken())
                    CompositionLocalProvider(LocalLayoutDirection provides if (rightToLeft) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                        Slider(
                            value = shown,
                            onValueChange = { sliding = it },
                            onValueChangeFinished = {
                                sliding?.let { to -> scope.launch { pager.scrollToPage(to.toInt().coerceIn(0, count - 1)) } }
                                sliding = null
                            },
                            valueRange = 0f..(count - 1).toFloat(),
                            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color.White.copy(alpha = 0.3f)),
                            modifier = Modifier.weight(1f).padding(horizontal = 12.dp).slides("Page", "${shown.toInt() + 1} of $count"),
                        )
                    }
                    Text("$count", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelLarge, modifier = Modifier.unspoken())
                }
            }
        }
    }
}

@Composable
private fun ComicPage(comic: Comic, index: Int, active: Boolean, barsShown: Boolean, onBars: () -> Unit, onTurn: (Int) -> Unit, onTap: (x: Float, width: Float) -> Unit) {
    var tried by remember(index) { mutableStateOf(false) }
    val picture by produceState<ImageBitmap?>(null, index) {
        value = withContext(Dispatchers.IO) { comic.page(index)?.let(::decodePage) }
        tried = true
    }
    var scale by remember(index) { mutableFloatStateOf(1f) }
    var offset by remember(index) { mutableStateOf(Offset.Zero) }
    LaunchedEffect(active) {
        if (!active) { scale = 1f; offset = Offset.Zero }
    }
    Box(
        Modifier
            .fillMaxSize()
            // What the taps on the thirds of a page do, for those who can't aim at them.
            .semantics(mergeDescendants = true) {
                onClick(if (barsShown) "hide the bars" else "show the bars") { onBars(); true }
                customActions = listOf(
                    CustomAccessibilityAction("Next page") { onTurn(1); true },
                    CustomAccessibilityAction("Previous page") { onTurn(-1); true },
                )
            }
            .pointerInput(index) {
                detectTapGestures(
                    onTap = { onTap(it.x, size.width.toFloat()) },
                    onDoubleTap = { scale = if (scale > 1f) 1f else 2.5f; offset = Offset.Zero },
                )
            }
            .pointerInput(index) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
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
        val shown = picture
        when {
            shown != null -> Image(
                bitmap = shown,
                contentDescription = "Page ${index + 1}",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                },
            )
            tried -> Text("This page can't be shown.", color = Color.White.copy(alpha = 0.8f))
            else -> CircularProgressIndicator(color = Color.White)
        }
    }
}

package app.strata.tools

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Pin
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import app.strata.motion.MovingDialog
import app.strata.vfs.Paths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** An open PDF. Android's renderer draws one page at a time, so every use goes through [lock]. */
private class OpenPdf(private val fd: ParcelFileDescriptor, val renderer: PdfRenderer) {
    val lock = Mutex()
    val pages: Int = renderer.pageCount
    /** Width over height of each page, found as pages are first drawn; A4 until then. */
    val ratios = FloatArray(pages) { 0.707f }

    suspend fun draw(index: Int, width: Int): Bitmap? = withContext(Dispatchers.Default) {
        lock.withLock {
            try {
                renderer.openPage(index).use { page ->
                    ratios[index] = page.width.toFloat() / page.height
                    val w = width.coerceIn(64, 2400)
                    val h = (w / ratios[index]).toInt().coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(android.graphics.Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap
                }
            } catch (e: Throwable) {
                android.util.Log.w("Strata", "PDF page $index could not be drawn", e)
                null
            }
        }
    }

    fun close() {
        runCatching { renderer.close() }
        runCatching { fd.close() }
    }
}

/**
 * Reads a PDF: the pages one under another, pinch or double tap to zoom, and "go to page".
 * Drawn by Android's own PDF renderer. Password-protected files are offered to another app.
 */
@Composable
fun PdfScreen(path: String, onBack: () -> Unit, onOpenElsewhere: () -> Unit) {
    val context = LocalContext.current
    var problem by remember(path) { mutableStateOf<String?>(null) }
    // Asked for when the file is locked; Android reads locked PDFs from version 15.
    var password by remember(path) { mutableStateOf<String?>(null) }
    var needsPassword by remember(path) { mutableStateOf(false) }
    var wrongPassword by remember(path) { mutableStateOf(false) }
    val canUnlock = android.os.Build.VERSION.SDK_INT >= 35
    val pdf by produceState<OpenPdf?>(null, path, password) {
        value = withContext(Dispatchers.IO) {
            try {
                val local = localFile(context, path)
                val fd = ParcelFileDescriptor.open(local.file, ParcelFileDescriptor.MODE_READ_ONLY)
                try {
                    val given = password
                    val renderer = if (given != null && android.os.Build.VERSION.SDK_INT >= 35) {
                        PdfRenderer(fd, android.graphics.pdf.LoadParams.Builder().setPassword(given).build())
                    } else {
                        PdfRenderer(fd)
                    }
                    needsPassword = false
                    OpenPdf(fd, renderer)
                } catch (e: Throwable) {
                    fd.close()
                    throw e
                }
            } catch (e: SecurityException) {
                if (canUnlock) {
                    wrongPassword = password != null
                    needsPassword = true
                } else {
                    problem = "This PDF is locked with a password. Android unlocks PDFs from version 15; another app may open it here."
                }
                null
            } catch (e: Throwable) {
                problem = e.message?.let { "This PDF can't be shown: $it" } ?: "This PDF can't be shown."
                null
            }
        }
    }
    // The value is taken now: read at dispose time it would be the newer document, and close that.
    DisposableEffect(pdf) { val opened = pdf; onDispose { opened?.close() } }

    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val current by remember { derivedStateOf { list.firstVisibleItemIndex + 1 } }
    var askPage by remember { mutableStateOf(false) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }

    ViewerScaffold(
        title = Paths.name(path),
        subtitle = pdf?.let { "Page $current of ${it.pages}" },
        onBack = onBack,
        actions = {
            if (pdf != null) IconButton(onClick = { askPage = true }) { Icon(Icons.Filled.Pin, contentDescription = "Go to page") }
            IconButton(onClick = onOpenElsewhere) { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "Open in another app") }
        },
    ) {
        val doc = pdf
        when {
            problem != null -> ToolMessage(problem!!)
            needsPassword -> ToolMessage("This PDF is locked with a password.")
            doc == null -> ToolMessage("Opening…")
            else -> BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF2A2A2A))) {
                val widthPx = with(LocalDensity.current) { maxWidth.roundToPx() }
                val maxPan = widthPx * (zoom - 1f) / 2f
                LazyColumn(
                    state = list,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTapGestures(onDoubleTap = { zoom = if (zoom > 1.01f) 1f else 2f; pan = Offset.Zero })
                        }
                        .pointerInput(Unit) {
                            // Two fingers zoom; one finger still scrolls the list. Sideways panning only while zoomed.
                            detectTransformGestures { _, drag, change, _ ->
                                if (change != 1f || zoom > 1.01f) {
                                    zoom = (zoom * change).coerceIn(1f, 5f)
                                    val limit = size.width * (zoom - 1f) / 2f
                                    pan = Offset((pan.x + drag.x).coerceIn(-limit, limit), 0f)
                                    if (zoom > 1.01f) scope.launch { list.scrollBy(-drag.y / zoom) }
                                }
                            }
                        }
                        .graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = pan.x.coerceIn(-maxPan, maxPan) },
                    contentPadding = PaddingValues(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(doc.pages, key = { it }) { index ->
                        // Sharper when zoomed in, up to a limit that keeps memory in hand.
                        val sharp = if (zoom > 1.5f) 2 else 1
                        val page by produceState<Bitmap?>(null, doc, index, widthPx, sharp) { value = doc.draw(index, widthPx * sharp) }
                        Box(Modifier.fillMaxWidth().aspectRatio(doc.ratios[index]).background(Color.White)) {
                            page?.let { Image(it.asImageBitmap(), contentDescription = "Page ${index + 1}", contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize()) }
                        }
                    }
                }
            }
        }
    }

    if (needsPassword) {
        var typed by remember { mutableStateOf("") }
        var shown by remember { mutableStateOf(false) }
        MovingDialog(
            onDismissRequest = onBack,
            title = { Text("Password") },
            text = {
                androidx.compose.foundation.layout.Column {
                    if (wrongPassword) Text("That password doesn't open it. Try again.", color = app.strata.skin.LocalSkin.current.colors.error)
                    OutlinedTextField(
                        value = typed, onValueChange = { typed = it }, singleLine = true, label = { Text("Password for this PDF") },
                        visualTransformation = if (shown) androidx.compose.ui.text.input.VisualTransformation.None else androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        trailingIcon = { TextButton(onClick = { shown = !shown }) { Text(if (shown) "Hide" else "Show") } },
                    )
                    Text("It is used only to open the file and is not kept.", style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(enabled = typed.isNotEmpty(), onClick = { needsPassword = false; password = typed }) { Text("Open") } },
            dismissButton = { TextButton(onClick = onBack) { Text("Cancel") } },
        )
    }

    if (askPage && pdf != null) {
        var text by remember { mutableStateOf("") }
        val target = text.toIntOrNull()?.takeIf { it in 1..pdf!!.pages }
        MovingDialog(
            onDismissRequest = { askPage = false },
            title = { Text("Go to page") },
            text = {
                OutlinedTextField(
                    value = text, onValueChange = { text = it.filter(Char::isDigit).take(6) }, singleLine = true,
                    label = { Text("1 to ${pdf!!.pages}") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            },
            confirmButton = { TextButton(enabled = target != null, onClick = { askPage = false; scope.launch { list.scrollToItem(target!! - 1) } }) { Text("Go") } },
            dismissButton = { TextButton(onClick = { askPage = false }) { Text("Cancel") } },
        )
    }
}

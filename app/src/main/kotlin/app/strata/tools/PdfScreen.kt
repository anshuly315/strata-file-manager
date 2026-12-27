package app.strata.tools

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import kotlinx.coroutines.isActive
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Share
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.clickable
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.focusRequester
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
fun PdfScreen(
    path: String,
    onBack: () -> Unit,
    onOpenElsewhere: () -> Unit,
    /** Deletes the file (to the recycle bin when it is on) at once, with no question. */
    onDelete: (() -> Unit)? = null,
    /** Moves to the PDF before (-1) or after (+1) this one in the folder; [canStep] says which ways there is one. */
    onStep: (Int) -> Unit = {},
    canStep: (Int) -> Boolean = { false },
    /** Where this file stands among the folder's PDFs, as "2 of 5", when there are several. */
    place: String? = null,
) {
    val context = LocalContext.current
    var problem by remember(path) { mutableStateOf<String?>(null) }
    // Asked for when the file is locked; Android reads locked PDFs from version 15.
    var password by remember(path) { mutableStateOf<String?>(null) }
    var needsPassword by remember(path) { mutableStateOf(false) }
    var wrongPassword by remember(path) { mutableStateOf(false) }
    val canUnlock = android.os.Build.VERSION.SDK_INT >= 35
    // The file as read, for pdfbox to open too once the pages show.
    var opened by remember(path) { mutableStateOf<java.io.File?>(null) }
    val pdf by produceState<OpenPdf?>(null, path, password) {
        value = withContext(Dispatchers.IO) {
            try {
                val local = localFile(context, path)
                val fd = ParcelFileDescriptor.open(local.file, ParcelFileDescriptor.MODE_READ_ONLY)
                try {
                    val renderer = Pdfs.open(local.file, fd, password)
                    needsPassword = false
                    opened = local.file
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

    // Words, contents and links, read with pdfbox after the pages are up. Not for very large files.
    val extras by produceState<PdfExtras?>(null, pdf, opened) {
        val file = opened
        if (pdf == null || file == null || file.length() > 300L * 1024 * 1024) return@produceState
        value = withContext(Dispatchers.IO) { runCatching { PdfExtras.open(context, file, password) }.getOrNull() }
    }
    DisposableEffect(extras) { val e = extras; onDispose { runCatching { e?.close() } } }
    val contents by produceState<List<PdfHeading>>(emptyList(), extras) {
        val e = extras ?: return@produceState
        value = withContext(Dispatchers.IO) { e.contents() }
    }

    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val lift = with(LocalDensity.current) { 120.dp.roundToPx() }
    var pageWidthPx by remember { mutableIntStateOf(0) }
    val current by remember { derivedStateOf { list.firstVisibleItemIndex + 1 } }
    var askPage by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var showContents by remember { mutableStateOf(false) }
    var note by remember(path) { mutableStateOf<String?>(null) }
    // Search: what is looked for, where it was found, which find is showing, and how far the search has got.
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var hits by remember { mutableStateOf<List<PdfHit>?>(null) }
    var hitIndex by remember { mutableIntStateOf(0) }
    var searchedTo by remember { mutableIntStateOf(-1) }
    var searchJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var showHits by remember { mutableStateOf(false) }

    // Opens where it was left, and remembers the page as it changes.
    val spots = remember { context.getSharedPreferences("pdf_spots", android.content.Context.MODE_PRIVATE) }
    LaunchedEffect(pdf) {
        val doc = pdf ?: return@LaunchedEffect
        val last = spots.getInt(path, 0)
        if (last in 1 until doc.pages) {
            list.scrollToItem(last)
            note = "Opened at page ${last + 1}, where you left off"
        }
    }
    LaunchedEffect(current, pdf) {
        if (pdf == null) return@LaunchedEffect
        kotlinx.coroutines.delay(600)
        spots.edit().putInt(path, current - 1).apply()
    }
    // Stepped to the next PDF: the eye sees the new name in the bar, TalkBack is told it.
    var steppedFrom by remember { mutableStateOf(path) }
    LaunchedEffect(path) {
        if (path != steppedFrom && note == null && app.strata.ScreenReaderPlace.reading) note = "Opened ${Paths.name(path)}"
        steppedFrom = path
    }
    // A note in the title bar stays a few seconds, then the page number returns.
    LaunchedEffect(note) {
        if (note != null) {
            kotlinx.coroutines.delay(3500)
            note = null
        }
    }

    fun showHit(i: Int) {
        val all = hits ?: return
        if (all.isEmpty()) return
        hitIndex = ((i % all.size) + all.size) % all.size
        val hit = all[hitIndex]
        // Scrolls so the found words sit a little below the top, not just to the top of their page.
        val ratio = pdf?.ratios?.getOrNull(hit.page) ?: 0.707f
        val top = hit.boxes.minOfOrNull { it.top } ?: 0f
        val offset = (top * pageWidthPx / ratio).toInt() - lift
        scope.launch { list.scrollToItem(hit.page, offset.coerceAtLeast(0)) }
    }

    fun search() {
        val e = extras ?: return
        keyboard?.hide()
        searchJob?.cancel()
        hits = null
        searchedTo = 0
        val asked = query
        searchJob = scope.launch {
            val found = withContext(Dispatchers.IO) {
                e.search(asked, cancelled = { !isActive }, onPage = { searchedTo = it + 1 })
            }
            hits = found
            searchedTo = -1
            if (found.isNotEmpty()) showHit(0)
        }
    }
    var zoom by remember { mutableFloatStateOf(1f) }
    // Text picked by holding a word on a page; each page's characters are read once, when first held.
    var selection by remember { mutableStateOf<PdfSelection?>(null) }
    val glyphs = remember { androidx.compose.runtime.mutableStateMapOf<Int, PageGlyphs>() }
    fun hold(index: Int, x: Float, y: Float) {
        val e = extras ?: return
        scope.launch {
            val g = glyphs[index] ?: withContext(Dispatchers.IO) { runCatching { e.glyphs(index) }.getOrNull() }?.also { glyphs[index] = it } ?: return@launch
            if (g.isEmpty) { note = "Page ${index + 1} has no text to select; it may be a scan"; return@launch }
            val at = g.nearest(x, y) ?: return@launch
            val word = g.wordAt(at)
            selection = PdfSelection(index, word.first, word.last)
        }
    }
    fun stretch(index: Int, x: Float, y: Float) {
        val sel = selection ?: return
        if (sel.page != index) return
        val g = glyphs[index] ?: return
        val at = g.nearest(x, y) ?: return
        val word = g.wordAt(at)
        selection = sel.copy(end = if (at >= sel.anchor) word.last else word.first)
    }
    fun selectedText(): String? {
        val sel = selection ?: return null
        return glyphs[sel.page]?.textOf(sel.range)?.takeIf { it.isNotBlank() }
    }
    var pan by remember { mutableStateOf(Offset.Zero) }

    ViewerScaffold(
        title = Paths.name(path),
        news = note != null,
        subtitle = note ?: pdf?.let { "Page $current of ${it.pages}" + (place?.let { p -> " · PDF $p" } ?: "") },
        onBack = { if (selection != null) selection = null else if (searching) { searching = false; searchJob?.cancel(); hits = null } else onBack() },
        actions = {
            if (pdf != null && extras != null) IconButton(onClick = { searching = !searching; if (!searching) { searchJob?.cancel(); hits = null } }) {
                Icon(Icons.Filled.Search, contentDescription = "Find in this PDF")
            }
            if (contents.isNotEmpty()) IconButton(onClick = { showContents = true }) { Icon(Icons.AutoMirrored.Filled.List, contentDescription = "Contents") }
            if (pdf != null) IconButton(onClick = { askPage = true }) { Icon(Icons.Filled.Pin, contentDescription = "Go to page") }
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "More") }
            androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                if (extras != null) androidx.compose.material3.DropdownMenuItem(text = { Text("Copy text") }, onClick = {
                    menu = false
                    val e = extras ?: return@DropdownMenuItem
                    val page = current - 1
                    scope.launch {
                        val text = withContext(Dispatchers.IO) { runCatching { e.pageText(page) }.getOrDefault("") }
                        note = if (text.isBlank()) "Page $current has no text to copy; it may be a scan" else app.strata.browser.copyText(context, "Page $current", text).let { if (it.endsWith("copied")) "Copied the text of page $current" else it }
                    }
                })
                androidx.compose.material3.DropdownMenuItem(text = { Text("Print") }, onClick = {
                    menu = false
                    scope.launch {
                        note = runCatching { localCopy(context, path) }.fold({ Printing.print(context, it, Paths.name(path)) }, { it.message ?: "Couldn't open this PDF" })
                    }
                })
                androidx.compose.material3.DropdownMenuItem(text = { Text("Open with…") }, onClick = { menu = false; onOpenElsewhere() })
            }
        },
        bottomBar = {
            if (selection == null && !searching) androidx.compose.foundation.layout.Row(
                Modifier.fillMaxWidth().navigationBarsPadding(),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceEvenly,
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                if (place != null) IconButton(enabled = canStep(-1), onClick = { onStep(-1) }) {
                    Icon(androidx.compose.material.icons.Icons.AutoMirrored.Filled.NavigateBefore, contentDescription = "Previous PDF")
                }
                ViewerAction("Share", androidx.compose.material.icons.Icons.Outlined.Share) {
                    scope.launch {
                        val file = opened ?: withContext(Dispatchers.IO) { runCatching { localCopy(context, path) }.getOrNull() }
                        if (file == null) { note = "Couldn't read the file to share it"; return@launch }
                        val entry = app.strata.vfs.FileEntry(file.path, Paths.name(path), isDirectory = false, size = file.length(), lastModified = file.lastModified())
                        app.strata.browser.shareFiles(context, listOf(entry))?.let { note = it }
                    }
                }
                ViewerAction("PDF app", androidx.compose.material.icons.Icons.AutoMirrored.Filled.OpenInNew) {
                    scope.launch {
                        val file = opened ?: withContext(Dispatchers.IO) { runCatching { localCopy(context, path) }.getOrNull() }
                        note = if (file == null) "Couldn't read the file to open it" else app.strata.browser.openInPhoneApp(context, file.path, "application/pdf")
                    }
                }
                if (onDelete != null) ViewerAction("Delete", androidx.compose.material.icons.Icons.Outlined.Delete) { onDelete() }
                if (place != null) IconButton(enabled = canStep(1), onClick = { onStep(1) }) {
                    Icon(androidx.compose.material.icons.Icons.AutoMirrored.Filled.NavigateNext, contentDescription = "Next PDF")
                }
            }
        },
    ) {
        val doc = pdf
        when {
            problem != null -> ToolMessage(problem!!)
            needsPassword -> ToolMessage("This PDF is locked with a password.")
            doc == null -> ToolMessage("Opening…")
            else -> androidx.compose.foundation.layout.Column(Modifier.fillMaxSize()) {
            if (searching) {
                PdfFindBar(
                    query = query,
                    onQuery = { query = it },
                    onSearch = ::search,
                    progress = if (searchedTo >= 0) "Looking at page $searchedTo of ${doc.pages}…" else null,
                    hits = hits,
                    hitIndex = hitIndex,
                    onStep = { showHit(hitIndex + it) },
                    showList = showHits,
                    onShowList = { showHits = it },
                    onPick = { showHits = false; showHit(it) },
                )
            }
            // A sideways swipe on a page shown whole moves to the next or previous PDF in the folder.
            val swipeAt = with(LocalDensity.current) { 90.dp.toPx() }
            val stepNow by androidx.compose.runtime.rememberUpdatedState(onStep)
            val canNow by androidx.compose.runtime.rememberUpdatedState(canStep)
            BoxWithConstraints(
                Modifier.fillMaxSize().background(Color(0xFF2A2A2A)).pointerInput(zoom > 1.01f, selection != null) {
                    if (zoom > 1.01f || selection != null) return@pointerInput
                    // Watched on the way down to the pages, which use up the finger's movement themselves.
                    awaitEachGesture {
                        val first = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial).changes.firstOrNull() ?: return@awaitEachGesture
                        val from = first.position
                        var to = from
                        var oneFinger = true
                        while (true) {
                            val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                            if (event.changes.size > 1) oneFinger = false
                            event.changes.firstOrNull { it.id == first.id }?.let { to = it.position }
                            if (event.changes.none { it.pressed }) break
                        }
                        val across = to.x - from.x
                        val down = to.y - from.y
                        if (oneFinger && kotlin.math.abs(across) >= swipeAt && kotlin.math.abs(across) > 2f * kotlin.math.abs(down)) {
                            val way = if (across < 0) 1 else -1
                            if (canNow(way)) stepNow(way)
                        }
                    }
                },
            ) {
                val widthPx = with(LocalDensity.current) { maxWidth.roundToPx() }
                SideEffect { pageWidthPx = widthPx }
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
                        Box(
                            Modifier.fillMaxWidth().aspectRatio(doc.ratios[index]).background(Color.White)
                                .then(if (extras != null) Modifier.holdToSelect(onHold = { x, y -> hold(index, x, y) }, onDrag = { x, y -> stretch(index, x, y) }) else Modifier),
                        ) {
                            // A page is only a picture to TalkBack, so it is given the page's words where Android lets them be read.
                            val words by produceState("", extras, index, app.strata.ScreenReaderPlace.reading) {
                                val e = extras
                                value = if (e == null || !app.strata.ScreenReaderPlace.reading) "" else withContext(Dispatchers.IO) { runCatching { e.pageText(index) }.getOrDefault("") }
                            }
                            page?.let { Image(it.asImageBitmap(), contentDescription = spokenPage(index + 1, words), contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize()) }
                            // Where the words being looked for are on this page; the one being shown is stronger.
                            val here = hits?.withIndex()?.filter { it.value.page == index }.orEmpty()
                            if (here.isNotEmpty()) {
                                androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                                    for ((i, hit) in here) for (b in hit.boxes) {
                                        drawRect(
                                            color = if (i == hitIndex) Color(0x99FF9800) else Color(0x55FFEB3B),
                                            topLeft = Offset(b.left * size.width - 2f, b.top * size.height - 2f),
                                            size = androidx.compose.ui.geometry.Size((b.right - b.left) * size.width + 4f, (b.bottom - b.top) * size.height + 4f),
                                        )
                                    }
                                }
                            }
                            // The text picked on this page, with its handles.
                            val sel = selection
                            val pageGlyphs = glyphs[index]
                            if (sel != null && sel.page == index && pageGlyphs != null) {
                                PdfSelectionLayer(pageGlyphs, sel) { start, at ->
                                    val s0 = selection ?: return@PdfSelectionLayer
                                    val r = s0.range
                                    selection = if (start) PdfSelection(index, r.last, minOf(at, r.last)) else PdfSelection(index, r.first, maxOf(at, r.first))
                                }
                            }
                            // Links: a web address opens in the browser, a link inside the PDF goes to its page.
                            val links by produceState<List<PdfLink>>(emptyList(), extras, index) {
                                val e = extras ?: return@produceState
                                value = withContext(Dispatchers.IO) { e.links(index) }
                            }
                            for (link in links) {
                                Box(
                                    Modifier
                                        .placeAt(link.box)
                                        .semantics { role = Role.Button; contentDescription = link.uri?.let { "Link to $it" } ?: "Link to page ${link.page + 1}" }
                                        .clickable {
                                            val uri = link.uri
                                            if (uri != null) {
                                                runCatching {
                                                    context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(uri)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                                                }.onFailure { note = "No app opens $uri" }
                                            } else {
                                                scope.launch { list.scrollToItem(link.page) }
                                            }
                                        },
                                )
                            }
                        }
                    }
                }
                selection?.let { sel ->
                    PdfSelectionBar(
                        chars = selectedText()?.length ?: 0,
                        onCopy = {
                            selectedText()?.let { text ->
                                val said = app.strata.browser.copyText(context, "From page ${sel.page + 1}", text)
                                note = if (said.endsWith("copied")) "Copied %,d characters from page ${sel.page + 1}".format(text.length) else said
                            }
                            selection = null
                        },
                        onShare = {
                            selectedText()?.let { text ->
                                runCatching {
                                    context.startActivity(
                                        android.content.Intent.createChooser(
                                            android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, text),
                                            "Share text",
                                        ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                                    )
                                }
                            }
                        },
                        onFind = {
                            selectedText()?.let { text -> query = text.replace(Regex("\\s+"), " ").take(80); searching = true; selection = null; search() }
                        },
                        onWholePage = { glyphs[sel.page]?.all()?.let { selection = PdfSelection(sel.page, it.first, it.last) } },
                        onClose = { selection = null },
                        modifier = Modifier.align(androidx.compose.ui.Alignment.BottomCenter),
                    )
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

    if (showContents) {
        MovingDialog(
            onDismissRequest = { showContents = false },
            title = { Text("Contents") },
            text = {
                androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 480.dp)) {
                    items(contents.size) { i ->
                        val h = contents[i]
                        androidx.compose.foundation.layout.Row(
                            Modifier.fillMaxWidth().clickable(enabled = h.page >= 0) {
                                showContents = false
                                scope.launch { list.scrollToItem(h.page) }
                            }.padding(start = (minOf(h.depth, 6) * 14).dp, top = 10.dp, bottom = 10.dp),
                        ) {
                            Text(h.title, modifier = Modifier.weight(1f), style = if (h.depth == 0) androidx.compose.material3.MaterialTheme.typography.bodyLarge else androidx.compose.material3.MaterialTheme.typography.bodyMedium)
                            if (h.page >= 0) Text("${h.page + 1}", color = app.strata.skin.LocalSkin.current.colors.textSecondary, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showContents = false }) { Text("Close") } },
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

/**
 * Takes the whole page, and sizes and places what follows in the chain at [box], given in fractions of
 * the page. Modifiers after this one (a click, say) cover only the box.
 */
private fun Modifier.placeAt(box: PageBox): Modifier = this.then(
    Modifier.layout { measurable, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val w = ((box.right - box.left) * width).toInt().coerceIn(1, width)
        val h = ((box.bottom - box.top) * height).toInt().coerceIn(1, height)
        val placeable = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(w, h))
        layout(width, height) { placeable.place((box.left * width).toInt(), (box.top * height).toInt()) }
    },
)

/** The bar shown while finding words in a PDF: the words, how the search goes, and stepping between finds. */
@Composable
private fun PdfFindBar(
    query: String,
    onQuery: (String) -> Unit,
    onSearch: () -> Unit,
    progress: String?,
    hits: List<PdfHit>?,
    hitIndex: Int,
    onStep: (Int) -> Unit,
    showList: Boolean,
    onShowList: (Boolean) -> Unit,
    onPick: (Int) -> Unit,
) {
    val colors = app.strata.skin.LocalSkin.current.colors
    // The bar opens ready to type in.
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    androidx.compose.material3.Surface(color = colors.card, contentColor = colors.text) {
        androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
            androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                OutlinedTextField(
                    value = query, onValueChange = onQuery, singleLine = true, placeholder = { Text("Words to find") },
                    keyboardOptions = KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { onSearch() }),
                    modifier = Modifier.weight(1f).focusRequester(focus),
                )
                TextButton(enabled = query.isNotBlank(), onClick = onSearch) { Text("Find") }
            }
            val all = hits
            androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(
                    when {
                        progress != null -> progress
                        all == null -> "Type and press Find"
                        all.isEmpty() -> "Not found. A scanned page has no words to find."
                        else -> "${hitIndex + 1} of ${all.size}${if (all.size >= 500) "+" else ""}  ·  page ${all[hitIndex].page + 1}"
                    },
                    style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    modifier = Modifier.weight(1f),
                )
                if (!all.isNullOrEmpty()) {
                    TextButton(onClick = { onShowList(!showList) }) { Text(if (showList) "Hide list" else "List") }
                    IconButton(onClick = { onStep(-1) }) { Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Previous") }
                    IconButton(onClick = { onStep(1) }) { Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Next") }
                }
            }
            if (showList && !all.isNullOrEmpty()) {
                androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 280.dp)) {
                    items(all.size) { i ->
                        androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth().clickable { onPick(i) }.padding(vertical = 8.dp)) {
                            Text("Page ${all[i].page + 1}", style = androidx.compose.material3.MaterialTheme.typography.labelMedium, color = colors.accent)
                            Text(all[i].snippet, style = androidx.compose.material3.MaterialTheme.typography.bodySmall, maxLines = 2)
                        }
                    }
                }
            }
        }
    }
}

/**
 * The PDF viewer with the folder's other PDFs a swipe away. Delete removes the one showing at once,
 * with no question, and shows the next; when none is left the viewer closes.
 */
@Composable
fun PdfFolderScreen(
    path: String,
    onBack: () -> Unit,
    onOpenElsewhere: (String) -> Unit,
    onDelete: ((String) -> Unit)? = null,
) {
    val all by produceState(listOf(path), path) {
        value = withContext(Dispatchers.IO) {
            val folder = Paths.parent(path)
            val found = try {
                if (folder == null) null else app.strata.ops.Operations.fs.list(folder)
            } catch (_: Exception) {
                null
            }
            found?.filter { !it.isDirectory && it.extension == "pdf" }
                ?.sortedWith { a, b -> app.strata.vfs.NaturalOrder.compare(a.name.lowercase(), b.name.lowercase()) }
                ?.map { it.path }
                ?.takeIf { path in it }
                ?: listOf(path)
        }
    }
    var gone by remember { mutableStateOf(emptySet<String>()) }
    var now by androidx.compose.runtime.saveable.rememberSaveable(path) { mutableStateOf(path) }
    val files = remember(all, gone) { all.filter { it !in gone } }
    val at = files.indexOf(now)
    androidx.compose.runtime.key(now) {
        PdfScreen(
            path = now,
            onBack = onBack,
            onOpenElsewhere = { onOpenElsewhere(now) },
            onDelete = onDelete?.let { delete ->
                {
                    val target = now
                    val next = files.getOrNull(at + 1) ?: files.getOrNull(at - 1)
                    gone = gone + target
                    delete(target)
                    if (next == null) onBack() else now = next
                }
            },
            onStep = { way -> files.getOrNull(at + way)?.let { now = it } },
            canStep = { way -> at >= 0 && (at + way) in files.indices },
            place = if (files.size > 1 && at >= 0) "${at + 1} of ${files.size}" else null,
        )
    }
}

/** What TalkBack says of a page: its number and its words, up to a length that Android passes on whole. */
internal fun spokenPage(number: Int, words: String): String {
    val text = words.replace(Regex("\\s+"), " ").trim()
    return if (text.isEmpty()) "Page $number" else "Page $number. " + if (text.length <= 8000) text else text.take(8000).substringBeforeLast(' ') + "…"
}

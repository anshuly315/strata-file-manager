package app.strata.tools

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.strata.skin.LocalSkin
import app.strata.vfs.Epub
import app.strata.vfs.Paths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File

/** Something a page asked for: its kind and its bytes. */
private class Served(val mime: String, val bytes: ByteArray)

private fun reply(served: Served?): WebResourceResponse {
    if (served == null) {
        return WebResourceResponse("text/plain", "utf-8", 404, "Not found", emptyMap(), ByteArrayInputStream(ByteArray(0)))
    }
    val text = served.mime.startsWith("text/") || served.mime.endsWith("+xml") || served.mime.endsWith("javascript")
    return WebResourceResponse(served.mime, if (text) "utf-8" else null, ByteArrayInputStream(served.bytes))
}

/**
 * Shows pages from one made-up address, [host], whose files come from [serve] rather than the
 * internet. Anything a page asks for from elsewhere gets nothing, unless [internet] says it may.
 */
private class LocalPages(
    private val host: String,
    private val internet: () -> Boolean,
    private val serve: (path: String) -> Served?,
    private val onLink: (Uri) -> Boolean,
    private val onShown: (WebView) -> Unit,
) : WebViewClient() {
    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
        val url = request.url
        if (url.host == host) return reply(runCatching { serve(url.path.orEmpty()) }.getOrNull())
        if (url.scheme == "data" || url.scheme == "blob" || url.scheme == "about") return null
        return if (internet()) null else reply(null)
    }

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = onLink(request.url)

    override fun onPageFinished(view: WebView, url: String?) = onShown(view)
}

private fun addressOf(host: String, path: String): String =
    Uri.Builder().scheme("https").authority(host).path("/" + path.removePrefix("/")).build().toString()

private fun mimeOf(name: String): String {
    val ending = name.substringAfterLast('.', "").lowercase()
    return when (ending) {
        "xhtml" -> "application/xhtml+xml"
        "html", "htm" -> "text/html"
        else -> Epub.mime(name).takeIf { it != "application/octet-stream" }
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(ending)
            ?: "application/octet-stream"
    }
}

private fun openOutside(context: Context, uri: Uri) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

@Composable
private fun MenuTick(label: String, on: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label) },
        trailingIcon = { if (on) Icon(Icons.Filled.Check, contentDescription = "On") },
        onClick = onClick,
    )
}

// ---------------------------------------------------------------- HTML

private const val PAGE_HOST = "page.strata.invalid"

/**
 * A web page kept as a file, shown as a page. Scripts and the internet start switched off: a page
 * from a download or a backup then can't run anything or fetch anything; pictures and styles saved
 * beside it still show. Both can be switched on from More.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun HtmlScreen(path: String, onBack: () -> Unit, onEditAsText: (String) -> Unit, onOpenElsewhere: () -> Unit) {
    val context = LocalContext.current
    var problem by remember(path) { mutableStateOf<String?>(null) }
    val local by produceState<File?>(null, path) {
        value = try {
            localCopy(context, path)
        } catch (e: Exception) {
            problem = e.message ?: "Couldn't open this page"
            null
        }
    }
    var scripts by remember(path) { mutableStateOf(false) }
    var internet by remember(path) { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var title by remember(path) { mutableStateOf("") }
    var canGoBack by remember { mutableStateOf(false) }
    val webView = remember { WebView(context) }
    DisposableEffect(Unit) { onDispose { webView.destroy() } }
    BackHandler(canGoBack) { webView.goBack() }

    val file = local
    LaunchedEffect(file, scripts, internet) {
        if (file == null) return@LaunchedEffect
        val folder = (file.parentFile ?: file).canonicalFile
        webView.settings.apply {
            javaScriptEnabled = scripts
            blockNetworkLoads = !internet
            allowFileAccess = false
            allowContentAccess = false
            builtInZoomControls = true
            displayZoomControls = false
            // Pages written for a computer screen are laid out at the phone's width, so their text stays readable.
            useWideViewPort = false
            layoutAlgorithm = android.webkit.WebSettings.LayoutAlgorithm.TEXT_AUTOSIZING
        }
        webView.webViewClient = LocalPages(
            host = PAGE_HOST,
            internet = { internet },
            serve = { asked ->
                // Only files beside the page, or below it: a page can't reach up and out of its folder.
                val wanted = File(folder, asked.removePrefix("/")).canonicalFile
                if (wanted.isFile && wanted.path.startsWith(folder.path + File.separator)) Served(mimeOf(wanted.name), wanted.readBytes()) else null
            },
            onLink = { uri ->
                if (uri.host == PAGE_HOST) {
                    false
                } else {
                    if (uri.scheme == "http" || uri.scheme == "https" || uri.scheme == "mailto") openOutside(context, uri)
                    true
                }
            },
            onShown = { view ->
                title = view.title.orEmpty().takeIf { it.isNotBlank() && PAGE_HOST !in it }.orEmpty()
                canGoBack = view.canGoBack()
            },
        )
        webView.loadUrl(addressOf(PAGE_HOST, file.name))
    }

    ViewerScaffold(
        title = title.ifEmpty { Paths.name(path) },
        subtitle = when {
            scripts && internet -> "Scripts and the internet are on"
            scripts -> "Scripts are on"
            internet -> "The internet is on"
            else -> "Scripts and the internet are off"
        },
        onBack = onBack,
        actions = {
            IconButton(onClick = { onEditAsText(path) }) { Icon(Icons.Outlined.Edit, contentDescription = "Edit as text") }
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "More") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                MenuTick("Allow scripts", scripts) { menu = false; scripts = !scripts }
                MenuTick("Allow the internet", internet) { menu = false; internet = !internet }
                DropdownMenuItem(text = { Text("Print") }, enabled = file != null, onClick = { menu = false; runCatching { Printing.page(context, webView, Paths.name(path)) }.onFailure { problem = it.message } })
                DropdownMenuItem(text = { Text("Open with…") }, onClick = { menu = false; onOpenElsewhere() })
            }
        },
    ) {
        when {
            problem != null -> ToolMessage(problem!!)
            file == null -> ToolMessage("Opening…")
            else -> AndroidView(factory = { webView }, modifier = Modifier.fillMaxSize())
        }
    }
}

// ---------------------------------------------------------------- EPUB

private const val BOOK_HOST = "book.strata.invalid"

/** The page colours a book can be read in. */
private enum class Paper(val label: String, val back: Color?, val ink: Color?) {
    SKIN("Same as the skin", null, null),
    WHITE("White", Color(0xFFFFFFFF), Color(0xFF1B1B1F)),
    SEPIA("Sepia", Color(0xFFF4ECD8), Color(0xFF4A3B28)),
    NIGHT("Night", Color(0xFF000000), Color(0xFFC9C9CF)),
}

private fun css(color: Color): String = "#%06X".format(color.toArgb() and 0xFFFFFF)

/** Names a browser only knows with the right heading; as numbers they always work. */
private val ENTITIES = mapOf(
    "nbsp" to 160, "mdash" to 8212, "ndash" to 8211, "hellip" to 8230, "lsquo" to 8216, "rsquo" to 8217,
    "ldquo" to 8220, "rdquo" to 8221, "copy" to 169, "reg" to 174, "trade" to 8482, "laquo" to 171, "raquo" to 187,
    "eacute" to 233, "egrave" to 232, "agrave" to 224, "ccedil" to 231, "uuml" to 252, "ouml" to 246, "auml" to 228,
    "deg" to 176, "middot" to 183, "bull" to 8226, "emsp" to 8195, "ensp" to 8194, "thinsp" to 8201, "shy" to 173,
    "times" to 215, "frac12" to 189, "sect" to 167, "para" to 182, "dagger" to 8224, "iexcl" to 161, "iquest" to 191,
)

/** A chapter with the reader's look put in: page colour, ink, margins, pictures that fit the screen. */
private fun dressed(html: ByteArray, back: Color, ink: Color, link: Color, strict: Boolean): ByteArray {
    var text = String(html, Charsets.UTF_8)
    if (strict) {
        text = Regex("&([a-zA-Z0-9]+);").replace(text) { m -> ENTITIES[m.groupValues[1]]?.let { "&#$it;" } ?: m.value }
    }
    val style = """<style type="text/css">
        html { background: ${css(back)} !important; }
        body { background: ${css(back)} !important; color: ${css(ink)} !important; line-height: 1.6 !important;
               margin: 0 auto !important; padding: 16px 6% 48px 6% !important; max-width: 42em; word-wrap: break-word; }
        body * { color: inherit !important; background-color: transparent !important; max-width: 100%; }
        a, a * { color: ${css(link)} !important; }
        img, svg, video { max-width: 100% !important; height: auto !important; }
        pre { white-space: pre-wrap; }
        </style>"""
    val meta = """<meta name="viewport" content="width=device-width, initial-scale=1"/>"""
    val closing = Regex("</head\\s*>", RegexOption.IGNORE_CASE).find(text)
    val empty = Regex("<head\\s*/>", RegexOption.IGNORE_CASE).find(text)
    val opening = Regex("<html\\b[^>]*>", RegexOption.IGNORE_CASE).find(text)
    text = when {
        closing != null -> text.substring(0, closing.range.first) + meta + style + text.substring(closing.range.first)
        empty != null -> text.replaceRange(empty.range, "<head>$meta$style</head>")
        opening != null -> text.substring(0, opening.range.last + 1) + "<head>$meta$style</head>" + text.substring(opening.range.last + 1)
        else -> "<html><head>$meta$style</head><body>$text</body></html>"
    }
    return text.toByteArray(Charsets.UTF_8)
}

private fun readerPrefs(context: Context) = context.getSharedPreferences("reader", Context.MODE_PRIVATE)

/**
 * Reads an EPUB book a chapter at a time: scroll down through a chapter, step to the next with the
 * buttons below or from the contents list. Text size and page colour are kept for all books; the
 * place reached is kept for each book. Nothing in a book can run or reach the internet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EpubScreen(path: String, onBack: () -> Unit, onOpenElsewhere: () -> Unit) {
    val context = LocalContext.current
    val colors = LocalSkin.current.colors
    val prefs = remember { readerPrefs(context) }
    var problem by remember(path) { mutableStateOf<String?>(null) }
    val book by produceState<Epub?>(null, path) {
        val opened = withContext(Dispatchers.IO) {
            try {
                Epub.open(localCopy(context, path, limit = 512L shl 20))
            } catch (e: Exception) {
                problem = e.message ?: "Couldn't open this book"
                null
            }
        }
        value = opened
        awaitDispose { runCatching { opened?.close() } }
    }
    var chapter by remember(path) { mutableIntStateOf(prefs.getInt("at:$path", 0)) }
    // How far down the chapter to open: the place left last time, then the top for each new chapter.
    var openAt by remember(path) { mutableStateOf(prefs.getFloat("down:$path", 0f)) }
    var anchor by remember(path) { mutableStateOf<String?>(null) }
    var zoom by remember { mutableIntStateOf(prefs.getInt("zoom", 100)) }
    var paper by remember { mutableStateOf(runCatching { Paper.valueOf(prefs.getString("paper", null) ?: "SKIN") }.getOrDefault(Paper.SKIN)) }
    var menu by remember { mutableStateOf(false) }
    var contents by remember { mutableStateOf(false) }
    val webView = remember { WebView(context) }
    val density = context.resources.displayMetrics.density

    fun howFarDown(): Float {
        val height = webView.contentHeight * density
        return if (height <= 0f) 0f else (webView.scrollY / height).coerceIn(0f, 1f)
    }
    fun remember() {
        prefs.edit().putInt("at:$path", chapter).putFloat("down:$path", howFarDown()).apply()
    }
    DisposableEffect(path) {
        onDispose {
            remember()
            webView.destroy()
        }
    }
    fun go(to: Int, fragment: String? = null) {
        val open = book ?: return
        if (to !in open.chapters.indices) return
        openAt = 0f
        anchor = fragment
        chapter = to
    }

    val open = book
    val back = paper.back ?: colors.background
    val ink = paper.ink ?: colors.text
    LaunchedEffect(open, chapter, back, ink) {
        if (open == null) return@LaunchedEffect
        chapter = chapter.coerceIn(0, open.chapters.lastIndex)
        val target = open.chapters[chapter].path
        webView.setBackgroundColor(back.toArgb())
        webView.settings.apply {
            javaScriptEnabled = false
            blockNetworkLoads = true
            allowFileAccess = false
            allowContentAccess = false
            textZoom = zoom
        }
        val start = openAt
        webView.webViewClient = LocalPages(
            host = BOOK_HOST,
            internet = { false },
            serve = { asked ->
                val inside = asked.removePrefix("/")
                val bytes = open.read(inside)
                when {
                    bytes == null -> null
                    open.chapterOf(inside) >= 0 -> {
                        val strict = inside.substringAfterLast('.', "").lowercase() == "xhtml"
                        Served(if (strict) "application/xhtml+xml" else "text/html", dressed(bytes, back, ink, colors.accent, strict))
                    }
                    else -> Served(Epub.mime(inside), bytes)
                }
            },
            onLink = { uri ->
                if (uri.host == BOOK_HOST) {
                    val to = open.chapterOf(uri.path.orEmpty())
                    // A link to another chapter moves the reader there; one within this chapter just jumps.
                    if (to >= 0 && to != chapter) {
                        go(to, uri.fragment)
                        true
                    } else {
                        false
                    }
                } else {
                    if (uri.scheme == "http" || uri.scheme == "https") openOutside(context, uri)
                    true
                }
            },
            onShown = { view ->
                if (start > 0f) view.postDelayed({ view.scrollTo(0, (start * view.contentHeight * density).toInt()) }, 200)
            },
        )
        val address = addressOf(BOOK_HOST, target) + (anchor?.let { "#$it" } ?: "")
        anchor = null
        webView.loadUrl(address)
        prefs.edit().putInt("at:$path", chapter).apply()
    }
    LaunchedEffect(zoom) {
        webView.settings.textZoom = zoom
        prefs.edit().putInt("zoom", zoom).apply()
    }

    ViewerScaffold(
        title = open?.title?.takeIf { it.isNotBlank() } ?: Paths.name(path),
        subtitle = open?.let { it.chapters.getOrNull(chapter)?.title },
        onBack = onBack,
        actions = {
            if (open != null) IconButton(onClick = { contents = true }) { Icon(Icons.AutoMirrored.Filled.List, contentDescription = "Contents") }
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "More") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Larger text") }, enabled = zoom < 250, onClick = { openAt = howFarDown(); zoom = (zoom + 15).coerceAtMost(250) })
                DropdownMenuItem(text = { Text("Smaller text") }, enabled = zoom > 55, onClick = { openAt = howFarDown(); zoom = (zoom - 15).coerceAtLeast(55) })
                HorizontalDivider()
                for (choice in Paper.entries) {
                    MenuTick(choice.label, paper == choice) {
                        menu = false
                        openAt = howFarDown()
                        paper = choice
                        prefs.edit().putString("paper", choice.name).apply()
                    }
                }
                HorizontalDivider()
                DropdownMenuItem(text = { Text("Open with…") }, onClick = { menu = false; onOpenElsewhere() })
            }
        },
        bottomBar = {
            if (open != null) {
                Row(
                    Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(enabled = chapter > 0, onClick = { go(chapter - 1) }) {
                        Icon(Icons.AutoMirrored.Filled.NavigateBefore, contentDescription = null)
                        Text("Previous")
                    }
                    Text(
                        "${chapter + 1} of ${open.chapters.size}",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.textSecondary,
                        modifier = Modifier.weight(1f).clickable { contents = true }.padding(vertical = 12.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                    TextButton(enabled = chapter < open.chapters.lastIndex, onClick = { go(chapter + 1) }) {
                        Text("Next")
                        Icon(Icons.AutoMirrored.Filled.NavigateNext, contentDescription = null)
                    }
                }
            }
        },
    ) {
        when {
            problem != null -> ToolMessage(problem!!)
            open == null -> ToolMessage("Opening the book…")
            else -> AndroidView(factory = { webView }, modifier = Modifier.fillMaxSize())
        }
    }

    if (contents && open != null) {
        ModalBottomSheet(onDismissRequest = { contents = false }) {
            val list = rememberLazyListState(initialFirstVisibleItemIndex = (chapter - 2).coerceAtLeast(0))
            Column(Modifier.fillMaxWidth()) {
                Text(
                    open.title.ifBlank { "Contents" },
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
                if (open.author.isNotBlank()) {
                    Text(open.author, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary, modifier = Modifier.padding(horizontal = 24.dp))
                }
                LazyColumn(state = list, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.Top) {
                    items(open.chapters.size) { i ->
                        Text(
                            open.chapters[i].title,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (i == chapter) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (i == chapter) colors.accent else colors.text,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth().clickable { contents = false; go(i) }.padding(horizontal = 24.dp, vertical = 14.dp),
                        )
                    }
                }
            }
        }
    }
}

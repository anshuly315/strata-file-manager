package app.strata.tools

import androidx.compose.ui.semantics.semantics
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.strata.ops.Operations
import app.strata.skin.LocalSkin
import app.strata.vfs.Markdown
import app.strata.vfs.MdBlock
import app.strata.vfs.MdSpan
import app.strata.vfs.Paths
import app.strata.vfs.TextFiles
import app.strata.vfs.TextTooLargeException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MD_BYTES = 4 * 1024 * 1024

private fun styled(spans: List<MdSpan>, accent: Color, codeBack: Color, onLink: (String) -> Unit): AnnotatedString = buildAnnotatedString {
    for (s in spans) {
        val target = s.link ?: s.image
        val style = SpanStyle(
            fontWeight = if (s.bold) FontWeight.Bold else null,
            fontStyle = if (s.italic) FontStyle.Italic else null,
            textDecoration = when {
                s.strike -> TextDecoration.LineThrough
                target != null -> TextDecoration.Underline
                else -> null
            },
            fontFamily = if (s.code) FontFamily.Monospace else null,
            background = if (s.code) codeBack else Color.Unspecified,
            color = if (target != null) accent else Color.Unspecified,
        )
        val text = if (s.image != null) "Picture: ${s.text.ifBlank { Paths.name(s.image!!) }}" else s.text
        if (target != null) withLink(LinkAnnotation.Clickable(target, TextLinkStyles(style)) { onLink(target) }) { append(text) }
        else withStyle(style) { append(text) }
    }
}

/** The words a heading can be reached by from a "#link": lower case, spaces as dashes. */
private fun anchorOf(spans: List<MdSpan>): String =
    spans.joinToString("") { it.text }.lowercase().filter { it.isLetterOrDigit() || it == ' ' || it == '-' || it == '_' }.trim().replace(' ', '-')

/** A picture next to the file, read small enough to be light on memory. Pictures on the web are not fetched. */
private fun loadPicture(path: String): ImageBitmap? = try {
    val fs = Operations.fs
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    fs.openInput(path).use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1600) sample *= 2
    fs.openInput(path).use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }?.asImageBitmap()
} catch (_: Throwable) {
    null
}

private fun isWeb(target: String) = target.startsWith("http://") || target.startsWith("https://") || target.startsWith("mailto:")

/**
 * Reads a Markdown file as a page: headings, lists, tables, code and pictures that sit beside the file.
 * Links to other Markdown files open here; web links go to the browser. "Edit" opens the text.
 */
@Composable
fun MarkdownScreen(path: String, onBack: () -> Unit, onEditAsText: (String) -> Unit, onOpenOther: (String) -> Unit) {
    val context = LocalContext.current
    val colors = LocalSkin.current.colors
    val scope = rememberCoroutineScope()
    // Files followed by links from the first one; Back steps through them.
    var trail by rememberSaveable(path) { mutableStateOf(listOf(path)) }
    val current = trail.last()
    var problem by remember(current) { mutableStateOf<String?>(null) }
    val blocks by produceState<List<MdBlock>?>(null, current) {
        value = null
        value = withContext(Dispatchers.IO) {
            try {
                Markdown.parse(Operations.fs.openInput(current).use { TextFiles.decode(TextFiles.readAll(it, MD_BYTES)).text })
            } catch (e: TextTooLargeException) {
                problem = "This file is larger than 4 MB. Open it as text of any size instead."
                null
            } catch (e: Throwable) {
                problem = e.message ?: "This file can't be read"
                null
            }
        }
    }
    val list = rememberLazyListState()
    BackHandler(enabled = trail.size > 1) { trail = trail.dropLast(1) }

    fun follow(target: String) {
        val folder = Paths.parent(current) ?: "/"
        when {
            isWeb(target) -> try {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) { }
            target.startsWith("#") -> {
                val at = blocks?.indexOfFirst { it is MdBlock.Heading && anchorOf(it.text) == target.drop(1).lowercase() } ?: -1
                if (at >= 0) scope.launch { list.animateScrollToItem(at) }
            }
            else -> {
                val file = Paths.normalize(if (target.startsWith("/")) target.substringBefore('#') else Paths.join(folder, Uri.decode(target.substringBefore('#'))))
                if (file.substringAfterLast('.', "").lowercase() in setOf("md", "markdown")) trail = trail + file else onOpenOther(file)
            }
        }
    }

    val b = blocks
    ViewerScaffold(
        title = Paths.name(current),
        subtitle = if (trail.size > 1) "From ${Paths.name(trail[trail.size - 2])}" else null,
        onBack = { if (trail.size > 1) trail = trail.dropLast(1) else onBack() },
        actions = { IconButton(onClick = { onEditAsText(current) }) { Icon(Icons.Filled.Edit, contentDescription = "Edit the text") } },
    ) {
        when {
            problem != null -> ToolMessage(problem!!)
            b == null -> ToolMessage("Opening…")
            b.isEmpty() -> ToolMessage("This file is empty.")
            else -> SelectionContainer {
                LazyColumn(state = list, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp)) {
                    items(b.size) { i ->
                        val codeBack = colors.card
                        fun text(spans: List<MdSpan>) = styled(spans, colors.accent, codeBack, ::follow)
                        when (val block = b[i]) {
                            is MdBlock.Heading -> Column(Modifier.padding(top = if (i == 0) 0.dp else 18.dp, bottom = 6.dp)) {
                                Text(
                                    text(block.text), fontWeight = FontWeight.SemiBold,
                                    style = when (block.level) {
                                        1 -> MaterialTheme.typography.headlineMedium
                                        2 -> MaterialTheme.typography.headlineSmall
                                        3 -> MaterialTheme.typography.titleLarge
                                        4 -> MaterialTheme.typography.titleMedium
                                        else -> MaterialTheme.typography.titleSmall
                                    },
                                )
                                if (block.level <= 2) HorizontalDivider(Modifier.padding(top = 6.dp), color = colors.line)
                            }
                            is MdBlock.Paragraph -> Text(text(block.text), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(vertical = 6.dp))
                            is MdBlock.Code -> Box(
                                Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(RoundedCornerShape(10.dp)).background(colors.card)
                                    .horizontalScroll(rememberScrollState()).padding(12.dp),
                            ) { Text(block.text, fontFamily = FontFamily.Monospace, fontSize = 13.sp, softWrap = false) }
                            is MdBlock.Quote -> Row(Modifier.padding(vertical = 4.dp).height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
                                repeat(block.depth) { Box(Modifier.padding(end = 10.dp).width(3.dp).fillMaxSize().background(colors.accent.copy(alpha = 0.6f))) }
                                Text(text(block.text), style = MaterialTheme.typography.bodyLarge, color = colors.textSecondary, modifier = Modifier.padding(vertical = 4.dp))
                            }
                            is MdBlock.Item -> Row(Modifier.semantics(mergeDescendants = true) { }.padding(start = (block.depth * 20).dp, top = 3.dp, bottom = 3.dp)) {
                                Text(block.marker, style = MaterialTheme.typography.bodyLarge, color = colors.textSecondary, modifier = Modifier.width(30.dp))
                                Text(text(block.text), style = MaterialTheme.typography.bodyLarge)
                            }
                            is MdBlock.Table -> {
                                val columns = maxOf(block.header.size, block.rows.maxOfOrNull { it.size } ?: 0)
                                val widths = List(columns) { c ->
                                    val longest = (listOf(block.header) + block.rows).maxOf { row -> row.getOrNull(c)?.sumOf { it.text.length } ?: 0 }
                                    (longest * 9 + 28).coerceIn(64, 280).dp
                                }
                                Column(Modifier.padding(vertical = 8.dp).horizontalScroll(rememberScrollState())) {
                                    Row(Modifier.background(colors.card)) {
                                        for (c in 0 until columns) Text(text(block.header.getOrNull(c).orEmpty()), fontWeight = FontWeight.SemiBold, modifier = Modifier.width(widths[c]).padding(8.dp))
                                    }
                                    for (row in block.rows) {
                                        Row { for (c in 0 until columns) Text(text(row.getOrNull(c).orEmpty()), modifier = Modifier.width(widths[c]).padding(8.dp)) }
                                        HorizontalDivider(color = colors.line.copy(alpha = 0.5f))
                                    }
                                }
                            }
                            is MdBlock.Image -> {
                                if (isWeb(block.source)) {
                                    // Not fetched without being asked: opening a file shouldn't tell a web server about it.
                                    Text(
                                        text(listOf(MdSpan(block.description.ifBlank { block.source }, image = block.source))),
                                        modifier = Modifier.padding(vertical = 6.dp),
                                    )
                                } else {
                                    val file = Paths.normalize(if (block.source.startsWith("/")) block.source else Paths.join(Paths.parent(current) ?: "/", Uri.decode(block.source)))
                                    val picture by produceState<ImageBitmap?>(null, file) { value = withContext(Dispatchers.IO) { loadPicture(file) } }
                                    val p = picture
                                    if (p != null) {
                                        Image(p, contentDescription = block.description, contentScale = ContentScale.FillWidth, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(RoundedCornerShape(10.dp)))
                                    } else {
                                        Text("Picture: ${block.description.ifBlank { block.source }}", color = colors.textSecondary, modifier = Modifier.padding(vertical = 6.dp))
                                    }
                                }
                            }
                            MdBlock.Rule -> HorizontalDivider(Modifier.padding(vertical = 14.dp), color = colors.line)
                        }
                    }
                }
            }
        }
    }
}

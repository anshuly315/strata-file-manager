package app.strata.tools

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.strata.browser.copyText
import app.strata.motion.MovingDialog
import app.strata.ops.Operations
import app.strata.skin.LocalSkin
import app.strata.vfs.DataFormatException
import app.strata.vfs.DataTree
import app.strata.vfs.Paths
import app.strata.vfs.TextFiles
import app.strata.vfs.TextTooLargeException
import app.strata.vfs.TreeNode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val TREE_BYTES = 8 * 1024 * 1024
/** "Open all" stops at this many nodes, so a huge file doesn't become a huge list in one go. */
private const val OPEN_ALL_LIMIT = 20_000
private const val FOUND_LIMIT = 500

private class TreeRow(val node: TreeNode, val depth: Int, val id: String, val where: String = "")

private fun rows(root: TreeNode, open: Set<String>): List<TreeRow> {
    val out = ArrayList<TreeRow>()
    fun walk(node: TreeNode, depth: Int, id: String) {
        out += TreeRow(node, depth, id)
        if (id in open) node.children.forEachIndexed { i, child -> walk(child, depth + 1, "$id/$i") }
    }
    walk(root, 0, "r")
    return out
}

private fun everyId(root: TreeNode, limit: Int): Set<String> {
    val out = HashSet<String>()
    fun walk(node: TreeNode, id: String) {
        if (node.children.isEmpty() || out.size >= limit) return
        out += id
        node.children.forEachIndexed { i, child -> walk(child, "$id/$i") }
    }
    walk(root, "r")
    return out
}

private fun find(root: TreeNode, query: String): List<TreeRow> {
    val out = ArrayList<TreeRow>()
    fun walk(node: TreeNode, id: String, where: String) {
        if (out.size >= FOUND_LIMIT) return
        if (node.name.contains(query, ignoreCase = true) || node.value?.contains(query, ignoreCase = true) == true) out += TreeRow(node, 0, id, where)
        val here = if (where.isEmpty()) node.name else "$where › ${node.name}"
        node.children.forEachIndexed { i, child -> walk(child, "$id/$i", here) }
    }
    walk(root, "r", "")
    return out
}

/**
 * A JSON or XML file as a tree that opens and closes branch by branch, with a search over names and values.
 * For reading; "Edit as text" opens the editor.
 */
@Composable
fun TreeScreen(path: String, onBack: () -> Unit, onEditAsText: () -> Unit) {
    val context = LocalContext.current
    val colors = LocalSkin.current.colors
    var problem by remember(path) { mutableStateOf<String?>(null) }
    val root by produceState<TreeNode?>(null, path) {
        value = withContext(Dispatchers.IO) {
            try {
                val read = Operations.fs.openInput(path).use { TextFiles.readAll(it, TREE_BYTES) }
                // Android's binary XML (a file from inside an APK) is decoded to ordinary XML first.
                val bytes = if (!app.strata.apk.Axml.isBinary(read)) read else {
                    app.strata.apk.Axml.parse(read)?.let { app.strata.apk.Axml.text(it).toByteArray() }
                        ?: throw DataFormatException("This is Android's binary XML, but it is damaged and can't be decoded.")
                }
                val text = TextFiles.decode(bytes).text
                val kind = when (Paths.name(path).substringAfterLast('.', "").lowercase()) {
                    "json", "geojson", "webmanifest", "ipynb" -> "json"
                    else -> DataTree.kindOf(text)
                }
                when (kind) {
                    "json" -> DataTree.json(text)
                    "xml" -> DataTree.xml(bytes)
                    else -> throw DataFormatException("This file is neither JSON nor XML.")
                }
            } catch (e: TextTooLargeException) {
                problem = "This file is larger than 8 MB, too large to show as a tree."
                null
            } catch (e: DataFormatException) {
                problem = "This file can't be read as a tree.\n\n${e.message}"
                null
            } catch (e: Throwable) {
                problem = e.message ?: "This file can't be read"
                null
            }
        }
    }
    // The top and its first level start open.
    var open by remember(root) { mutableStateOf(root?.let { r -> setOf("r") + r.children.indices.filter { r.children.size <= 20 }.map { "r/$it" } } ?: emptySet()) }
    var query by rememberSaveable(path) { mutableStateOf("") }
    var whole by remember { mutableStateOf<TreeNode?>(null) }
    val r = root
    val shown by produceState<List<TreeRow>>(emptyList(), r, open, query) {
        value = if (r == null) emptyList() else withContext(Dispatchers.Default) { if (query.isBlank()) rows(r, open) else find(r, query.trim()) }
    }

    ViewerScaffold(
        title = Paths.name(path),
        subtitle = r?.let { "${it.size + 1} items" + if (query.isNotBlank()) "  ·  ${shown.size}${if (shown.size >= FOUND_LIMIT) "+" else ""} found" else "" },
        onBack = onBack,
        actions = {
            if (r != null) {
                IconButton(onClick = { open = everyId(r, OPEN_ALL_LIMIT) }) { Icon(Icons.Filled.UnfoldMore, contentDescription = "Open all") }
                IconButton(onClick = { open = setOf("r") }) { Icon(Icons.Filled.UnfoldLess, contentDescription = "Close all") }
            }
            IconButton(onClick = onEditAsText) { Icon(Icons.Filled.Edit, contentDescription = "Edit as text") }
        },
    ) {
        when {
            problem != null -> Column(Modifier.fillMaxSize()) {
                ToolMessage(problem!!)
            }
            r == null -> ToolMessage("Opening…")
            else -> Column(Modifier.fillMaxSize()) {
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    placeholder = { Text("Search names and values") },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                )
                LazyColumn(Modifier.fillMaxSize()) {
                    items(shown.size, key = { shown[it].id }) { i ->
                        val row = shown[i]
                        val node = row.node
                        val branch = node.children.isNotEmpty()
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (query.isNotBlank() || !branch) whole = node
                                    else open = if (row.id in open) open - row.id else open + row.id
                                }
                                .heightIn(min = 44.dp)
                                // Deep levels stop stepping in, so there is always room for the text.
                                .padding(start = (8 + minOf(row.depth, 12) * 14).dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (branch && query.isBlank()) {
                                Icon(
                                    if (row.id in open) Icons.Filled.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = if (row.id in open) "Close" else "Open",
                                    tint = colors.textSecondary, modifier = Modifier.size(20.dp),
                                )
                            } else {
                                Spacer(Modifier.width(20.dp))
                            }
                            Column(Modifier.padding(start = 4.dp)) {
                                if (row.where.isNotEmpty()) {
                                    Text(row.where, style = MaterialTheme.typography.labelSmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.StartEllipsis)
                                }
                                Row {
                                    Text(
                                        if (node.kind == TreeNode.Kind.ATTRIBUTE) "@${node.name}" else node.name.ifEmpty { "top" },
                                        fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold,
                                        color = if (node.kind == TreeNode.Kind.ATTRIBUTE) colors.words(colors.kindCode) else colors.accent,
                                        style = MaterialTheme.typography.bodyMedium, maxLines = 1,
                                    )
                                    val value = when (node.kind) {
                                        TreeNode.Kind.OBJECT -> "{ ${node.children.size} }"
                                        TreeNode.Kind.ARRAY -> "[ ${node.children.size} ]"
                                        TreeNode.Kind.TEXT -> if (node.name == "text" || node.value == null) node.value.orEmpty() else "\"${node.value}\""
                                        else -> node.value ?: if (branch) "‹ ${node.children.size} ›" else ""
                                    }
                                    Text(
                                        "  $value", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium,
                                        color = when (node.kind) {
                                            TreeNode.Kind.NUMBER -> colors.words(colors.kindAudio)
                                            TreeNode.Kind.WORD -> colors.words(colors.kindVideo)
                                            TreeNode.Kind.OBJECT, TreeNode.Kind.ARRAY -> colors.textSecondary
                                            else -> colors.text
                                        },
                                        maxLines = 3, overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    whole?.let { node ->
        val text = node.value ?: "${node.children.size} inside"
        MovingDialog(
            onDismissRequest = { whole = null },
            title = { Text(node.name.ifEmpty { "Value" }) },
            text = { SelectionContainer { Text(text.take(20_000), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium) } },
            confirmButton = { TextButton(onClick = { copyText(context, node.name, text); whole = null }) { Text("Copy") } },
            dismissButton = { TextButton(onClick = { whole = null }) { Text("Close") } },
        )
    }
}

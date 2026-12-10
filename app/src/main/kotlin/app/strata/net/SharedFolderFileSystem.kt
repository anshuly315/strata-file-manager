package app.strata.net

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.webkit.MimeTypeMap
import app.strata.vfs.FileEntry
import app.strata.vfs.FileSystemException
import app.strata.vfs.Paths
import java.io.FileNotFoundException
import java.io.InputStream
import java.io.OutputStream

/**
 * A folder another app shares with Android through its documents provider: a cloud app such as OneDrive or
 * Nextcloud, a USB drive, an SD card. It was picked in Android's folder chooser and Strata keeps the right to
 * it. Documents there have ids, not paths, so each path is found by walking its folders from the top by name;
 * ids already found are remembered.
 */
class SharedFolderFileSystem(context: Context, config: NetConfig) : RemoteFileSystem(config) {
    private val resolver: ContentResolver = context.applicationContext.contentResolver
    private val tree: Uri = Uri.parse(config.host)
    private val rootId: String = DocumentsContract.getTreeDocumentId(tree)

    /** Document ids by path inside this folder. */
    private val ids = HashMap<String, String>().apply { put("/", rootId) }

    private fun docUri(id: String): Uri = DocumentsContract.buildDocumentUriUsingTree(tree, id)

    private fun remembered(path: String): String? = synchronized(ids) { ids[path] }

    private fun remember(path: String, id: String) {
        synchronized(ids) { ids[path] = id }
    }

    /** Forgets [path] and everything under it, after a rename, move or delete. */
    private fun forget(path: String) {
        synchronized(ids) { ids.keys.removeAll { it != "/" && Paths.isInside(it, path) } }
    }

    private class Row(val id: String, val name: String, val mime: String, val size: Long, val time: Long)

    private fun rows(parentId: String): List<Row> {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId)
        val cursor = resolver.query(uri, COLUMNS, null, null, null) ?: throw FileSystemException("${config.name} didn't answer")
        return cursor.use { c -> buildList { while (c.moveToNext()) add(row(c)) } }
    }

    private fun row(c: Cursor) = Row(
        id = c.getString(0),
        name = c.getString(1) ?: "",
        mime = c.getString(2) ?: "",
        size = if (c.isNull(3)) 0 else c.getLong(3),
        time = if (c.isNull(4)) 0 else c.getLong(4),
    )

    private fun entry(path: String, r: Row) = FileEntry(
        path = path,
        name = r.name,
        isDirectory = r.mime == Document.MIME_TYPE_DIR,
        size = if (r.mime == Document.MIME_TYPE_DIR) 0 else r.size,
        lastModified = r.time,
        // A drive or folder added on purpose shows everything in it, names starting with a dot too.
        isHidden = false,
    )

    /** The document id at [path], or null if nothing is there. */
    private fun find(path: String): String? {
        val p = Paths.normalize(path)
        remembered(p)?.let { return it }
        val parent = Paths.parent(p) ?: return null
        val parentId = find(parent) ?: return null
        val name = Paths.name(p)
        val match = rows(parentId).firstOrNull { it.name == name } ?: return null
        remember(p, match.id)
        return match.id
    }

    private fun need(path: String): String = find(path) ?: throw FileSystemException("${Paths.name(path)} isn't there any more")

    private fun statRaw(path: String): FileEntry? {
        val p = Paths.normalize(path)
        if (p == "/") return rootEntry()
        fun look(): FileEntry? {
            val id = find(p) ?: return null
            val cursor = resolver.query(docUri(id), COLUMNS, null, null, null) ?: return null
            return cursor.use { c -> if (c.moveToFirst()) entry(p, row(c)) else null }
        }
        // A remembered id can be out of date when the other app changed things; look it up afresh once.
        return try {
            look() ?: run { forget(p); look() }
        } catch (e: FileNotFoundException) {
            forget(p)
            look()
        }
    }

    override suspend fun list(path: String): List<FileEntry> = io {
        val p = Paths.normalize(path)
        rows(need(p)).map { r ->
            val child = Paths.join(p, r.name)
            remember(child, r.id)
            entry(child, r)
        }
    }

    override suspend fun stat(path: String): FileEntry? = io { statRaw(path) }

    private fun create(parent: String, name: String, mime: String): FileEntry {
        checkName(name)
        val p = Paths.normalize(parent)
        if (find(Paths.join(p, name)) != null) throw FileSystemException("$name already exists")
        val made = DocumentsContract.createDocument(resolver, docUri(need(p)), mime, name)
            ?: throw FileSystemException("${config.name} didn't make $name")
        // The other app may change the name, such as adding an ending; use the one it chose.
        val id = DocumentsContract.getDocumentId(made)
        val cursor = resolver.query(made, COLUMNS, null, null, null)
        val r = cursor?.use { c -> if (c.moveToFirst()) row(c) else null } ?: Row(id, name, mime, 0, System.currentTimeMillis())
        val path = Paths.join(p, r.name)
        remember(path, id)
        return entry(path, r)
    }

    override suspend fun createDirectory(parent: String, name: String): FileEntry = io { create(parent, name, Document.MIME_TYPE_DIR) }

    override suspend fun createFile(parent: String, name: String): FileEntry = io { create(parent, name, mimeOf(name)) }

    override suspend fun rename(path: String, newName: String): FileEntry = io {
        checkName(newName)
        val p = Paths.normalize(path)
        if (p == "/") throw FileSystemException("Rename it on the Network screen")
        val renamed = DocumentsContract.renameDocument(resolver, docUri(need(p)), newName)
            ?: throw FileSystemException("${config.name} didn't rename it")
        forget(p)
        val target = Paths.join(Paths.parent(p) ?: "/", newName)
        remember(target, DocumentsContract.getDocumentId(renamed))
        statRaw(target) ?: throw FileSystemException("${config.name} didn't rename it")
    }

    override suspend fun moveFast(source: String, targetPath: String): Boolean = io {
        val from = Paths.normalize(source)
        val to = Paths.normalize(targetPath)
        val fromParent = Paths.parent(from) ?: return@io false
        val toParent = Paths.parent(to) ?: return@io false
        // A move keeps the name; a different name needs a copy.
        if (Paths.name(from) != Paths.name(to) || find(to) != null) return@io false
        try {
            val moved = DocumentsContract.moveDocument(resolver, docUri(need(from)), docUri(need(fromParent)), docUri(need(toParent)))
                ?: return@io false
            forget(from)
            remember(to, DocumentsContract.getDocumentId(moved))
            true
        } catch (e: UnsupportedOperationException) {
            false
        } catch (e: IllegalArgumentException) {
            false
        }
    }

    override suspend fun delete(path: String): Unit = io {
        val p = Paths.normalize(path)
        if (p == "/") throw FileSystemException("Remove it on the Network screen")
        if (!DocumentsContract.deleteDocument(resolver, docUri(need(p)))) throw FileSystemException("${config.name} didn't delete ${Paths.name(p)}")
        forget(p)
    }

    override fun openInput(path: String): InputStream = guarded {
        resolver.openInputStream(docUri(need(path))) ?: throw FileSystemException("${config.name} didn't open ${Paths.name(path)}")
    }

    override fun openOutput(path: String): OutputStream = guarded {
        val p = Paths.normalize(path)
        val id = find(p) ?: create(Paths.parent(p) ?: "/", Paths.name(p), mimeOf(Paths.name(p))).let { need(it.path) }
        val uri = docUri(id)
        // "wt" empties the file first; not every app knows it, and plain "w" does the same for most.
        runCatching { resolver.openOutputStream(uri, "wt") }.getOrNull()
            ?: resolver.openOutputStream(uri, "w")
            ?: throw FileSystemException("${config.name} didn't let Strata write ${Paths.name(p)}")
    }

    override fun close() {
        synchronized(ids) {
            ids.clear()
            ids["/"] = rootId
        }
    }

    override fun explain(e: Exception): String = when (e) {
        is SecurityException -> "Strata can no longer open ${config.name}. Remove it and add it again on the Network screen."
        is FileNotFoundException -> e.message?.let { "Not found: $it" } ?: "That isn't there any more"
        else -> e.message?.takeIf { it.isNotBlank() } ?: "${config.name} couldn't do that"
    }

    companion object {
        private val COLUMNS = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE,
            Document.COLUMN_LAST_MODIFIED,
        )

        private fun mimeOf(name: String): String =
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()) ?: "application/octet-stream"

        /**
         * Keeps the right to a folder picked in Android's chooser and makes a connection for it, named after the
         * folder. [taken] are names already used, so the new one doesn't clash.
         */
        fun connect(context: Context, tree: Uri, taken: Set<String>): NetConfig {
            val resolver = context.contentResolver
            resolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            val top = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            val folder = runCatching {
                resolver.query(top, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
            }.getOrNull()
            val pm = context.packageManager
            val app = runCatching { tree.authority?.let { pm.resolveContentProvider(it, 0)?.loadLabel(pm)?.toString() } }.getOrNull()
            val base = (folder ?: app ?: "Shared folder").replace('/', ' ').trim().ifEmpty { "Shared folder" }
            var name = base
            var n = 2
            while (name in taken) name = "$base (${n++})"
            return NetConfig(
                id = java.util.UUID.randomUUID().toString(),
                name = name,
                kind = NetKind.DOCUMENTS,
                host = tree.toString(),
                label = listOfNotNull(app, folder?.takeIf { it != name }).joinToString(" · ").ifEmpty { "A folder from another app" },
            )
        }

        /** A saved connection that already reaches the top of the drive with Android's id [uuid], if any. */
        fun forDrive(connections: List<NetConfig>, uuid: String): NetConfig? = connections.firstOrNull { c ->
            c.kind == NetKind.DOCUMENTS && runCatching {
                val tree = Uri.parse(c.host)
                tree.authority == "com.android.externalstorage.documents" && DocumentsContract.getTreeDocumentId(tree) == "$uuid:"
            }.getOrDefault(false)
        }

        /** Gives back the right to a removed connection's folder. */
        fun disconnect(context: Context, config: NetConfig) {
            if (config.kind != NetKind.DOCUMENTS) return
            runCatching {
                context.contentResolver.releasePersistableUriPermission(
                    Uri.parse(config.host),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
        }
    }
}

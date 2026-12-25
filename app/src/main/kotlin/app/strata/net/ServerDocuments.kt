package app.strata.net

import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import android.webkit.MimeTypeMap
import app.strata.R
import app.strata.ops.Operations
import app.strata.vfs.FileEntry
import app.strata.vfs.FileSystemException
import app.strata.vfs.Paths
import app.strata.vfs.putFile
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.FileNotFoundException

/**
 * Shows the saved servers and clouds in Android's own file picker, so any app can open from them and save to them.
 * Off until switched on in Settings. An app only ever gets the files the person picks there.
 */
class ServerDocuments : DocumentsProvider() {
    override fun onCreate(): Boolean = true

    private fun ready(): Context {
        val c = context ?: throw FileNotFoundException()
        if (!isOn(c)) throw FileNotFoundException("Turned off in Strata's settings")
        Net.init(c)
        return c
    }

    /** Runs [block] and turns whatever goes wrong into something the picker can show. */
    private fun <T> ask(block: suspend () -> T): T = try {
        runBlocking { block() }
    } catch (e: FileNotFoundException) {
        throw e
    } catch (e: Exception) {
        throw FileNotFoundException(e.message ?: "The server didn't answer")
    }

    /** Only places on saved servers; never the phone's own files, whatever id is asked for. */
    private fun path(id: String): String = Paths.normalize(id).also { if (!Net.isRemote(it) || it == Net.ROOT || Unlocked.has(it)) throw FileNotFoundException(id) }

    override fun queryRoots(projection: Array<out String>?): Cursor {
        val out = MatrixCursor(projection ?: ROOTS)
        val c = context ?: return out
        if (!isOn(c)) return out
        Net.init(c)
        // An encrypted folder is unlocked for Strata alone, never for other apps.
        for (config in Net.store.connections.filter { it.kind != NetKind.LOCKED }) out.newRow().apply {
            add(Root.COLUMN_ROOT_ID, config.id)
            add(Root.COLUMN_DOCUMENT_ID, Net.folderOf(config))
            add(Root.COLUMN_TITLE, config.name)
            add(Root.COLUMN_SUMMARY, "Strata")
            add(Root.COLUMN_FLAGS, Root.FLAG_SUPPORTS_CREATE or Root.FLAG_SUPPORTS_IS_CHILD)
            add(Root.COLUMN_ICON, R.mipmap.ic_launcher)
        }
        return out
    }

    override fun queryDocument(id: String, projection: Array<out String>?): Cursor {
        ready()
        val p = path(id)
        val out = MatrixCursor(projection ?: DOCUMENTS)
        // The top of a server is a folder even before it has been reached.
        val top = Paths.parent(p) == Net.ROOT
        out.add(if (top) FileEntry(p, Paths.name(p), true, 0, 0) else ask { Operations.fs.stat(p) } ?: throw FileNotFoundException(id))
        return out
    }

    override fun queryChildDocuments(parent: String, projection: Array<out String>?, order: String?): Cursor {
        ready()
        val out = MatrixCursor(projection ?: DOCUMENTS)
        ask { Operations.fs.list(path(parent)) }.filter { !it.name.startsWith(".") }.forEach { out.add(it) }
        return out
    }

    override fun isChildDocument(parent: String, id: String): Boolean = Paths.isInside(id, parent)

    private fun MatrixCursor.add(e: FileEntry) {
        newRow().apply {
            add(Document.COLUMN_DOCUMENT_ID, e.path)
            add(Document.COLUMN_DISPLAY_NAME, e.name)
            add(Document.COLUMN_MIME_TYPE, if (e.isDirectory) Document.MIME_TYPE_DIR else type(e.name))
            add(Document.COLUMN_FLAGS, if (e.isDirectory) Document.FLAG_DIR_SUPPORTS_CREATE else Document.FLAG_SUPPORTS_WRITE)
            if (!e.isDirectory) add(Document.COLUMN_SIZE, e.size)
            if (e.lastModified > 0) add(Document.COLUMN_LAST_MODIFIED, e.lastModified)
        }
    }

    private fun type(name: String) = MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()) ?: "application/octet-stream"

    override fun createDocument(parent: String, mime: String, name: String): String {
        ready()
        val folder = path(parent)
        val clean = name.replace('/', '_').ifBlank { "Untitled" }
        val folderWanted = mime == Document.MIME_TYPE_DIR
        return ask {
            var free = clean
            var n = 2
            while (Operations.fs.stat(Paths.join(folder, free)) != null) free = Paths.numbered(clean, n++, folderWanted)
            (if (folderWanted) Operations.fs.createDirectory(folder, free) else Operations.fs.createFile(folder, free)).path
        }
    }

    /** Apps jump about in files, which servers can't always do, so the file is fetched first; what is written goes back once the app is done. */
    override fun openDocument(id: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor {
        val c = ready()
        val p = path(id)
        val dir = File(File(c.cacheDir, app.strata.tools.PEEK_DIR), "p" + System.nanoTime().toString(36)).apply { mkdirs() }
        val copy = File(dir, "file")
        val writes = 'w' in mode
        if (writes && 't' in mode || mode == "w") copy.createNewFile() else ask {
            Operations.fs.openInput(p).use { input ->
                copy.outputStream().use { out ->
                    val buffer = ByteArray(128 * 1024)
                    while (true) {
                        if (signal?.isCanceled == true) throw FileNotFoundException("Cancelled")
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                    }
                }
            }
        }
        if (!writes) return ParcelFileDescriptor.open(copy, ParcelFileDescriptor.MODE_READ_ONLY).also { dir.deleteRecursively() }
        return ParcelFileDescriptor.open(copy, ParcelFileDescriptor.parseMode(mode), uploads) { broke ->
            if (broke != null) { dir.deleteRecursively(); return@open }
            Operations.enqueue(c, "Saving ${Paths.name(p)}", touches = listOf(p)) {
                try {
                    Operations.fs.putFile(p) { out, _ -> copy.inputStream().use { it.copyTo(out, 128 * 1024) } }
                    "Saved ${Paths.name(p)}"
                } catch (e: Exception) {
                    // The other app thinks it has saved, so what it wrote exists only here. It is kept where it can be found.
                    val kept = keep(copy, Paths.name(p))
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    throw FileSystemException("${Paths.name(p)} couldn't be saved on the server: ${e.message ?: "it didn't answer"}." + if (kept != null) " What was written is in ${kept.parentFile?.name} as ${kept.name}." else "")
                } finally {
                    dir.deleteRecursively()
                }
            }
        }
    }

    /** Puts what couldn't be sent to a server into Download, under a free name. Null when even that fails. */
    private fun keep(copy: File, name: String): File? = runCatching {
        val folder = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS).apply { mkdirs() }
        var to = File(folder, name)
        var n = 2
        while (to.exists()) to = File(folder, Paths.numbered(name, n++, false))
        copy.copyTo(to)
    }.getOrNull()

    companion object {
        private val ROOTS = arrayOf(Root.COLUMN_ROOT_ID, Root.COLUMN_DOCUMENT_ID, Root.COLUMN_TITLE, Root.COLUMN_SUMMARY, Root.COLUMN_FLAGS, Root.COLUMN_ICON)
        private val DOCUMENTS = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_FLAGS, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED)
        private val uploads by lazy { Handler(HandlerThread("server-documents").apply { start() }.looper) }

        private fun prefs(context: Context) = context.getSharedPreferences("share", Context.MODE_PRIVATE)
        fun isOn(context: Context): Boolean = prefs(context).getBoolean("inPicker", false)

        fun set(context: Context, on: Boolean) {
            prefs(context).edit().putBoolean("inPicker", on).apply()
            changed(context)
        }

        /** Tells Android's picker to read the list of servers again. */
        fun changed(context: Context) {
            context.contentResolver.notifyChange(DocumentsContract.buildRootsUri("${context.packageName}.servers"), null)
        }
    }
}

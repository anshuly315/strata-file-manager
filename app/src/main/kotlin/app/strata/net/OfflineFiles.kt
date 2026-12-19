package app.strata.net

import android.content.Context
import androidx.compose.runtime.mutableStateMapOf
import app.strata.ops.Operations
import app.strata.vfs.FileEntry
import app.strata.vfs.Paths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/**
 * Cloud and server files kept on this phone, so they open at once and without a connection. Each copy
 * lives in the app's own storage under offline/, named by the file's path; an index remembers the size
 * and date the server had when it was fetched, so a newer one there is noticed and fetched again.
 */
object OfflineFiles {
    /** One kept file: where it is on the server, and what the server said about it when it was fetched. */
    data class Kept(val path: String, val name: String, val size: Long, val modified: Long, val fetched: Long)

    /** Every kept file by its path on the server. Compose reads it, so marks and lists follow changes. */
    val kept = mutableStateMapOf<String, Kept>()

    private var loaded = false

    private fun dir(context: Context) = File(context.filesDir, "offline").apply { mkdirs() }
    private fun index(context: Context) = File(dir(context), "index.json")

    /** Where the copy of [path] is kept, whether or not it is there yet. */
    fun copyOf(context: Context, path: String): File {
        val id = java.security.MessageDigest.getInstance("SHA-1").digest(path.toByteArray()).joinToString("") { "%02x".format(it) }
        return File(File(dir(context), id), Paths.name(path))
    }

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val file = index(context)
        if (!file.isFile) return
        runCatching {
            val root = JSONObject(file.readText())
            for (path in root.keys()) {
                val o = root.getJSONObject(path)
                kept[path] = Kept(path, o.getString("name"), o.getLong("size"), o.getLong("modified"), o.getLong("fetched"))
            }
        }
    }

    private fun save(context: Context) {
        val root = JSONObject()
        for ((path, k) in kept) {
            root.put(path, JSONObject().put("name", k.name).put("size", k.size).put("modified", k.modified).put("fetched", k.fetched))
        }
        val file = index(context)
        val temp = File(file.parentFile, "index.json.new")
        temp.writeText(root.toString())
        temp.renameTo(file)
    }

    fun isKept(path: String): Boolean = path in kept

    /** The copy of [path] when it is kept and present. */
    fun localFor(context: Context, path: String): File? =
        if (path in kept) copyOf(context, path).takeIf { it.isFile } else null

    /** Fetches [entry] and keeps it. Written beside the old copy first, so a failed fetch keeps the old one. */
    suspend fun keep(context: Context, entry: FileEntry) = withContext(Dispatchers.IO) {
        load(context)
        val target = copyOf(context, entry.path)
        target.parentFile?.mkdirs()
        val part = File(target.parentFile, target.name + ".part")
        try {
            Operations.fs.openInput(entry.path).use { input -> part.outputStream().use { input.copyTo(it) } }
            if (target.exists()) target.delete()
            if (!part.renameTo(target)) throw java.io.IOException("Couldn't keep ${entry.name} on the phone")
        } finally {
            part.delete()
        }
        kept[entry.path] = Kept(entry.path, entry.name, entry.size, entry.lastModified, System.currentTimeMillis())
        save(context)
    }

    fun forget(context: Context, path: String) {
        load(context)
        copyOf(context, path).parentFile?.deleteRecursively()
        kept.remove(path)
        save(context)
    }

    fun forgetAll(context: Context) {
        dir(context).deleteRecursively()
        kept.clear()
        save(context)
    }

    /** Space the kept copies take. */
    fun bytes(context: Context): Long = kept.keys.sumOf { copyOf(context, it).length() }

    /**
     * Checks one kept file against the server and fetches it again when it changed there. Returns true
     * when a newer copy came down. Quietly does nothing when the server can't be reached.
     */
    suspend fun refresh(context: Context, path: String): Boolean {
        val old = kept[path] ?: return false
        val now = runCatching { Operations.fs.stat(path) }.getOrNull() ?: return false
        if (now.isDirectory) return false
        if (now.size == old.size && now.lastModified == old.modified && copyOf(context, path).isFile) return false
        return runCatching { keep(context, now) }.isSuccess
    }

    /** Checks every kept file. Returns how many were fetched again. */
    suspend fun refreshAll(context: Context): Int = kept.keys.toList().count { refresh(context, it) }
}

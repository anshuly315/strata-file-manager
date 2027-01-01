package app.strata.skin

import android.content.Context
import java.io.File
import java.io.InputStream

/**
 * The pictures of the built-in icon packs. Some packs come only with builds made on the owner's computer and are left
 * out of the updates anyone can download, so Strata keeps its own copy of those: updating doesn't take them away.
 */
object PackPictures {
    private fun kept(context: Context) = File(context.filesDir, "keptpacks")
    /** Packs taken out of Strata for good: Dracula's pink and its purple one. */
    private val removed = listOf("mit-72ef7c5c53da", "mit-78f9b1f4f941")
    private fun own(pack: String) = pack == "windows" || pack.startsWith("mit-")

    fun open(context: Context, name: String): InputStream =
        runCatching { context.assets.open("iconpacks/$name") }.getOrNull() ?: File(kept(context), name).inputStream()

    fun has(context: Context, pack: String): Boolean =
        runCatching { context.assets.list("iconpacks/$pack")?.isNotEmpty() == true }.getOrDefault(false) || File(kept(context), pack).isDirectory

    /** Takes the kept copies of the packs that are gone for good out of [kept]; the others stay. */
    internal fun dropRemoved(kept: File) = removed.forEach { File(kept, it).deleteRecursively() }

    /** Copies this build's own packs, once for each installed build. */
    fun keep(context: Context) {
        val prefs = context.getSharedPreferences("keptpacks", Context.MODE_PRIVATE)
        val installed = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        if (prefs.getLong("from", 0) == installed) return
        dropRemoved(kept(context))
        for (pack in context.assets.list("iconpacks").orEmpty().filter(::own)) {
            val names = context.assets.list("iconpacks/$pack").orEmpty()
            if (names.isEmpty()) continue
            val next = File(kept(context), ".$pack").apply { deleteRecursively(); mkdirs() }
            for (name in names) context.assets.open("iconpacks/$pack/$name").use { from -> File(next, name).outputStream().use { from.copyTo(it) } }
            // Whole or not at all.
            val place = File(kept(context), pack)
            place.deleteRecursively()
            if (!next.renameTo(place)) return
        }
        prefs.edit().putLong("from", installed).apply()
    }
}

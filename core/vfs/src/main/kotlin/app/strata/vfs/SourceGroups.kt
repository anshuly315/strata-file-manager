package app.strata.vfs

import java.io.File

/** One shelf of an app's folder: voice notes, stickers, images… */
enum class SourceGroup(val label: String) {
    IMAGES("Images"),
    VIDEOS("Videos"),
    AUDIO("Audio"),
    VOICE("Voice notes"),
    DOCUMENTS("Documents"),
    STATUS("Status"),
    STICKERS("Stickers"),
    GIFS("GIFs"),
    WALLPAPERS("Wallpapers"),
    PROFILE("Profile photos"),
    ARCHIVES("Archives"),
    APPS("APK files"),
    OTHER("Other files"),
}

/** The files of one shelf, newest first. */
class SourceShelf(val group: SourceGroup, val files: List<FileEntry>) {
    val bytes: Long = files.sumOf { it.size }
}

/**
 * Sorts what a chat or social app keeps (WhatsApp, Telegram and the like) onto shelves. The app's own
 * folder names come first, since they say what a file is for (a voice note is audio, a sticker an
 * image); anything else goes by its type. Housekeeping files (.nomedia, databases, thumbnails) are left out.
 */
object SourceGroups {
    /** Folder names, lower case, and the shelf they mean. Checked against every folder on the way down. */
    private val BY_FOLDER = listOf(
        "voice" to SourceGroup.VOICE,
        "ptt" to SourceGroup.VOICE,
        ".statuses" to SourceGroup.STATUS,
        "status" to SourceGroup.STATUS,
        "sticker" to SourceGroup.STICKERS,
        "animated gif" to SourceGroup.GIFS,
        "gif" to SourceGroup.GIFS,
        "wallpaper" to SourceGroup.WALLPAPERS,
        "profile photo" to SourceGroup.PROFILE,
    )
    private val SKIP_FOLDERS = setOf("databases", "backups", ".thumbs", ".thumbnails", "cache", ".trash", ".shared", ".links")

    fun groupOf(relativeFolder: String, entry: FileEntry): SourceGroup? {
        if (entry.name.equals(".nomedia", true)) return null
        val folders = relativeFolder.lowercase().split('/').filter { it.isNotEmpty() }
        for (folder in folders) {
            BY_FOLDER.firstOrNull { (word, _) -> word in folder }?.let { (_, group) ->
                // A sticker or wallpaper must still be a picture; a stray file there goes by its type.
                if (group != SourceGroup.VOICE || entry.extension in FileTypes.audio) return group
            }
        }
        val ext = entry.extension
        return when {
            ext in FileTypes.images -> if (ext == "gif") SourceGroup.GIFS else SourceGroup.IMAGES
            ext in FileTypes.videos -> SourceGroup.VIDEOS
            ext in FileTypes.audio -> if (ext == "opus") SourceGroup.VOICE else SourceGroup.AUDIO
            ext in FileTypes.documents -> SourceGroup.DOCUMENTS
            ext in FileTypes.archives -> SourceGroup.ARCHIVES
            ext in FileTypes.apps -> SourceGroup.APPS
            else -> SourceGroup.OTHER
        }
    }

    /** Walks [root] (to a sensible depth and count) and sorts what it finds onto shelves. */
    fun scan(root: File, maxFiles: Int = 50_000): List<SourceShelf> {
        val found = HashMap<SourceGroup, MutableList<FileEntry>>()
        var seen = 0
        fun walk(dir: File, relative: String, depth: Int) {
            if (depth > 8 || seen >= maxFiles) return
            for (f in dir.listFiles().orEmpty()) {
                if (seen >= maxFiles) return
                if (f.isDirectory) {
                    if (f.name.lowercase() !in SKIP_FOLDERS) walk(f, if (relative.isEmpty()) f.name else "$relative/${f.name}", depth + 1)
                    continue
                }
                val entry = FileEntry(path = f.path, name = f.name, isDirectory = false, size = f.length(), lastModified = f.lastModified())
                val group = groupOf(relative, entry) ?: continue
                found.getOrPut(group) { ArrayList() } += entry
                seen++
            }
        }
        walk(root, "", 0)
        return SourceGroup.entries.mapNotNull { g -> found[g]?.let { SourceShelf(g, it.sortedByDescending { e -> e.lastModified }) } }
    }
}

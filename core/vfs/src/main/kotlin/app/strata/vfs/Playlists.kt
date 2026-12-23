package app.strata.vfs

import java.net.URLDecoder

/** Playlists as the plain .m3u8 files every music player reads: one song's place on each line. */
object Playlists {
    val types = setOf("m3u", "m3u8")

    /** The songs listed in [text], as full paths; [folder] is where the playlist itself is. Addresses on the internet are left out. */
    fun read(text: String, folder: String): List<String> = text.removePrefix("\uFEFF").lineSequence().map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("#") }
        .mapNotNull { line ->
            when {
                line.startsWith("file://", ignoreCase = true) -> runCatching { URLDecoder.decode(line.substring(7).replace("+", "%2B"), "UTF-8") }.getOrNull()
                "://" in line -> null
                // Lists made on Windows write folders the other way round.
                else -> line.replace('\\', '/').let { if (it.startsWith("/")) it else Paths.join(folder, it) }
            }
        }.map(Paths::normalize).filter { it.startsWith("/") }.toList()

    /** The file's text for [songs]. Songs beside or below the playlist are named from there, so the folder can be moved as a whole. */
    fun write(songs: List<String>, folder: String): String = buildString {
        append("#EXTM3U\n")
        val here = folder.trimEnd('/') + "/"
        for (song in songs) {
            val place = if (song.startsWith(here)) song.removePrefix(here) else song
            // A name beginning with # would read as a remark.
            append(if (place.startsWith("#")) "./$place" else place).append('\n')
        }
    }
}

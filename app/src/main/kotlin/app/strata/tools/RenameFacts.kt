package app.strata.tools

import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import app.strata.ops.Operations
import app.strata.vfs.BatchRename
import app.strata.vfs.FileEntry
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * What a batch rename can learn by opening a file on the phone: when a photo was taken and how big it
 * is, and a song's artist, album, title, track and year. Files elsewhere give nothing.
 */
object RenameFacts : BatchRename.Facts {
    private val AUDIO = setOf("mp3", "m4a", "aac", "flac", "ogg", "opus", "wav", "wma")
    private val exifDate = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US)

    override fun of(entry: FileEntry): Map<String, String> {
        if (entry.isDirectory || Operations.fs.needsCopyToOpen(entry.path)) return emptyMap()
        val ext = entry.extension
        return when {
            ext in Tools.photoTypes -> photo(entry.path)
            ext in AUDIO || ext in Tools.videoTypes -> media(entry.path)
            else -> emptyMap()
        }
    }

    private fun photo(path: String): Map<String, String> = runCatching {
        val exif = ExifInterface(path)
        buildMap {
            val taken = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
            taken?.let { text -> synchronized(exifDate) { runCatching { exifDate.parse(text)?.time }.getOrNull() }?.let { put("taken", it.toString()) } }
            exif.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0).takeIf { it > 0 }?.let { put("width", it.toString()) }
            exif.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0).takeIf { it > 0 }?.let { put("height", it.toString()) }
        }
    }.getOrDefault(emptyMap())

    private fun media(path: String): Map<String, String> {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(path)
            buildMap {
                fun add(key: String, which: Int) = r.extractMetadata(which)?.trim()?.takeIf { it.isNotEmpty() }?.let { put(key, it) }
                add("artist", MediaMetadataRetriever.METADATA_KEY_ARTIST)
                add("album", MediaMetadataRetriever.METADATA_KEY_ALBUM)
                add("title", MediaMetadataRetriever.METADATA_KEY_TITLE)
                r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)?.substringBefore('/')?.trim()?.toIntOrNull()
                    ?.let { put("track", it.toString().padStart(2, '0')) }
                add("year", MediaMetadataRetriever.METADATA_KEY_YEAR)
                add("width", MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                add("height", MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
            }
        } catch (_: Exception) {
            emptyMap()
        } finally {
            runCatching { r.release() }
        }
    }
}

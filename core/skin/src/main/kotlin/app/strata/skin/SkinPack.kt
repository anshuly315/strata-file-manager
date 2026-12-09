package app.strata.skin

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * A skin file that carries everything a skin needs: one or more skins and the backdrop photos
 * they use. It is a zip holding "skins/1.json", "photos/1" and so on, so a skin with a photo
 * looks the same on another phone.
 */
object SkinPack {
    class Item(val skin: Skin, val photo: ByteArray? = null)

    private const val SKINS = "skins/"
    private const val PHOTOS = "photos/"
    private const val MARK = "pack:"
    private const val MAX_SKINS = 200
    private const val MAX_PHOTO = 32L * 1024 * 1024
    private const val MAX_JSON = 1L * 1024 * 1024

    fun pack(items: List<Item>): ByteArray {
        require(items.isNotEmpty()) { "There is no skin to save" }
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            items.forEachIndexed { i, item ->
                val n = i + 1
                val photo = item.photo?.takeIf { it.isNotEmpty() && item.skin.backdrop.kind == BackdropKind.PHOTO }
                // Inside a pack the photo is named by its place in the pack, never by a path on one phone.
                val skin = item.skin.copy(backdrop = item.skin.backdrop.copy(image = if (photo == null) "" else "$MARK$PHOTOS$n"))
                zip.putNextEntry(ZipEntry("$SKINS$n.json"))
                zip.write(SkinJson.encode(skin).toByteArray())
                zip.closeEntry()
                if (photo != null) {
                    zip.putNextEntry(ZipEntry("$PHOTOS$n"))
                    zip.write(photo)
                    zip.closeEntry()
                }
            }
        }
        return out.toByteArray()
    }

    /** True if [bytes] is a zip that holds at least one skin in this format. */
    fun isPack(bytes: ByteArray): Boolean {
        if (!MixSkin.isZip(bytes)) return false
        return try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                generateSequence { zip.nextEntry }.any { it.name.startsWith(SKINS) && it.name.endsWith(".json") }
            }
        } catch (_: Exception) {
            false
        }
    }

    /** The skins in a pack, each with its photo if it has one. Throws [IllegalArgumentException] if none can be read. */
    fun unpack(bytes: ByteArray): List<Item> {
        val json = LinkedHashMap<String, String>()
        val photos = HashMap<String, ByteArray>()
        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val name = entry.name
                    when {
                        entry.isDirectory -> Unit
                        name.startsWith(SKINS) && name.endsWith(".json") && json.size < MAX_SKINS ->
                            json[name] = read(zip, MAX_JSON).decodeToString()
                        name.startsWith(PHOTOS) && photos.size < MAX_SKINS -> photos[name] = read(zip, MAX_PHOTO)
                    }
                }
            }
        } catch (e: IllegalArgumentException) {
            throw e
        } catch (e: Exception) {
            throw IllegalArgumentException("This skin file is damaged")
        }
        var firstProblem: String? = null
        val items = json.values.mapNotNull { text ->
            try {
                val skin = SkinJson.decode(text)
                val image = skin.backdrop.image
                val photo = if (image.startsWith(MARK)) photos[image.removePrefix(MARK)] else null
                // A photo that didn't come along would leave an empty backdrop: fall back to none.
                val backdrop = when {
                    photo != null -> skin.backdrop.copy(image = "")
                    skin.backdrop.kind == BackdropKind.PHOTO -> skin.backdrop.copy(kind = BackdropKind.NONE, image = "")
                    else -> skin.backdrop.copy(image = "")
                }
                Item(skin.copy(backdrop = backdrop), photo)
            } catch (e: IllegalArgumentException) {
                if (firstProblem == null) firstProblem = e.message
                null
            }
        }
        require(items.isNotEmpty()) { firstProblem ?: "There is no skin in this file" }
        return items
    }

    private fun read(zip: ZipInputStream, limit: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val n = zip.read(buffer)
            if (n < 0) break
            total += n
            require(total <= limit) { "This skin file is too large" }
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }
}

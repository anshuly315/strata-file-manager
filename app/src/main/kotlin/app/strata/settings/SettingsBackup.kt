package app.strata.settings

import android.content.Context
import android.util.Base64
import app.strata.skin.SkinJson
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import java.io.File

/**
 * Saves Strata's settings to one file and puts them back, as Refile's Backup & restore does. With them go the skins,
 * folder covers and icon packs the owner made or brought in, since the settings only name them.
 *
 * Never included: the AI key, the vault, saved servers and passwords, elevated access and the wireless-debugging
 * pairing, so the file is safe to keep anywhere; which books, comics and videos were opened; and the scheduled tasks,
 * because one that deletes must not start by itself on another phone.
 */
object SettingsBackup {
    /** The settings files that are copied, by name. Anything holding a secret is left off this list. */
    internal val FILES = listOf(
        "browser", "drawer", "home", "menulayout", "viewtuning", "folderlooks", "folderpreview",
        "iconpacks", "skins", "folder-colours", "feel", "open_with", "home_folds", "rename_presets", AppSettings.PREFS,
        "smart_folders", "hidden", "equaliser", "analyser",
    )

    /** Settings files that also hold what was read: only these entries of them are copied. */
    internal val PARTS = mapOf("reader" to setOf("zoom", "paper", "rtl"))

    /**
     * The look, which is written even while nothing in it was changed: Strata's first look has no entry of its own, so
     * without this a file saved with it left whatever look was in use when it was put back.
     */
    private val LOOK = setOf("skins", "iconpacks")

    internal fun worthWriting(name: String, values: Map<String, Any>) = values.isNotEmpty() || name in LOOK

    private const val KIND = "strata-settings"

    /** How much of the owner's own pictures goes into the file. What doesn't fit is left out and counted. */
    private const val MOST_BYTES = 8L shl 20
    /** The largest file that is read back. */
    const val MOST_TEXT = 32 shl 20

    /** What Strata itself writes into these folders, and nothing that could lead out of them. */
    private val OWN = Regex("""skins/[A-Za-z0-9_-]+\.json|covers/\d+\.webp|backdrops/photo-[0-9-]+|iconpacks/[A-Za-z0-9_-][A-Za-z0-9 ._-]*/[A-Za-z0-9_-]+\.(webp|txt)""")

    /** A settings file as [text]; [leftOut] pictures and icon packs were too large to go in. */
    class Saved(val text: String, val leftOut: Int)

    /** What a settings file holds, read and checked from start to end. */
    internal class Plan(val settings: Map<String, Map<String, Any>>, val own: Map<String, ByteArray>)

    fun export(context: Context): Saved {
        val files = (FILES + PARTS.keys).associateWith { name ->
            val only = PARTS[name]
            context.getSharedPreferences(name, Context.MODE_PRIVATE).all.filterKeys { only == null || it in only }.filterValues { it != null }.mapValues { it.value!! }
        }.filter { (name, values) -> worthWriting(name, values) }

        // Each group goes in whole or not at all; the small ones that matter most come first.
        val root = context.filesDir
        fun inside(folder: String) = File(root, folder).listFiles { f -> f.isFile }.orEmpty().sortedBy { it.name }.toList()
        val skins = inside("skins")
        val photos = skins.mapNotNull { f -> runCatching { File(SkinJson.decode(f.readText()).backdrop.image) }.getOrNull()?.takeIf { it.isFile && it.parentFile?.name == "backdrops" } }.distinct()
        val packs = File(root, "iconpacks").listFiles { f -> f.isDirectory }.orEmpty().sortedBy { it.name }.map { inside("iconpacks/${it.name}") }
        val groups = (skins + inside("covers") + photos).map(::listOf) + packs
        val own = LinkedHashMap<String, ByteArray>()
        var room = MOST_BYTES
        var leftOut = 0
        for (group in groups) {
            val size = group.sumOf { it.length() }
            if (size > room) { leftOut++; continue }
            for (f in group) f.relativeTo(root).invariantSeparatorsPath.takeIf(OWN::matches)?.let { own[it] = f.readBytes() }
            room -= size
        }
        return Saved(write(files, own) { Base64.encodeToString(it, Base64.NO_WRAP) }, leftOut)
    }

    internal fun write(files: Map<String, Map<String, Any>>, own: Map<String, ByteArray>, pack: (ByteArray) -> String): String {
        fun typed(value: Any): JsonObject? = when (value) {
            is Boolean -> JsonObject(mapOf("b" to JsonPrimitive(value)))
            is Int -> JsonObject(mapOf("i" to JsonPrimitive(value)))
            is Long -> JsonObject(mapOf("l" to JsonPrimitive(value)))
            is Float -> JsonObject(mapOf("f" to JsonPrimitive(value)))
            is String -> JsonObject(mapOf("s" to JsonPrimitive(value)))
            is Set<*> -> JsonObject(mapOf("set" to JsonArray(value.map { JsonPrimitive(it.toString()) })))
            else -> null
        }
        return JsonObject(
            mapOf(
                "kind" to JsonPrimitive(KIND),
                "version" to JsonPrimitive(2),
                "files" to JsonObject(files.mapValues { (_, all) -> JsonObject(all.mapNotNull { (key, value) -> typed(value)?.let { key to it } }.toMap()) }),
                "own" to JsonObject(own.mapValues { JsonPrimitive(pack(it.value)) }),
            ),
        ).toString()
    }

    /**
     * Reads a settings file of this or an older Strata. Throws [IllegalArgumentException] if it isn't one or if any
     * part of it is damaged, so that settings are put back whole or not at all. Files and names it doesn't know are skipped.
     */
    internal fun read(json: String, unpack: (String) -> ByteArray): Plan {
        val root = runCatching { Json.parseToJsonElement(json).jsonObject }.getOrNull()
        require(root != null && (root["kind"] as? JsonPrimitive)?.content == KIND) { "That isn't a Strata settings file" }
        try {
            val settings = root["files"]?.jsonObject.orEmpty().filterKeys { it in FILES || it in PARTS }.mapValues { (name, all) ->
                val only = PARTS[name]
                all.jsonObject.filterKeys { only == null || it in only }.mapNotNull { (key, typed) ->
                    val (kind, value) = typed.jsonObject.entries.firstOrNull() ?: return@mapNotNull null
                    val got: Any = when (kind) {
                        "b" -> value.jsonPrimitive.boolean
                        "i" -> value.jsonPrimitive.int
                        "l" -> value.jsonPrimitive.long
                        "f" -> value.jsonPrimitive.float
                        "s" -> value.jsonPrimitive.content
                        "set" -> value.jsonArray.map { it.jsonPrimitive.content }.toSet()
                        else -> return@mapNotNull null
                    }
                    key to got
                }.toMap()
            }
            val own = root["own"]?.jsonObject.orEmpty().filterKeys(OWN::matches).mapValues { unpack(it.value.jsonPrimitive.content) }
            for ((name, bytes) in own) if (name.startsWith("skins/")) SkinJson.decode(bytes.decodeToString())
            return Plan(settings, own)
        } catch (e: Exception) {
            throw IllegalArgumentException("This settings file is damaged, so nothing was changed", e)
        }
    }

    /**
     * Puts the settings in [json] back, replacing those of the same files, and adds the skins, covers and icon packs it
     * brings to the ones that are here. Returns how many settings were restored. Throws [IllegalArgumentException],
     * with nothing changed, if the text is not a whole Strata settings file.
     */
    fun restore(context: Context, json: String): Int {
        val plan = read(json) { Base64.decode(it, Base64.DEFAULT) }
        // The pictures first: settings that name something missing would show nothing.
        for ((name, bytes) in plan.own) {
            val to = File(context.filesDir, name).apply { parentFile?.mkdirs() }
            val part = File(to.path + ".part")
            part.writeBytes(if (name.startsWith("skins/")) here(context, bytes) else bytes)
            app.strata.vfs.putInPlace(part, to)
        }
        for ((name, values) in plan.settings) {
            val edit = context.getSharedPreferences(name, Context.MODE_PRIVATE).edit()
            if (name !in PARTS) edit.clear()
            for ((key, value) in values) when (value) {
                is Boolean -> edit.putBoolean(key, value)
                is Int -> edit.putInt(key, value)
                is Long -> edit.putLong(key, value)
                is Float -> edit.putFloat(key, value)
                is String -> edit.putString(key, value)
                is Set<*> -> edit.putStringSet(key, value.map { it.toString() }.toSet())
            }
            edit.commit()
        }
        return plan.settings.values.sumOf { it.size }
    }

    /** A skin names its photo by its full path, which can be another one on this phone. */
    private fun here(context: Context, skin: ByteArray): ByteArray {
        val read = SkinJson.decode(skin.decodeToString())
        val photo = File(read.backdrop.image)
        if (photo.parentFile?.name != "backdrops") return skin
        return SkinJson.encode(read.copy(backdrop = read.backdrop.copy(image = File(File(context.filesDir, "backdrops"), photo.name).path))).toByteArray()
    }
}

package app.strata.skin

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import app.strata.motion.MotionChoice
import java.io.File

/** Remembers the chosen skin and keeps imported skins as JSON files in app storage. */
class SkinStore(context: Context) {
    private val app = context.applicationContext
    private val prefs = context.getSharedPreferences("skins", Context.MODE_PRIVATE)
    private val dir = File(context.filesDir, "skins").apply { mkdirs() }

    private val _userSkins = MutableStateFlow(loadUserSkins())
    val userSkins: StateFlow<List<Skin>> = _userSkins.asStateFlow()

    private val _current = MutableStateFlow(find(prefs.getString(KEY, null)) ?: BuiltInSkins.default)
    val current: StateFlow<Skin> = _current.asStateFlow()

    private val _night = MutableStateFlow(find(prefs.getString(NIGHT, null)))
    /** The skin for when the phone is in dark mode, or null to use [current] day and night. */
    val night: StateFlow<Skin?> = _night.asStateFlow()

    fun setNight(skin: Skin?) {
        prefs.edit().apply { if (skin == null) remove(NIGHT) else putString(NIGHT, skin.id) }.apply()
        _night.value = skin
    }

    // Looks folded into one tile since: a favourite moves to the tile that holds it now; one hidden look
    // comes back, so that it doesn't hide the whole tile.
    private val _favourites = MutableStateFlow(prefs.getStringSet(FAVOURITES, emptySet()).orEmpty().map { BuiltInSkins.movedTo(it) ?: it }.toSet())
    /** The skins the person marked to keep at the top of the list, by [keyOf]. */
    val favourites: StateFlow<Set<String>> = _favourites.asStateFlow()

    private val _hidden = MutableStateFlow(prefs.getStringSet(HIDDEN, emptySet()).orEmpty().filter { BuiltInSkins.movedTo(it) == null }.toSet())
    /** The skins the person took out of the list, by [keyOf]. They stay installed and can be shown again. */
    val hidden: StateFlow<Set<String>> = _hidden.asStateFlow()

    /** What a tile in the list stands for: a theme with colour choices is one entry. */
    fun keyOf(skin: Skin): String = skin.family ?: skin.id

    fun setFavourite(skin: Skin, on: Boolean) {
        _favourites.value = if (on) _favourites.value + keyOf(skin) else _favourites.value - keyOf(skin)
        prefs.edit().putStringSet(FAVOURITES, _favourites.value).apply()
    }

    fun setHidden(skins: Collection<Skin>, on: Boolean) {
        val keys = skins.map(::keyOf).toSet()
        _hidden.value = if (on) _hidden.value + keys else _hidden.value - keys
        prefs.edit().putStringSet(HIDDEN, _hidden.value).apply()
    }

    fun showAllHidden() {
        _hidden.value = emptySet()
        prefs.edit().remove(HIDDEN).apply()
    }

    /** The skin on screen right now. */
    fun inUse(systemDark: Boolean): Skin = if (systemDark) _night.value ?: _current.value else _current.value

    /** Picks a skin for the mode the phone is in: the night skin in dark mode if one is set, else the main skin. */
    fun choose(skin: Skin, systemDark: Boolean) {
        if (systemDark && _night.value != null) setNight(skin) else select(skin)
    }

    private val _tweaks = MutableStateFlow(loadTweaks())
    /** The choices that overrule every skin: motion, font, accent colour and icons. */
    val tweaks: StateFlow<Tweaks> = _tweaks.asStateFlow()

    private val folderPrefs = context.getSharedPreferences("folder-colours", Context.MODE_PRIVATE)
    private val _folderColors = MutableStateFlow(loadFolderColors())
    /** Colours given to single folders: path to "#RRGGBB". */
    val folderColors: StateFlow<Map<String, String>> = _folderColors.asStateFlow()

    /** Gives the folders at [paths] a colour of their own, or hands them back to the skin with null. */
    fun setFolderColor(paths: List<String>, hex: String?) {
        val edit = folderPrefs.edit()
        for (path in paths) if (hex == null) edit.remove(path) else edit.putString(path, hex)
        edit.apply()
        _folderColors.value = _folderColors.value.toMutableMap().apply {
            for (path in paths) if (hex == null) remove(path) else put(path, hex)
        }
    }

    private fun loadFolderColors(): Map<String, String> =
        folderPrefs.all.mapNotNull { (path, value) -> (value as? String)?.takeIf { Colors.parse(it) != null }?.let { path to it } }.toMap()

    val all: List<Skin> get() = BuiltInSkins.all + _userSkins.value

    fun setTweaks(tweaks: Tweaks) {
        prefs.edit()
            .putString(MOTION, tweaks.motion.name)
            .putString(FONT, tweaks.font?.name)
            .putString(ACCENT, tweaks.accent)
            .putString(ICON_SET, tweaks.iconSet?.name)
            .putString(ICON_STYLE, tweaks.iconStyle?.name)
            .putString(ICON_SHAPE, tweaks.iconShape?.name)
            .putString(PROGRESS, tweaks.progress?.name)
            .putString(FOLDER, tweaks.folder)
            .putFloat(CORNERS, tweaks.corners ?: -1f)
            .putBoolean(TRUE_BLACK, tweaks.trueBlack)
            .putBoolean(WALLPAPER, tweaks.wallpaper)
            .putFloat(GLASS, tweaks.glass ?: -1f)
            .apply()
        _tweaks.value = tweaks
    }

    private fun loadTweaks(): Tweaks {
        fun <T : Enum<T>> read(key: String, parse: (String) -> T): T? =
            prefs.getString(key, null)?.let { runCatching { parse(it) }.getOrNull() }
        return Tweaks(
            motion = read(MOTION) { MotionChoice.valueOf(it) } ?: MotionChoice.SKIN,
            font = read(FONT) { FontChoice.valueOf(it) },
            accent = prefs.getString(ACCENT, null)?.takeIf { Colors.parse(it) != null },
            iconSet = read(ICON_SET) { IconSet.valueOf(it) },
            iconStyle = read(ICON_STYLE) { IconStyle.valueOf(it) },
            iconShape = read(ICON_SHAPE) { IconShape.valueOf(it) },
            progress = read(PROGRESS) { ProgressBars.valueOf(it) },
            folder = prefs.getString(FOLDER, null)?.takeIf { Colors.parse(it) != null },
            corners = prefs.getFloat(CORNERS, -1f).takeIf { it >= 0f },
            trueBlack = prefs.getBoolean(TRUE_BLACK, false),
            wallpaper = prefs.getBoolean(WALLPAPER, false),
            glass = prefs.getFloat(GLASS, -1f).takeIf { it >= 0f },
        )
    }

    fun select(skin: Skin) {
        prefs.edit().putString(KEY, skin.id).apply()
        _current.value = skin
    }

    /** Adds a skin from JSON text. Throws [IllegalArgumentException] if it is not a valid skin. */
    fun import(json: String): Skin {
        var skin = SkinJson.decode(json)
        if (BuiltInSkins.byId(skin.id) != null) skin = skin.copy(id = "user-${skin.id}")
        File(dir, safeName(skin.id) + ".json").writeText(SkinJson.encode(skin))
        _userSkins.value = loadUserSkins()
        return skin
    }

    /** Adds every skin in a skin pack, keeping the photos they bring in app storage. Returns them as stored. */
    fun importPack(bytes: ByteArray): List<Skin> {
        val backdrops = File(app.filesDir, "backdrops").apply { mkdirs() }
        return SkinPack.unpack(bytes).mapIndexed { i, item ->
            var skin = item.skin
            item.photo?.let { photo ->
                val file = File(backdrops, "photo-${System.currentTimeMillis()}-$i")
                file.writeBytes(photo)
                skin = skin.copy(backdrop = skin.backdrop.copy(image = file.path))
            }
            import(SkinJson.encode(skin))
        }
    }

    /** True if the skin shows a photo, which a plain JSON file can't carry. */
    fun hasPhoto(skin: Skin): Boolean = skin.backdrop.kind == BackdropKind.PHOTO && skin.backdrop.image.isNotEmpty()

    /** The skins as one pack file, each with its backdrop photo. */
    fun pack(skins: List<Skin>): ByteArray = SkinPack.pack(
        skins.map { skin ->
            val photo = if (!hasPhoto(skin)) null else try {
                val image = skin.backdrop.image
                if (image.startsWith("content:")) {
                    app.contentResolver.openInputStream(android.net.Uri.parse(image))!!.use { it.readBytes() }
                } else {
                    File(image).readBytes()
                }
            } catch (_: Exception) {
                null
            }
            SkinPack.Item(skin, photo)
        },
    )

    /**
     * Keeps an edited skin. A built-in skin is never changed: its edit is kept as a new skin
     * of the person's own. Returns the skin as stored, which becomes the one in use.
     */
    fun save(skin: Skin, systemDark: Boolean = false): Skin {
        val own = if (isBuiltIn(skin)) skin.copy(id = "user-${System.currentTimeMillis()}") else skin
        File(dir, safeName(own.id) + ".json").writeText(SkinJson.encode(own))
        _userSkins.value = loadUserSkins()
        // An edit of a skin that is in use in both modes shows in both.
        if (_current.value.id == own.id) _current.value = own
        if (_night.value?.id == own.id) _night.value = own
        choose(own, systemDark)
        return own
    }

    fun delete(skin: Skin) {
        File(dir, safeName(skin.id) + ".json").delete()
        _userSkins.value = loadUserSkins()
        if (_current.value.id == skin.id) select(BuiltInSkins.default)
        if (_night.value?.id == skin.id) setNight(null)
    }

    fun isBuiltIn(skin: Skin): Boolean = BuiltInSkins.byId(skin.id) != null

    private fun find(id: String?): Skin? = id?.let { wanted -> all.firstOrNull { it.id == wanted } ?: BuiltInSkins.insteadOf(wanted) }

    private fun loadUserSkins(): List<Skin> =
        dir.listFiles { f -> f.extension == "json" }.orEmpty().sortedBy { it.name }.mapNotNull {
            try {
                SkinJson.decode(it.readText())
            } catch (_: Exception) {
                null
            }
        }

    private fun safeName(id: String) = id.replace(Regex("[^A-Za-z0-9_-]"), "_")

    private companion object {
        const val KEY = "current"
        const val NIGHT = "night"
        const val FAVOURITES = "favourites"
        const val HIDDEN = "hidden"
        const val MOTION = "motion"
        const val FONT = "font"
        const val ACCENT = "accent"
        const val ICON_SET = "iconSet"
        const val ICON_STYLE = "iconStyle"
        const val ICON_SHAPE = "iconShape"
        const val PROGRESS = "progressBars"
        const val FOLDER = "folder"
        const val CORNERS = "corners"
        const val TRUE_BLACK = "trueBlack"
        const val WALLPAPER = "wallpaper"
        const val GLASS = "glassStrength"
    }
}

package app.strata.skin

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import app.strata.motion.MotionChoice
import java.io.File

/** Remembers the chosen skin and keeps imported skins as JSON files in app storage. */
class SkinStore(context: Context) {
    private val prefs = context.getSharedPreferences("skins", Context.MODE_PRIVATE)
    private val dir = File(context.filesDir, "skins").apply { mkdirs() }

    private val _userSkins = MutableStateFlow(loadUserSkins())
    val userSkins: StateFlow<List<Skin>> = _userSkins.asStateFlow()

    private val _current = MutableStateFlow(find(prefs.getString(KEY, null)) ?: BuiltInSkins.dynamic)
    val current: StateFlow<Skin> = _current.asStateFlow()

    private val _motion = MutableStateFlow(
        runCatching { MotionChoice.valueOf(prefs.getString(MOTION, null) ?: "SKIN") }.getOrDefault(MotionChoice.SKIN),
    )
    /** The motion setting: follow the skin, or always off, calm or lively. */
    val motion: StateFlow<MotionChoice> = _motion.asStateFlow()

    val all: List<Skin> get() = BuiltInSkins.all + _userSkins.value

    fun setMotion(choice: MotionChoice) {
        prefs.edit().putString(MOTION, choice.name).apply()
        _motion.value = choice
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

    fun delete(skin: Skin) {
        File(dir, safeName(skin.id) + ".json").delete()
        _userSkins.value = loadUserSkins()
        if (_current.value.id == skin.id) select(BuiltInSkins.dynamic)
    }

    fun isBuiltIn(skin: Skin): Boolean = BuiltInSkins.byId(skin.id) != null

    private fun find(id: String?): Skin? = id?.let { wanted -> all.firstOrNull { it.id == wanted } }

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
        const val MOTION = "motion"
    }
}

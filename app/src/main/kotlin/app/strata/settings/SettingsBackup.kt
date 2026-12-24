package app.strata.settings

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Saves Strata's settings to one file and puts them back, as Refile's Backup & restore does.
 * Only look-and-layout settings travel. Never included: the AI key, the vault, saved servers and
 * passwords, elevated access and the wireless-debugging pairing, so the file is safe to keep anywhere.
 */
object SettingsBackup {
    /** The settings files that are copied, by name. Anything holding a secret is left off this list. */
    internal val FILES = listOf(
        "browser", "drawer", "home", "menulayout", "viewtuning", "folderlooks", "folderpreview",
        "iconpacks", "skins", "folder-colours", "feel", "open_with", "home_folds", "rename_presets", AppSettings.PREFS,
    )
    private const val KIND = "strata-settings"

    /** Every setting as JSON text. */
    fun export(context: Context): String {
        val files = JSONObject()
        for (name in FILES) {
            val all = context.getSharedPreferences(name, Context.MODE_PRIVATE).all
            if (all.isEmpty()) continue
            val values = JSONObject()
            for ((key, value) in all) {
                val typed = when (value) {
                    is Boolean -> JSONObject().put("b", value)
                    is Int -> JSONObject().put("i", value)
                    is Long -> JSONObject().put("l", value)
                    is Float -> JSONObject().put("f", value.toDouble())
                    is String -> JSONObject().put("s", value)
                    is Set<*> -> JSONObject().put("set", JSONArray(value.map { it.toString() }))
                    else -> continue
                }
                values.put(key, typed)
            }
            files.put(name, values)
        }
        return JSONObject().put("kind", KIND).put("version", 1).put("files", files).toString(2)
    }

    /**
     * Puts the settings in [json] back, replacing those of the same files. Returns how many settings
     * were restored. Throws [IllegalArgumentException] if the text is not a Strata settings file.
     */
    fun restore(context: Context, json: String): Int {
        val root = runCatching { JSONObject(json) }.getOrNull()
        require(root != null && root.optString("kind") == KIND) { "That isn't a Strata settings file" }
        val files = root.optJSONObject("files") ?: return 0
        var count = 0
        for (name in files.keys()) {
            if (name !in FILES) continue // Only the known, secret-free files are ever written.
            val values = files.getJSONObject(name)
            val edit = context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear()
            for (key in values.keys()) {
                val v = values.getJSONObject(key)
                when {
                    v.has("b") -> edit.putBoolean(key, v.getBoolean("b"))
                    v.has("i") -> edit.putInt(key, v.getInt("i"))
                    v.has("l") -> edit.putLong(key, v.getLong("l"))
                    v.has("f") -> edit.putFloat(key, v.getDouble("f").toFloat())
                    v.has("s") -> edit.putString(key, v.getString("s"))
                    v.has("set") -> {
                        val arr = v.getJSONArray("set")
                        edit.putStringSet(key, (0 until arr.length()).map { arr.getString(it) }.toSet())
                    }
                    else -> continue
                }
                count++
            }
            edit.commit()
        }
        return count
    }
}

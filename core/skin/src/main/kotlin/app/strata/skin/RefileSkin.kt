package app.strata.skin

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject

/**
 * Reads a Refile skin: a .refileskin file, which is a zip holding one skin.json ("format": "refile-skin").
 * Its light and dark colours, corners, font and the look of its icons and rows are carried over to the
 * nearest things Strata has; what Strata has no equal for (its drawn wallpapers, its own fonts) is matched
 * as closely as it can be or left out.
 */
object RefileSkin {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** True if [bytes] are a .refileskin file. */
    fun isRefile(bytes: ByteArray): Boolean {
        if (!MixSkin.isZip(bytes)) return false
        val files = runCatching { MitZip.read(bytes) { it.substringAfterLast('/') == "skin.json" } }.getOrNull() ?: return false
        return files.values.firstOrNull()?.decodeToString()?.contains("refile-skin") == true
    }

    /** The skin inside a .refileskin file. Throws [IllegalArgumentException] if there is none. */
    fun fromFile(bytes: ByteArray, fallbackName: String): Skin {
        val text = runCatching { MitZip.read(bytes) { it.substringAfterLast('/') == "skin.json" } }.getOrNull()
            ?.values?.firstOrNull()?.decodeToString()
            ?: throw IllegalArgumentException("That file has no skin.json, so it isn't a Refile skin")
        return fromJson(text, fallbackName)
    }

    fun fromJson(text: String, fallbackName: String): Skin {
        val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
            ?: throw IllegalArgumentException("That Refile skin can't be read")
        fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
        fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
        fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull
        fun JsonObject.flag(key: String): Boolean = (this[key] as? JsonPrimitive)?.booleanOrNull == true

        val colors = root.obj("colors")
        val corners = root.obj("corners")
        val filledBar = root.flag("filledTitleBar")

        fun palette(mode: JsonObject?): Palette? {
            mode ?: return null
            val n = mode.obj("neutrals") ?: return null
            val roles = mode.obj("roles")
            val kinds = mode.obj("kinds")
            val base = Palette()
            fun c(o: JsonObject?, key: String): String? = o?.str(key)?.let(::hex)
            val accent = c(mode, "primary") ?: base.accent
            val onAccent = c(roles, "onPrimary") ?: Colors.toHex(Colors.onColor(Colors.parse(accent) ?: 0))
            val ground = c(n, "ground") ?: base.background
            val parts = HashMap<Part, String>()
            // A title bar filled with the accent, its words and buttons in the colour that reads on it.
            if (filledBar) {
                parts[Part.BAR_TEXT] = onAccent
                parts[Part.BAR_ICONS] = onAccent
            }
            return ContrastCheck.fix(
                base.copy(
                    background = ground,
                    // Refile's cards are its lightest surface over a slightly deeper ground.
                    card = c(n, "lowest") ?: c(n, "low") ?: base.card,
                    bar = if (filledBar) accent else ground,
                    text = c(n, "ink") ?: base.text,
                    textSecondary = c(n, "ink2") ?: base.textSecondary,
                    line = c(n, "outlineVariant") ?: c(n, "outline") ?: base.line,
                    accent = accent,
                    onAccent = onAccent,
                    accent2 = c(roles, "secondary") ?: accent,
                    accent3 = c(roles, "tertiary") ?: accent,
                    folder = c(mode, "folder") ?: accent,
                    kindImage = c(kinds, "images") ?: base.kindImage,
                    kindVideo = c(kinds, "videos") ?: base.kindVideo,
                    kindAudio = c(kinds, "audio") ?: base.kindAudio,
                    kindDocument = c(kinds, "documents") ?: base.kindDocument,
                    kindApp = c(kinds, "apps") ?: base.kindApp,
                    kindArchive = c(kinds, "archives") ?: base.kindArchive,
                    kindCode = c(kinds, "code") ?: base.kindCode,
                ),
            ).copy(parts = parts)
        }

        val forcesDark = colors?.flag("forcesDark") == true
        val light = if (forcesDark) null else palette(colors?.obj("light"))
        val dark = palette(colors?.obj("dark"))
        if (light == null && dark == null) throw IllegalArgumentException("That Refile skin has no colours")

        val name = root.str("name")?.takeIf { it.isNotBlank() } ?: fallbackName
        val font = font(root.obj("type")?.str("font"))
        val tile = root.str("tile").orEmpty().lowercase()
        val bareFolders = root.flag("bareFolders")
        val bareFiles = root.flag("bareFiles")
        val divider = root.str("divider").orEmpty().lowercase()
        val border = root.str("border").orEmpty().lowercase()
        val density = root.str("density").orEmpty().lowercase()
        val motion = root.str("motion").orEmpty().lowercase()
        val glass = (root["glassBars"] as? JsonPrimitive)?.booleanOrNull == true
        val wallpaper = root.obj("wallpaper")
        val scene = scene(wallpaper?.str("kind"))
        // A wallpaper that is only a gradient becomes Strata's own gradient backdrop.
        val gradient = (wallpaper?.get("colors") as? kotlinx.serialization.json.JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.content?.let(::hex) }
            ?.takeIf { wallpaper.str("kind").equals("gradient", ignoreCase = true) && it.size >= 2 }

        return Skin(
            id = "refile-" + name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "skin" },
            name = name.take(40),
            description = root.str("description")?.take(120) ?: "From a Refile skin",
            style = if (glass && scene != Scene.NONE) SkinStyle.GLASS else SkinStyle.MATERIAL,
            light = light,
            dark = dark,
            shape = Shapes(
                card = corners?.int("large") ?: 16,
                thumbnail = corners?.int("small") ?: 8,
                dialog = corners?.int("extraLarge") ?: 28,
                button = corners?.int("medium") ?: 20,
            ),
            // A hairline or a full border around cards.
            surface = Surfaces(outline = when (border) { "none", "" -> 0f; else -> 1f }),
            backdrop = when {
                gradient != null -> Backdrop(kind = BackdropKind.GRADIENT, colors = gradient)
                scene != Scene.NONE -> Backdrop(scene = scene)
                else -> Backdrop()
            },
            type = Typography(titleFont = font, bodyFont = font),
            layout = Layout(
                rowHeight = when (density) { "compact" -> 56; "spacious", "roomy" -> 72; else -> 64 },
                iconStyle = when {
                    "tint" in tile || "tonal" in tile -> IconStyle.TONAL
                    "solid" in tile || "fill" in tile -> IconStyle.FILLED
                    "outline" in tile || "ring" in tile -> IconStyle.OUTLINED
                    "none" in tile || "bare" in tile -> IconStyle.PLAIN
                    // "Mixed": tinted badges for files, solid ones for folders; tonal is the nearer of the two.
                    else -> IconStyle.TONAL
                },
                dividers = divider in setOf("line", "hairline", "rule", "dotted"),
                rowJoined = divider == "gap" || divider.isEmpty(),
                iconSet = when (root.str("iconStyle").orEmpty().lowercase()) {
                    "outlined" -> IconSet.OUTLINED
                    "sharp" -> IconSet.SHARP
                    "filled" -> IconSet.FILLED
                    else -> IconSet.ROUNDED
                },
                iconShape = when (root.str("tileShape").orEmpty().lowercase()) {
                    "circle" -> IconShape.CIRCLE
                    "squircle" -> IconShape.SQUIRCLE
                    else -> IconShape.SKIN
                },
                selected = when (root.str("selection").orEmpty().lowercase()) {
                    "filled", "solid" -> SelectedRow.SOLID
                    "outline", "ring" -> SelectedRow.OUTLINE
                    "bar", "edge" -> SelectedRow.BAR
                    else -> SelectedRow.WASH
                },
                oneKindColor = root.flag("monochromeKinds"),
                bareFolders = bareFolders,
                bareFiles = bareFiles,
            ),
            motion = Motion(
                style = when (motion) { "none", "off" -> MotionStyle.NONE; "spring" -> MotionStyle.SPRINGY; else -> MotionStyle.SMOOTH },
                speed = when (motion) { "snappy", "push" -> 1.3f; "gentle" -> 0.85f; else -> 1f },
            ),
            bars = Bars(
                accentTitle = root.flag("accentTitleBar"),
                upperCase = root.flag("upperCaseNav"),
                searchPill = (corners?.int("field") ?: 0) < 0,
            ),
        )
    }

    /** "#AARRGGBB" as Refile writes it, or "#RRGGBB", as Strata's "#RRGGBB" (opaque) or "#AARRGGBB". */
    private fun hex(s: String): String? {
        val v = Colors.parse(s) ?: return null
        return Colors.toHex(v)
    }

    /** Refile's fonts, matched to the nearest one Strata ships. */
    private fun font(name: String?): FontChoice = when (name.orEmpty().lowercase().replace(" ", "")) {
        "", "system", "default" -> FontChoice.SYSTEM
        "inter" -> FontChoice.INTER
        "jakarta", "plusjakartasans", "spacegrotesk", "grotesk" -> FontChoice.MANROPE
        "nunito", "nunitosans" -> FontChoice.NUNITO_SANS
        "spacemono", "mono", "monospace", "doto", "dotmatrix" -> FontChoice.MONO
        "serif" -> FontChoice.SERIF
        "robotoflex", "roboto", "selawik", "segoe" -> FontChoice.SANS
        else -> FontChoice.SYSTEM
    }

    /** Refile's drawn wallpapers, matched to the nearest scene Strata draws. */
    private fun scene(kind: String?): Scene {
        val k = kind.orEmpty().lowercase()
        return when {
            k.isEmpty() || k == "none" -> Scene.NONE
            "grid" in k || "blueprint" in k || "draft" in k -> Scene.GRID
            "dot" in k || "matrix" in k || "nothing" in k -> Scene.DOTS
            "star" in k || "night" in k || "aurora" in k || "dusk" in k || "twilight" in k || "moon" in k -> Scene.STARS
            // Only a neon sunset becomes Strata's sunset road: a calm coast or beach would be far louder as one.
            "synth" in k || "neon" in k || "retrowave" in k -> Scene.SUNSET
            "sakura" in k || "petal" in k || "blossom" in k -> Scene.PETALS
            "snow" in k || "holly" in k || "winter" in k -> Scene.SNOW
            else -> Scene.NONE
        }
    }
}

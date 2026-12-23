package app.strata.skin

/**
 * The MiXplorer colour themes that ship with Strata. Each keeps its MiXplorer colours and takes
 * everything else (soft cards, rounded tiles, type, motion) from Slate, so it sits in the same list
 * as Strata's own skins and behaves like them. A theme that came as a Light and a Dark file is one
 * skin with a light and a dark mode.
 */
object MixThemes {
    private val notes = mapOf(
        "Blue" to "Crisp blue bars on white",
        "Blue Grey" to "Quiet blue-grey bars on white",
        "Bright Green" to "Fresh green bars on light grey",
        "Cinnamon" to "Warm cinnamon-brown accents",
        "Mix Aztec" to "Black with deep Aztec teal",
        "Mix Grey" to "Charcoal with soft blue",
        "Night Mode" to "Plain dark grey, easy on the eyes at night",
        "Ocean" to "Calm teal accents",
        "Orange" to "Orange bars on white",
        "Orchid" to "Soft orchid-pink accents",
        "Purple" to "Rich violet accents",
        "Red" to "Red bars on white",
        "Space" to "Cool steel-blue accents",
        "Windows Platinum" to "Classic Windows platinum grey with red marks",
        "Windows Platinum B&W" to "Black bars on white with red marks",
        "Yellow" to "Amber bars on white",
    )

    /** Better names and a line about each of the owner's theme files, by the name they are grouped under. */
    private val fileThemes = mapOf(
        "Windows Fluent Design" to ("Windows Fluent" to "Windows 11 blue bars and Fluent file icons by day, Explorer black at night"),
        "Win.eXplorer" to ("Win Explorer" to "Windows Explorer's light grey with black bars and Windows-style file icons"),
        "Mix" to ("Mix White & Black" to "Clean white by day, black at night, with bright yellow folders"),
        "AyuDark" to ("Ayu Dark" to "The Ayu editor colours: soft charcoal with sky-blue folders and its own icons"),
        "Dracula" to ("Dracula" to "The Dracula palette, deep blue-grey with bright green marks; pink or purple icons"),
        "MZi" to ("MZi" to "Near black with one bold colour for folders, marks and icons"),
        "Pitched Black" to ("Pitch Black" to "True black for OLED screens, with glossy icons in the colour you pick"),
    )

    /** Colour names as people write them. */
    private val colourNames = mapOf(
        "Blue Berry" to "Blueberry", "Lemon Berry" to "Lemonberry", "Holo Blue" to "Holo blue",
        "Code Red" to "Code red", "Orange Crush" to "Orange crush", "Pink Lemonade" to "Pink lemonade",
    )

    val all: List<Skin> by lazy {
        val read = MixThemeData.themes.mapValues { (name, packed) ->
            val values = packed.split(';').associate { pair ->
                pair.substringBefore('=').lowercase() to pair.substringAfter('=')
            }
            val skin = MixSkin.fromValues(values, name)
            // A theme that names no folder colour would get its accent, which for the Platinum themes is
            // signal red. Slate's yellow folder suits those better.
            val unset = Colors.parse(values["tint_folder"].orEmpty())?.let { it ushr 24 == 0 } ?: true
            if (!unset) skin else skin.copy(
                light = skin.light?.copy(folder = BuiltInSkins.slate.light!!.folder),
                dark = skin.dark?.copy(folder = BuiltInSkins.slate.dark!!.folder),
            )
        }
        // "Ocean Light" and "Ocean Dark" become one skin, "Ocean".
        val families = LinkedHashMap<String, MutableList<Skin>>()
        for ((name, skin) in read) {
            val family = name.removeSuffix(" Light").removeSuffix(" Dark")
            val paired = family != name && ("$family Light" in read && "$family Dark" in read)
            families.getOrPut(if (paired) family else name) { ArrayList() }.add(skin)
        }
        val exports = families.map { (name, skins) ->
            val slate = BuiltInSkins.slate
            Skin(
                id = "theme-" + name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-'),
                name = name,
                author = "",
                description = notes[name] ?: "A colour theme",
                style = SkinStyle.MATERIAL,
                light = skins.firstNotNullOfOrNull { it.light },
                dark = skins.firstNotNullOfOrNull { it.dark },
                shape = slate.shape,
                type = slate.type,
                layout = slate.layout.copy(boldNames = skins.first().layout.boldNames),
                bars = Bars(upperCase = false),
            )
        }
        // Every theme has a light and a dark side; a theme that came with one gets the other made for it.
        // Plain colour themes that differ only in colour share one tile, with a dot for each colour.
        val grouped = exports.map { skin ->
            colourGroups[skin.id]?.let { (family, variant) -> skin.copy(family = family, variant = variant) } ?: skin
        }
        (grouped + themeFiles()).map(PaletteModes::bothModes)
    }

    /** Colour themes shown as one skin with colour choices: id to (family, colour). Ids stay as they were. */
    /** The one tile the plain colour themes share. */
    const val PLAIN = "Plain colours"

    private val colourGroups = mapOf(
        "theme-blue" to (PLAIN to "Bars: Blue"),
        "theme-blue-grey" to (PLAIN to "Bars: Blue grey"),
        "theme-bright-green" to (PLAIN to "Bars: Green"),
        "theme-orange" to (PLAIN to "Bars: Orange"),
        "theme-red" to (PLAIN to "Bars: Red"),
        "theme-yellow" to (PLAIN to "Bars: Yellow"),
        "theme-cinnamon" to (PLAIN to "Soft: Cinnamon"),
        "theme-ocean" to (PLAIN to "Soft: Ocean"),
        "theme-orchid" to (PLAIN to "Soft: Orchid"),
        "theme-purple" to (PLAIN to "Soft: Purple"),
        "theme-space" to (PLAIN to "Soft: Space"),
        "theme-night-mode" to (PLAIN to "Night: Grey"),
        "theme-mix-grey" to (PLAIN to "Night: Charcoal"),
        "theme-mix-aztec" to (PLAIN to "Night: Aztec"),
        "theme-windows-platinum" to (PLAIN to "Platinum: Grey"),
        "theme-windows-platinum-b-w" to (PLAIN to "Platinum: Black and white"),
    )

    private fun unpack(packed: String): Map<String, String> = packed.split(';').associate { pair ->
        pair.substringBefore('=').lowercase() to pair.substringAfter('=')
    }

    /**
     * The owner's MiXplorer theme files, each with its own icons. Files that are one theme become one
     * skin (a light and a dark file) or colour choices of one ([MixFamilies]).
     */
    private fun themeFiles(): List<Skin> {
        val slate = BuiltInSkins.slate
        val read = MixThemeData.files.mapNotNull { packed ->
            val values = unpack(packed)
            val skin = runCatching { MixSkin.fromValues(values, values["__stem"].orEmpty()) }.getOrNull() ?: return@mapNotNull null
            val stem = values["__stem"].orEmpty()
            Triple(
                MitTheme(stem, skin.name, skin.light != null, values["__folder"].orEmpty(), packed.substringBefore(";__stem=").replace(Regex("(^|;)(title|author)=[^;]*"), "")),
                skin,
                values["__pack"].orEmpty(),
            )
        }
        val byStem = read.associateBy { it.first.stem }
        return MixFamilies.group(read.map { it.first }).flatMap { family ->
            val choices = family.variants.size > 1
            // The name it was saved under keeps its id; the refitted ones show a new name.
            val (savedName, oldAbout) = fileThemes[family.name] ?: (family.name to "Its own colours and icons")
            val design = IconThemes.designs[family.name]
            val familyName = design?.name ?: savedName
            val about = design?.about ?: oldAbout
            family.variants.map { variant ->
                val colour = colourNames[variant.label] ?: variant.label
                val light = variant.light?.let { byStem[it.stem] }
                val dark = variant.dark?.let { byStem[it.stem] }
                val first = (light ?: dark)!!.second
                val name = if (choices && variant.label != "Original") "$familyName $colour" else familyName
                val idName = if (choices && variant.label != "Original") "$savedName $colour" else savedName
                val darkSide = dark?.second?.dark
                val lightPack = light?.third?.ifEmpty { null }
                val darkPack = dark?.third?.ifEmpty { null }
                Skin(
                    id = "theme-mit-" + idName.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-'),
                    name = name,
                    author = first.author,
                    description = about,
                    style = SkinStyle.MATERIAL,
                    light = light?.second?.light ?: darkSide?.let { d -> design?.light?.invoke(d)?.let(ContrastCheck::fix) },
                    // The refitted themes' dark sides are made readable too (dim coloured labels on dark pages).
                    dark = if (design != null) darkSide?.let(ContrastCheck::fix) else darkSide,
                    shape = slate.shape,
                    type = slate.type,
                    layout = slate.layout.copy(
                        boldNames = first.layout.boldNames,
                        iconStyle = design?.badges ?: slate.layout.iconStyle,
                        iconShape = design?.shape ?: slate.layout.iconShape,
                        iconSet = if (lightPack != null || darkPack != null) IconSet.CUSTOM else slate.layout.iconSet,
                        iconPack = (lightPack ?: darkPack)?.let { "asset:$it" },
                        iconPackDark = darkPack?.let { "asset:$it" },
                    ),
                    bars = Bars(upperCase = false),
                    family = if (choices) familyName else null,
                    variant = if (choices) (if (variant.label == "Original") "Classic" else colour) else null,
                )
            }
        }
    }
}

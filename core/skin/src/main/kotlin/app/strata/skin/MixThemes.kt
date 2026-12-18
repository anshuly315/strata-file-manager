package app.strata.skin

/**
 * The MiXplorer colour themes that ship with Strata. Each keeps its MiXplorer colours and takes
 * everything else (soft cards, rounded tiles, type, motion) from Slate, so it sits in the same list
 * as Strata's own skins and behaves like them. A theme that came as a Light and a Dark file is one
 * skin with a light and a dark mode.
 */
object MixThemes {
    private val notes = mapOf(
        "Blue" to "MiXplorer's blue bars on white",
        "Blue Grey" to "MiXplorer's blue-grey bars on white",
        "Bright Green" to "Fresh green bars on light grey",
        "Cinnamon" to "Warm cinnamon accents, light or dark",
        "Mix Aztec" to "Black with deep teal",
        "Mix Grey" to "Charcoal with soft blue",
        "Night Mode" to "Plain dark grey, easy at night",
        "Ocean" to "Teal accents, light or dark",
        "Orange" to "Orange bars on white",
        "Orchid" to "Orchid pink accents, light or dark",
        "Purple" to "Violet accents, light or dark",
        "Red" to "Red bars on white",
        "Space" to "Steel blue accents, light or dark",
        "Windows Platinum" to "Platinum grey with red marks",
        "Windows Platinum B&W" to "Black bars on white with red marks",
        "Yellow" to "Amber bars on white",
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
        families.map { (name, skins) ->
            val slate = BuiltInSkins.slate
            Skin(
                id = "theme-" + name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-'),
                name = name,
                author = "MiXplorer colours",
                description = notes[name] ?: "Colours from MiXplorer",
                style = SkinStyle.MATERIAL,
                light = skins.firstNotNullOfOrNull { it.light },
                dark = skins.firstNotNullOfOrNull { it.dark },
                shape = slate.shape,
                type = slate.type,
                layout = slate.layout.copy(boldNames = skins.first().layout.boldNames),
                bars = Bars(upperCase = false),
            )
        }
    }
}

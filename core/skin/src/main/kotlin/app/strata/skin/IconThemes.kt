package app.strata.skin

/**
 * The themes that came with their own icons, refitted for Strata: each gets a light side drawn by hand
 * (not worked out from the dark one), a name that says what it looks like, and badges for Home and the
 * side panel that match its icons. Ids stay as they were, so a theme someone picked stays picked.
 */
internal object IconThemes {
    /** A theme file's family as Strata shows it. */
    class Design(
        val name: String,
        val about: String,
        /** How Home's badges (the app folders, the side panel) are drawn, to sit with the pack's pictures. */
        val badges: IconStyle,
        val shape: IconShape = IconShape.SQUIRCLE,
        /** The light side, given the dark side of the colour picked; null keeps the theme dark only. */
        val light: ((dark: Palette) -> Palette)? = null,
    )

    private fun page(
        background: String, card: String, bar: String, text: String, secondary: String, line: String,
        accent: String, accent2: String = accent, accent3: String = accent, folder: String = accent,
        parts: Map<Part, String> = emptyMap(),
    ) = Palette().copy(
        background = background, card = card, bar = bar, text = text, textSecondary = secondary, line = line,
        accent = accent, onAccent = if (Colors.luminance(Colors.parse(accent) ?: 0) > 0.5) "#000000" else "#FFFFFF",
        accent2 = accent2, accent3 = accent3, folder = folder, parts = parts,
    )

    /** The picked colour, deepened until it reads on [background]. */
    private fun ink(colour: String, background: String): String {
        val page = Colors.parse(background) ?: 0xFFFFFFFF.toInt()
        val c = Colors.parse(colour) ?: return colour
        return Colors.toHex(PaletteModes.readable(c, page, 4.8, 0xFF000000.toInt()) or (0xFF shl 24))
    }

    private fun accentOf(dark: Palette): String =
        // A theme with a grey accent would make the light side look washed out.
        if (saturation(Colors.parse(dark.accent) ?: 0) < 0.15f) "#2A2D34" else dark.accent

    private fun saturation(argb: Int): Float {
        val r = (argb shr 16 and 0xFF) / 255f
        val g = (argb shr 8 and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        return if (max == 0f) 0f else (max - min) / max
    }

    /** Keyed by the family's name in the theme files. */
    val designs: Map<String, Design> = mapOf(
        "AyuDark" to Design(
            "Ayu", "Ayu's soft charcoal by night and paper white by day, with big colourful icons",
            badges = IconStyle.GRADIENT,
            light = { _ ->
                page(
                    background = "#FAFAFA", card = "#FFFFFF", bar = "#FAFAFA", text = "#3F454C", secondary = "#646B72",
                    line = "#E6E8EB", accent = "#1F78BC", accent2 = "#D9661A", accent3 = "#8A5CBE", folder = "#2E8FD6",
                    parts = mapOf(Part.TAB_SELECTED to "#D9661A", Part.TAB_MARKER to "#D9661A", Part.PATH_CURRENT to "#D9661A", Part.PROGRESS to "#8A5CBE"),
                )
            },
        ),
        "Dracula" to Design(
            "Dracula", "Dracula's deep blue-grey by night, its warm Alucard paper by day; pink or purple icons",
            badges = IconStyle.PLAIN,
            light = { dark ->
                val pink = dark.parts[Part.TAB_SELECTED]?.let { (Colors.parse(it) ?: 0) and 0xFFFFFF == 0xFF79C6 } ?: true
                val main = if (pink) "#A3144D" else "#644AC9"
                page(
                    background = "#FFFBEB", card = "#FFFFFF", bar = "#F5F0DC", text = "#1F1F1F", secondary = "#635D97",
                    line = "#E6E0C8", accent = "#14710A", accent2 = main, accent3 = "#644AC9", folder = main,
                    parts = mapOf(Part.TAB_SELECTED to main, Part.TAB_MARKER to main, Part.PATH_CURRENT to main, Part.PROGRESS to main, Part.SELECTED_ROW to "#EDE6CF"),
                )
            },
        ),
        "MZi" to Design(
            "Tiles", "Flat coloured square icons with one colour of your choice, white by day and near black by night",
            badges = IconStyle.FILLED,
            light = { dark ->
                val a = ink(dark.accent, "#FFFFFF")
                page(background = "#FFFFFF", card = "#F3F5F8", bar = "#FFFFFF", text = "#15171A", secondary = "#5B6270", line = "#E4E7EC", accent = a)
            },
        ),
        // True black is the point of it: it stays dark, made for OLED screens.
        "Pitched Black" to Design("Pitch Black", "True black for OLED screens, with bold icons in the colour you pick", badges = IconStyle.PLAIN),
    )
}

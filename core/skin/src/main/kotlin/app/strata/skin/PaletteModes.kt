package app.strata.skin

/**
 * Makes the missing mode of a theme that came with only one: a dark side for a light-only theme and a
 * light side for a dark-only one. The theme's own accent, folder and file-type colours are kept, moved
 * only as far as needed to stay easy to read on the new background, and its bars keep their colour.
 */
object PaletteModes {
    private const val DARK_PAGE = 0xFF121316.toInt()
    private const val DARK_CARD = 0xFF1D1E22.toInt()
    private const val LIGHT_PAGE = 0xFFFAFAFB.toInt()
    private const val LIGHT_CARD = 0xFFF0F1F4.toInt()
    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val BLACK = 0xFF000000.toInt()

    fun darkFrom(light: Palette): Palette {
        val accent = c(light.accent)
        val page = Colors.mix(DARK_PAGE, accent, 0.05f)
        val card = Colors.mix(DARK_CARD, accent, 0.07f)
        // Coloured bars (MiXplorer's blue or red bars) stay that colour, deepened; plain bars become cards.
        val lightBar = c(light.bar)
        val bar = if (saturation(lightBar) > 0.25f) toward(Colors.mix(lightBar, BLACK, 0.45f), page, 1.6, BLACK) else card
        val a = readable(accent, page, 4.5, WHITE)
        return light.copy(
            background = h(page), card = h(card), bar = h(bar),
            text = h(0xFFE6E7EA.toInt()), textSecondary = h(0xFFA8AAB0.toInt()),
            line = h(Colors.mix(page, WHITE, 0.14f)),
            accent = h(a), onAccent = h(Colors.onColor(a)),
            accent2 = h(readable(c(light.accent2), page, 3.0, WHITE)),
            accent3 = h(readable(c(light.accent3), page, 3.0, WHITE)),
            folder = h(readable(c(light.folder), page, 3.0, WHITE)),
            error = h(readable(c(light.error), page, 4.5, WHITE)),
            kindImage = kind(light.kindImage, page, WHITE), kindVideo = kind(light.kindVideo, page, WHITE),
            kindAudio = kind(light.kindAudio, page, WHITE), kindDocument = kind(light.kindDocument, page, WHITE),
            kindArchive = kind(light.kindArchive, page, WHITE), kindApp = kind(light.kindApp, page, WHITE),
            kindCode = kind(light.kindCode, page, WHITE), kindOther = kind(light.kindOther, page, WHITE),
            // Part colours were set for the light side; the dark side takes them from the colours above.
            parts = emptyMap(),
        )
    }

    fun lightFrom(dark: Palette): Palette {
        val accent = c(dark.accent)
        val page = Colors.mix(LIGHT_PAGE, accent, 0.03f)
        val card = Colors.mix(LIGHT_CARD, accent, 0.05f)
        val darkBar = c(dark.bar)
        val bar = if (saturation(darkBar) > 0.3f && Colors.luminance(darkBar) > 0.04) darkBar else card
        val a = readable(accent, page, 4.5, BLACK)
        return dark.copy(
            background = h(page), card = h(card), bar = h(bar),
            text = h(0xFF1B1C1F.toInt()), textSecondary = h(0xFF5A5D63.toInt()),
            line = h(Colors.mix(page, BLACK, 0.12f)),
            accent = h(a), onAccent = h(Colors.onColor(a)),
            accent2 = h(readable(c(dark.accent2), page, 3.0, BLACK)),
            accent3 = h(readable(c(dark.accent3), page, 3.0, BLACK)),
            folder = h(readable(c(dark.folder), page, 2.2, BLACK)),
            error = h(readable(c(dark.error), page, 4.5, BLACK)),
            kindImage = kind(dark.kindImage, page, BLACK), kindVideo = kind(dark.kindVideo, page, BLACK),
            kindAudio = kind(dark.kindAudio, page, BLACK), kindDocument = kind(dark.kindDocument, page, BLACK),
            kindArchive = kind(dark.kindArchive, page, BLACK), kindApp = kind(dark.kindApp, page, BLACK),
            kindCode = kind(dark.kindCode, page, BLACK), kindOther = kind(dark.kindOther, page, BLACK),
            parts = emptyMap(),
        )
    }

    /** The skin with both modes, making whichever one it lacks. */
    fun bothModes(skin: Skin): Skin = when {
        skin.light != null && skin.dark == null ->
            skin.copy(dark = ContrastCheck.fix(darkFrom(skin.light)), description = skin.description + ". Its dark mode is made to match")
        // A theme made only for the dark stays dark when the phone is light: a light side worked out from it
        // looked strange (Ayu, Dracula, Glass), and its icons were drawn for a dark page.
        skin.dark != null && skin.light == null ->
            skin.copy(description = skin.description + ". Dark only, as it was made")
        else -> skin
    }

    private fun kind(hex: String, page: Int, toward: Int) = h(readable(c(hex), page, 3.0, toward))

    /** [colour] moved toward [toward] (white on dark, black on light) until it reads at [ratio] on [page]. */
    internal fun readable(colour: Int, page: Int, ratio: Double, toward: Int): Int {
        var out = colour or (0xFF shl 24)
        var step = 0
        while (Colors.contrast(out, page) < ratio && step < 20) {
            out = Colors.mix(colour or (0xFF shl 24), toward, ++step * 0.05f)
        }
        return out
    }

    /** [colour] darkened toward [toward] until it stands apart from [page] by [ratio]. */
    private fun toward(colour: Int, page: Int, ratio: Double, toward: Int) = readable(colour, page, ratio, toward)

    private fun saturation(argb: Int): Float {
        val r = (argb shr 16 and 0xFF) / 255f
        val g = (argb shr 8 and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        return if (max == 0f) 0f else (max - min) / max
    }

    private fun c(hex: String) = Colors.parse(hex) ?: BLACK
    private fun h(argb: Int) = Colors.toHex(argb or (0xFF shl 24))
}

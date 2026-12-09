package app.strata.skin

import app.strata.motion.MotionChoice

/**
 * The choices on the Skins screen that overrule the skin in use, whichever skin that is.
 * Null (or [MotionChoice.SKIN]) means "as the skin says".
 */
data class Tweaks(
    val motion: MotionChoice = MotionChoice.SKIN,
    /** One font for titles and text. */
    val font: FontChoice? = null,
    /** The accent colour as "#RRGGBB". */
    val accent: String? = null,
    val iconSet: IconSet? = null,
    val iconStyle: IconStyle? = null,
    val iconShape: IconShape? = null,
    /** One colour for every folder, as "#RRGGBB". Single folders can still have their own. */
    val folder: String? = null,
) {
    /** How many of the choices differ from the skin's own. */
    val count: Int
        get() = listOf(
            motion != MotionChoice.SKIN, font != null, accent != null, iconSet != null, iconStyle != null, iconShape != null, folder != null,
        ).count { it }

    /** The skin with the font and icon choices laid over it. Motion and accent are applied by [SkinTheme]. */
    fun applyTo(skin: Skin): Skin {
        if (font == null && iconSet == null && iconStyle == null && iconShape == null) return skin
        return skin.copy(
            type = if (font == null) skin.type else skin.type.copy(titleFont = font, bodyFont = font),
            layout = skin.layout.copy(
                iconSet = iconSet ?: skin.layout.iconSet,
                iconStyle = iconStyle ?: skin.layout.iconStyle,
                iconShape = iconShape ?: skin.layout.iconShape,
            ),
        )
    }
}

/** Fixed accent colours by name (Lede's list). */
val NamedColours: List<Pair<String, String>> = listOf(
    "Blue" to "#2196F3", "Indigo" to "#3F51B5", "Purple" to "#9C27B0", "Pink" to "#E91E63",
    "Red" to "#F44336", "Orange" to "#FF9800", "Yellow" to "#FFEB3B", "Lime" to "#CDDC39",
    "Green" to "#4CAF50", "Cyan" to "#00BCD4",
)

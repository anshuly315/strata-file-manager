package app.strata.skin

import app.strata.motion.MotionChoice
import kotlin.math.roundToInt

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
    /** How round every corner is, as a share of the skin's own (0 square .. 2 twice as round). Null: the skin's. */
    val corners: Float? = null,
    /** Dark skins use true black behind everything, for OLED screens. */
    val trueBlack: Boolean = false,
    /** Colours come from the wallpaper (Android 12 and newer), whichever skin is in use. */
    val wallpaper: Boolean = false,
) {
    /** How many of the choices differ from the skin's own. */
    val count: Int
        get() = listOf(
            motion != MotionChoice.SKIN, font != null, accent != null, iconSet != null, iconStyle != null, iconShape != null, folder != null,
            corners != null, trueBlack, wallpaper,
        ).count { it }

    /** The skin with the font and icon choices laid over it. Motion and accent are applied by [SkinTheme]. */
    fun applyTo(skin: Skin): Skin {
        if (font == null && iconSet == null && iconStyle == null && iconShape == null && corners == null && !wallpaper) return skin
        val k = corners
        return skin.copy(
            dynamicColor = skin.dynamicColor || wallpaper,
            shape = if (k == null) skin.shape else skin.shape.let {
                fun r(v: Int) = (v * k).roundToInt().coerceIn(0, 40)
                it.copy(card = r(it.card), thumbnail = r(it.thumbnail), dialog = r(it.dialog), button = r(it.button))
            },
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

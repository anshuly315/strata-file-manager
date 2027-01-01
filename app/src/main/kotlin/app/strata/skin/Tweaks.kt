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
    /**
     * How round every corner is: 0 square, 1 as the skin draws them, 2 as round as they go. Below 1 the
     * skin's corners shrink; above 1 they head toward fully round ones, so even a square skin can round up.
     */
    val corners: Float? = null,
    /** Dark skins use true black behind everything, for OLED screens. */
    val trueBlack: Boolean = false,
    /** Colours come from the wallpaper (Android 12 and newer), whichever skin is in use. */
    val wallpaper: Boolean = false,
    /** For glass skins: 0 clearest, 1 as the skin makes it, 2 most frosted. */
    val glass: Float? = null,
    val progress: ProgressBars? = null,
) {
    /** How many of the choices differ from the skin's own. */
    val count: Int
        get() = listOf(
            motion != MotionChoice.SKIN, font != null, accent != null, iconSet != null, iconStyle != null, iconShape != null, folder != null,
            corners != null, trueBlack, wallpaper, glass != null, progress != null,
        ).count { it }

    /** The skin with the font and icon choices laid over it. Motion and accent are applied by [SkinTheme]. */
    fun applyTo(skin: Skin): Skin {
        if (font == null && iconSet == null && iconStyle == null && iconShape == null && corners == null && !wallpaper && glass == null && progress == null) return skin
        val k = corners
        val g = glass
        return skin.copy(
            glass = if (g == null) skin.glass else skin.glass.let {
                // Below 1 the blur and frost thin out toward clear glass; above 1 they thicken toward milky.
                if (g <= 1f) {
                    it.copy(blur = it.blur * (0.25f + 0.75f * g), frost = it.frost * (0.35f + 0.65f * g))
                } else {
                    it.copy(blur = it.blur * (1f + 1.4f * (g - 1f)), frost = it.frost + (maxOf(0.7f, it.frost) - it.frost) * (g - 1f))
                }
            },
            dynamicColor = skin.dynamicColor || wallpaper,
            shape = if (k == null) skin.shape else skin.shape.let {
                fun r(v: Int, round: Int) = (if (k <= 1f) v * k else v + (maxOf(round, v) - v) * (k - 1f)).roundToInt()
                it.copy(card = r(it.card, 28), thumbnail = r(it.thumbnail, 18), dialog = r(it.dialog, 36), button = r(it.button, 28))
            },
            type = if (font == null) skin.type else skin.type.copy(titleFont = font, bodyFont = font),
            layout = skin.layout.copy(
                iconSet = iconSet ?: skin.layout.iconSet,
                iconStyle = iconStyle ?: skin.layout.iconStyle,
                iconShape = iconShape ?: skin.layout.iconShape,
                progress = progress ?: skin.layout.progress,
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

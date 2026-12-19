package app.strata.skin

import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** How a skin made from one colour uses it, after Material's colour styles. */
enum class SeedStyle(val label: String, val note: String) {
    TONAL("Calm", "Soft colour on the accent, the rest faintly tinted"),
    VIBRANT("Vivid", "A strong accent and clearly tinted cards"),
    EXPRESSIVE("Playful", "Second and third colours from around the colour wheel"),
    FIDELITY("True", "The accent is exactly the colour picked"),
    MONOCHROME("Grey", "No colour at all: shades of grey"),
}

/** How far text stands out from the background. */
enum class SeedContrast(val label: String) { STANDARD("Standard"), MEDIUM("Medium"), HIGH("High") }

/**
 * Makes a whole skin, light and dark, from one colour. Works in OKLCH, where equal lightness looks
 * equally bright whatever the hue, so a yellow and a blue seed give equally readable skins.
 */
object SeedSkins {

    fun make(seedHex: String, style: SeedStyle, contrast: SeedContrast, name: String? = null): Skin {
        val seed = Colors.parse(seedHex) ?: throw IllegalArgumentException("Not a colour: $seedHex")
        val (_, seedC, hue) = toOklch(seed)
        val hex = Colors.toHex(seed).uppercase()
        return Skin(
            id = "seed-${hex.removePrefix("#").lowercase()}-${style.name.lowercase()}-${contrast.name.lowercase()}",
            name = name ?: "${style.label} ${hex}",
            description = "Made from $hex: ${style.note.replaceFirstChar { it.lowercase() }}",
            light = palette(seed, seedC, hue, style, contrast, dark = false),
            dark = palette(seed, seedC, hue, style, contrast, dark = true),
        )
    }

    private fun palette(seed: Int, seedC: Double, hue: Double, style: SeedStyle, contrast: SeedContrast, dark: Boolean): Palette {
        val surfaceC = when (style) {
            SeedStyle.MONOCHROME -> 0.0
            SeedStyle.VIBRANT -> 0.03
            SeedStyle.EXPRESSIVE -> 0.02
            else -> 0.012
        }.coerceAtMost(seedC)
        val accentC = when (style) {
            SeedStyle.MONOCHROME -> 0.0
            SeedStyle.VIBRANT -> maxOf(seedC, 0.17)
            SeedStyle.EXPRESSIVE -> maxOf(seedC, 0.14)
            SeedStyle.TONAL -> seedC.coerceAtMost(0.12)
            SeedStyle.FIDELITY -> seedC
        }
        val step = contrast.ordinal
        fun c(l: Double, ch: Double, h: Double = hue) = Colors.toHex(fromOklch(l, ch, h))

        val background = if (dark) c(0.16, surfaceC) else c(0.985, surfaceC * 0.6)
        val bgInt = Colors.parse(background)!!
        val accentInt = when {
            style == SeedStyle.FIDELITY -> Colors.ensureContrast(seed, bgInt, 3.0)
            style == SeedStyle.MONOCHROME -> fromOklch(if (dark) 0.85 else 0.3, 0.0, hue)
            else -> fromOklch(if (dark) 0.78 else 0.5, accentC, hue)
        }
        val turn2 = if (style == SeedStyle.EXPRESSIVE) 60.0 else 0.0
        val turn3 = if (style == SeedStyle.EXPRESSIVE) 120.0 else 60.0
        val sideC = if (style == SeedStyle.EXPRESSIVE) accentC else accentC * 0.45
        val sideL = if (dark) 0.8 else 0.5
        fun kind(h: Double, ch: Double = 0.14) = c(if (dark) 0.76 else 0.56, if (style == SeedStyle.MONOCHROME) 0.0 else ch, h)
        return Palette(
            background = background,
            card = if (dark) c(0.21, surfaceC) else c(0.955, surfaceC),
            bar = if (dark) c(0.19, surfaceC) else c(0.94, surfaceC),
            text = if (dark) c(listOf(0.93, 0.97, 1.0)[step], 0.005) else c(listOf(0.22, 0.15, 0.08)[step], 0.01),
            textSecondary = if (dark) c(listOf(0.76, 0.84, 0.9)[step], 0.01) else c(listOf(0.45, 0.35, 0.25)[step], 0.015),
            line = if (dark) c(listOf(0.36, 0.45, 0.55)[step], surfaceC) else c(listOf(0.85, 0.75, 0.6)[step], surfaceC),
            accent = Colors.toHex(accentInt),
            onAccent = Colors.toHex(Colors.onColor(accentInt)),
            accent2 = c(sideL, sideC, hue + turn2),
            accent3 = c(sideL, sideC, hue + turn3),
            folder = Colors.toHex(accentInt),
            error = if (dark) "#F2B8B5" else "#B3261E",
            kindImage = kind(145.0), kindVideo = kind(25.0), kindAudio = kind(310.0), kindDocument = kind(255.0),
            kindArchive = kind(65.0), kindApp = kind(195.0), kindCode = kind(45.0, 0.05), kindOther = kind(240.0, 0.03),
        )
    }

    // ---- OKLCH (Björn Ottosson's OKLab, in polar form) ----

    private fun toLinear(v: Int): Double {
        val x = v / 255.0
        return if (x <= 0.04045) x / 12.92 else ((x + 0.055) / 1.055).pow(2.4)
    }

    private fun fromLinear(x: Double): Double =
        if (x <= 0.0031308) 12.92 * x else 1.055 * x.pow(1 / 2.4) - 0.055

    /** Lightness 0..1, chroma, hue in degrees. */
    fun toOklch(argb: Int): Triple<Double, Double, Double> {
        val r = toLinear(argb shr 16 and 0xFF)
        val g = toLinear(argb shr 8 and 0xFF)
        val b = toLinear(argb and 0xFF)
        val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
        val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
        val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
        val lab = Triple(
            0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
            1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
            0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s,
        )
        val hue = Math.toDegrees(atan2(lab.third, lab.second)).let { if (it < 0) it + 360 else it }
        return Triple(lab.first, hypot(lab.second, lab.third), hue)
    }

    /** The colour at this lightness, chroma and hue; chroma is lowered until it fits in sRGB. */
    fun fromOklch(lightness: Double, chroma: Double, hue: Double): Int {
        var c = chroma
        while (true) {
            val rgb = rgbOf(lightness, c, hue)
            if (rgb != null || c <= 0.0) return rgb ?: rgbOf(lightness, 0.0, hue, clamp = true)!!
            c -= 0.005
        }
    }

    private fun rgbOf(lightness: Double, chroma: Double, hue: Double, clamp: Boolean = false): Int? {
        val a = chroma * cos(Math.toRadians(hue))
        val bb = chroma * sin(Math.toRadians(hue))
        val l = (lightness + 0.3963377774 * a + 0.2158037573 * bb).pow(3)
        val m = (lightness - 0.1055613458 * a - 0.0638541728 * bb).pow(3)
        val s = (lightness - 0.0894841775 * a - 1.2914855480 * bb).pow(3)
        val lin = doubleArrayOf(
            4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
            -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
            -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s,
        )
        val eps = 1e-4
        if (!clamp && lin.any { it < -eps || it > 1 + eps }) return null
        val ch = lin.map { (fromLinear(it.coerceIn(0.0, 1.0)) * 255).roundToInt().coerceIn(0, 255) }
        return (0xFF shl 24) or (ch[0] shl 16) or (ch[1] shl 8) or ch[2]
    }
}

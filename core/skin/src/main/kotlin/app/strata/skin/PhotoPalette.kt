package app.strata.skin

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Makes a skin's colours from the pixels of a photo: its strongest hues become the accents. */
object PhotoPalette {
    private const val BUCKETS = 18

    /** The three strongest hues in [pixels] (ARGB), most dominant first, as opaque colours. */
    fun accents(pixels: IntArray): List<Int> {
        val weight = FloatArray(BUCKETS)
        val hueSum = FloatArray(BUCKETS)
        val satSum = FloatArray(BUCKETS)
        val valSum = FloatArray(BUCKETS)
        val hsv = FloatArray(3)
        for (pixel in pixels) {
            if (pixel ushr 24 < 128) continue
            toHsv(pixel, hsv)
            // Greys, near-black and blown-out pixels say nothing about the photo's colours.
            if (hsv[1] < 0.22f || hsv[2] < 0.2f) continue
            val b = (hsv[0] / 360f * BUCKETS).toInt().coerceIn(0, BUCKETS - 1)
            val w = hsv[1] * hsv[2]
            weight[b] += w
            hueSum[b] += hsv[0] * w
            satSum[b] += hsv[1] * w
            valSum[b] += hsv[2] * w
        }
        val picked = ArrayList<Int>()
        val order = (0 until BUCKETS).filter { weight[it] > 0f }.sortedByDescending { weight[it] }
        for (b in order) {
            // Skip hues that sit next to one already taken, so the accents differ.
            if (picked.any { circular(it, b) < 2 }) continue
            picked += b
            if (picked.size == 3) break
        }
        return picked.map { b ->
            fromHsv(hueSum[b] / weight[b], (satSum[b] / weight[b]).coerceIn(0.45f, 0.9f), (valSum[b] / weight[b]).coerceIn(0.55f, 0.95f))
        }
    }

    /** A palette built around the photo's colours, readable in the given mode. */
    fun from(pixels: IntArray, dark: Boolean): Palette {
        val found = accents(pixels)
        val first = found.getOrElse(0) { 0xFF5B7FD6.toInt() }
        val hsv = FloatArray(3)
        toHsv(first, hsv)
        val hue = hsv[0]
        val second = found.getOrElse(1) { fromHsv((hue + 40f) % 360f, 0.5f, 0.8f) }
        val third = found.getOrElse(2) { fromHsv((hue + 320f) % 360f, 0.5f, 0.8f) }
        val base = if (dark) {
            Palette(
                background = hex(fromHsv(hue, 0.30f, 0.09f)), card = hex(fromHsv(hue, 0.28f, 0.16f)), bar = hex(fromHsv(hue, 0.30f, 0.12f)),
                text = hex(fromHsv(hue, 0.04f, 0.96f)), textSecondary = hex(fromHsv(hue, 0.10f, 0.78f)), line = hex(fromHsv(hue, 0.25f, 0.30f)),
                accent = hex(lighten(first, 0.25f)), onAccent = "#000000", accent2 = hex(lighten(second, 0.25f)), accent3 = hex(lighten(third, 0.25f)),
                folder = hex(lighten(first, 0.25f)), error = "#F2B8B5",
                kindImage = "#81C784", kindVideo = "#EF9A9A", kindAudio = "#CE93D8", kindDocument = "#90CAF9",
                kindArchive = "#FFCC80", kindApp = "#80DEEA", kindCode = "#BCAAA4", kindOther = "#B0BEC5",
            )
        } else {
            Palette(
                background = hex(fromHsv(hue, 0.04f, 0.985f)), card = hex(fromHsv(hue, 0.08f, 0.95f)), bar = hex(fromHsv(hue, 0.10f, 0.93f)),
                text = hex(fromHsv(hue, 0.30f, 0.13f)), textSecondary = hex(fromHsv(hue, 0.20f, 0.34f)), line = hex(fromHsv(hue, 0.12f, 0.80f)),
                accent = hex(darken(first, 0.2f)), onAccent = "#FFFFFF", accent2 = hex(darken(second, 0.2f)), accent3 = hex(darken(third, 0.2f)),
                folder = hex(darken(first, 0.2f)),
            )
        }
        val fixed = ContrastCheck.fix(base)
        // The folder colour follows the accent after it has been nudged for contrast.
        return fixed.copy(folder = fixed.accent, onAccent = hex(Colors.onColor(Colors.parse(fixed.accent) ?: 0)))
    }

    private fun circular(a: Int, b: Int): Int = min(abs(a - b), BUCKETS - abs(a - b))

    private fun lighten(c: Int, by: Float) = Colors.mix(c, 0xFFFFFFFF.toInt(), by)
    private fun darken(c: Int, by: Float) = Colors.mix(c, 0xFF000000.toInt(), by)
    private fun hex(c: Int) = Colors.toHex(c)

    /** Hue 0..360, saturation and value 0..1. */
    fun toHsv(argb: Int, out: FloatArray) {
        val r = (argb shr 16 and 0xFF) / 255f
        val g = (argb shr 8 and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        val hi = max(r, max(g, b))
        val lo = min(r, min(g, b))
        val d = hi - lo
        val h = when {
            d == 0f -> 0f
            hi == r -> 60f * (((g - b) / d) % 6f)
            hi == g -> 60f * ((b - r) / d + 2f)
            else -> 60f * ((r - g) / d + 4f)
        }
        out[0] = if (h < 0f) h + 360f else h
        out[1] = if (hi == 0f) 0f else d / hi
        out[2] = hi
    }

    fun fromHsv(h: Float, s: Float, v: Float): Int {
        val c = v * s
        val x = c * (1f - abs((h / 60f) % 2f - 1f))
        val m = v - c
        val (r, g, b) = when ((h / 60f).toInt().mod(6)) {
            0 -> Triple(c, x, 0f)
            1 -> Triple(x, c, 0f)
            2 -> Triple(0f, c, x)
            3 -> Triple(0f, x, c)
            4 -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        fun ch(f: Float) = ((f + m) * 255f + 0.5f).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (ch(r) shl 16) or (ch(g) shl 8) or ch(b)
    }
}

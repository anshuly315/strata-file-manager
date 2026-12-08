package app.strata.skin

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** Colour maths on ARGB ints, kept free of Android so it can be unit tested. */
object Colors {
    /** "#RGB", "#RRGGBB" or "#AARRGGBB" to ARGB, or null if malformed. */
    fun parse(text: String): Int? {
        val hex = text.trim().removePrefix("#")
        if (!hex.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null
        return when (hex.length) {
            3 -> (0xFF000000 or hex.map { "$it$it" }.joinToString("").toLong(16)).toInt()
            6 -> (0xFF000000 or hex.toLong(16)).toInt()
            8 -> hex.toLong(16).toInt()
            else -> null
        }
    }

    fun toHex(argb: Int): String {
        val a = argb ushr 24
        val rgb = argb and 0xFFFFFF
        return if (a == 0xFF) "#%06X".format(rgb) else "#%02X%06X".format(a, rgb)
    }

    /** WCAG relative luminance, 0 (black) to 1 (white). Alpha is ignored. */
    fun luminance(argb: Int): Double {
        fun channel(v: Int): Double {
            val c = v / 255.0
            return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(argb shr 16 and 0xFF) +
            0.7152 * channel(argb shr 8 and 0xFF) +
            0.0722 * channel(argb and 0xFF)
    }

    /** WCAG contrast ratio, 1.0 to 21.0. */
    fun contrast(a: Int, b: Int): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    /** Mixes [amount] (0..1) of [b] into [a]; the result is opaque. */
    fun mix(a: Int, b: Int, amount: Float): Int {
        val t = amount.coerceIn(0f, 1f)
        fun ch(shift: Int): Int {
            val x = a shr shift and 0xFF
            val y = b shr shift and 0xFF
            return (x + (y - x) * t + 0.5f).toInt().coerceIn(0, 255)
        }
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    /** Black or white, whichever reads better on [background]. */
    fun onColor(background: Int): Int {
        val black = 0xFF000000.toInt()
        val white = 0xFFFFFFFF.toInt()
        return if (contrast(black, background) >= contrast(white, background)) black else white
    }

    fun withAlpha(argb: Int, alpha: Float): Int =
        ((alpha.coerceIn(0f, 1f) * 255 + 0.5f).toInt() shl 24) or (argb and 0xFFFFFF)

    /**
     * Nudges [foreground] toward black or white until it reaches [target] contrast
     * on [background]. Returns it unchanged if it already passes.
     */
    fun ensureContrast(foreground: Int, background: Int, target: Double = 4.5): Int {
        if (contrast(foreground, background) >= target) return foreground
        val towards = if (luminance(background) > 0.5) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        var lo = 0f
        var hi = 1f
        repeat(12) {
            val mid = (lo + hi) / 2
            if (contrast(mix(foreground, towards, mid), background) >= target) hi = mid else lo = mid
        }
        return mix(foreground, towards, hi)
    }
}

data class ContrastIssue(val what: String, val ratio: Double, val needed: Double)

object ContrastCheck {
    /** Text pairs that fall below WCAG AA for one palette. */
    fun issues(p: Palette): List<ContrastIssue> {
        fun c(s: String) = Colors.parse(s) ?: 0
        val pairs = listOf(
            Triple("Text on background", c(p.text), c(p.background)) to 4.5,
            Triple("Text on cards", c(p.text), c(p.card)) to 4.5,
            Triple("Secondary text on background", c(p.textSecondary), c(p.background)) to 4.5,
            Triple("Secondary text on cards", c(p.textSecondary), c(p.card)) to 4.5,
            Triple("Text on accent", c(p.onAccent), c(p.accent)) to 4.5,
            Triple("Accent on background", c(p.accent), c(p.background)) to 3.0,
            Triple("Error text on cards", c(p.error), c(p.card)) to 4.5,
        )
        return pairs.mapNotNull { (t, need) ->
            val ratio = Colors.contrast(t.second, t.third)
            if (ratio < need) ContrastIssue(t.first, ratio, need) else null
        }
    }

    /** Returns a palette whose text colours pass AA against their surfaces. */
    fun fix(p: Palette): Palette {
        fun c(s: String) = Colors.parse(s) ?: 0
        val bg = c(p.background)
        val card = c(p.card)
        // Fix against whichever surface is harder to read on.
        fun onBoth(fg: Int, target: Double): String {
            val worst = if (Colors.contrast(fg, bg) < Colors.contrast(fg, card)) bg else card
            var out = Colors.ensureContrast(fg, worst, target)
            out = Colors.ensureContrast(out, if (worst == bg) card else bg, target)
            return Colors.toHex(out)
        }
        val accent = Colors.ensureContrast(c(p.accent), bg, 3.0)
        return p.copy(
            text = onBoth(c(p.text), 4.5),
            textSecondary = onBoth(c(p.textSecondary), 4.5),
            accent = Colors.toHex(accent),
            onAccent = Colors.toHex(Colors.ensureContrast(c(p.onAccent), accent, 4.5)),
            error = Colors.toHex(Colors.ensureContrast(c(p.error), card, 4.5)),
        )
    }
}

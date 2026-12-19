package app.strata.skin

import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class ReadabilityTest {
    private fun c(s: String) = Colors.parse(s) ?: 0

    /** Every skin, light and dark, reads well once repaired, however it was drawn. */
    @Test fun everySkinReadsAfterRepair() {
        val bad = StringBuilder()
        for (skin in BuiltInSkins.all) {
            for ((mode, p) in listOf("light" to skin.light, "dark" to skin.dark)) {
                if (p == null) continue
                val dark = mode == "dark"
                val parts = HashMap(p.parts.mapValues { c(it.value) })
                // As the app draws it: an accent title bar carries the accent's own text colour.
                val accentBar = skin.bars.accentTitle && skin.style != SkinStyle.GLASS
                if (accentBar) parts.putIfAbsent(Part.BAR_TEXT, c(p.onAccent))
                val fixed = Readability.repair(
                    skin,
                    Readability.Set(c(p.background), c(p.card), if (accentBar) c(p.accent) else c(p.bar), c(p.text), c(p.textSecondary), c(p.accent), c(p.onAccent), parts),
                    dark,
                )
                val after = p.copy(
                    text = Colors.toHex(fixed.text), textSecondary = Colors.toHex(fixed.textSecondary),
                    accent = Colors.toHex(fixed.accent), onAccent = Colors.toHex(fixed.onAccent),
                    parts = fixed.parts.mapValues { Colors.toHex(it.value) },
                )
                val issues = Readability.issues(skin, after, dark)
                if (issues.isNotEmpty()) bad.append("${skin.name} ($mode): " + issues.joinToString { "${it.what} %.2f".format(it.ratio) } + "\n")
            }
        }
        if (bad.isNotEmpty()) fail(bad.toString())
    }

    /** Colours that already read well are left exactly as they are. */
    @Test fun goodColoursAreKept() {
        val p = BuiltInSkins.slate.light!!
        val set = Readability.Set(c(p.background), c(p.card), c(p.bar), c(p.text), c(p.textSecondary), c(p.accent), c(p.onAccent), emptyMap())
        val fixed = Readability.repair(BuiltInSkins.slate, set, false)
        assertEquals(set.text, fixed.text)
        assertEquals(set.textSecondary, fixed.textSecondary)
        assertEquals(set.accent, fixed.accent)
    }
}

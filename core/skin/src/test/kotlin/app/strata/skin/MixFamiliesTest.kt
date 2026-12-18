package app.strata.skin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class MixFamiliesTest {
    private fun t(stem: String, title: String, light: Boolean, folder: String, colours: String = stem) =
        MitTheme(stem, title, light, folder, colours)

    private val phone = listOf(
        t("Windows Fluent Design", "Windows Fluent Design", true, "df"),
        t("Windows Explorer Fluent Black", "Windows Explorer Fluent Black", false, "df"),
        t("Mix White", "Mix White", true, "e3"),
        t("Mix black", "Mix Black", false, "e3"),
        t("dracula-pink", "Dracula", false, "b6"),
        t("dracula-purple", "Dracula Purple", false, "63"),
        t("AyuDark", "AyuDark", false, "be"),
        t("Win.eXplorer", "Win.eXplorer", true, "d5"),
        t("MZi Blue v2", "MZi Blue v2", false, "6f"),
        t("MZi Pink v2", "MZi Pink v2", false, "6f"),
        t("MZi Red v2", "MZi Red v2", false, "6f"),
        t("MiX-DJs-Glass-Blue-v4.0", "Glass Blue Theme", false, "0c"),
        t("MiX-DJs-Glass-Blue-NoOuline-v4.0", "Glass Blue Theme", false, "0c", colours = "MiX-DJs-Glass-Blue-v4.0"),
        t("MiX-DJs-Glass-HoloBlue-v4.0", "Glass Holo Blue Theme", false, "0c"),
        t("MiX-DJs-GlassTheme-v4.0", "Glass Theme", false, "0c"),
        t("MiX-DJs-PitchedBlack-Blue-v4.0", "Pitch Black Blue Theme", false, "0c"),
        t("MiX-DJs-PitchBlack-CodeRed-v4.0", "CodeRed Black Theme", false, "0c"),
        t("MiX-DJs-PitchedBlackTheme-v4.0", "Pitched Black Theme", false, "0c"),
    )

    private val families = MixFamilies.group(phone).associateBy { it.name }

    @Test
    fun lightAndDarkFilesBecomeOneTheme() {
        val fluent = families["Windows Fluent Design"]!!
        assertEquals(1, fluent.variants.size)
        assertEquals("Windows Explorer Fluent Black", fluent.variants[0].dark?.stem)
        val mix = families["Mix"]!!
        assertEquals("Mix White", mix.variants.single().light?.stem)
        assertEquals("Mix black", mix.variants.single().dark?.stem)
    }

    @Test
    fun colourFilesBecomeChoicesOfOneTheme() {
        val dracula = families["Dracula"]!!
        assertEquals(listOf("Pink", "Purple"), dracula.variants.map { it.label })
        assertEquals(listOf("Blue", "Pink", "Red"), families["MZi"]!!.variants.map { it.label })
        val glass = families["Glass"]!!
        assertEquals(setOf("Blue", "Holo Blue", "Original"), glass.variants.map { it.label }.toSet())
        val black = families["Pitched Black"]!!
        assertEquals(setOf("Blue", "Code Red", "Original"), black.variants.map { it.label }.toSet())
    }

    @Test
    fun loneThemesStayAlone() {
        assertEquals(1, families["AyuDark"]!!.variants.size)
        assertEquals(1, families["Win.eXplorer"]!!.variants.size)
        assertEquals(families.keys.toString(), 8, families.size)
    }
}

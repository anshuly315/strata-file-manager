@file:OptIn(ExperimentalTextApi::class)

package app.strata.skin

import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import app.strata.R

/*
 * The fonts that ship with the app. The font files and the way the families are built come from Lede
 * (https://github.com/anshuly315/Lede, GPL-3.0), brief/ui/Type.kt, which grew out of Brief You and
 * Read You. Every font is under the SIL Open Font License (see assets/licenses/fonts-OFL.txt).
 *
 * Most are variable fonts (any weight from 400 to 700); Atkinson Hyperlegible, Poppins and Vollkorn
 * have one cut, so bold text is drawn by Android.
 */

/** Google Sans Flex's roundness axis: 0 is square-cornered, 100 is fully rounded. */
private fun roundness(value: Float) = FontVariation.Setting("ROND", value)

/** Google Sans Flex at the given [round]ness, with regular, medium, semibold and bold. */
private fun googleSansFlex(round: Float): FontFamily =
    FontFamily(
        listOf(400, 500, 600, 700).map {
            Font(
                R.font.google_sans_flex,
                weight = FontWeight(it),
                variationSettings = FontVariation.Settings(roundness(round), FontVariation.weight(it)),
            )
        },
    )

private fun variableFamily(res: Int): FontFamily =
    FontFamily(
        listOf(400, 500, 600, 700).map {
            Font(res, weight = FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it)))
        },
    )

private fun singleFamily(res: Int): FontFamily = FontFamily(Font(res))

private val families = HashMap<FontChoice, FontFamily>()

/** The font family for a choice, built once and kept. */
fun FontChoice.family(): FontFamily = synchronized(families) {
    families.getOrPut(this) {
        when (this) {
            FontChoice.SYSTEM -> FontFamily.Default
            FontChoice.SANS -> FontFamily.SansSerif
            FontChoice.SERIF -> FontFamily.Serif
            FontChoice.MONO -> FontFamily.Monospace
            FontChoice.GOOGLE_SANS -> googleSansFlex(round = 100f)
            FontChoice.INTER -> variableFamily(R.font.inter)
            FontChoice.MANROPE -> variableFamily(R.font.manrope)
            FontChoice.NUNITO_SANS -> variableFamily(R.font.nunito_sans)
            FontChoice.POPPINS -> singleFamily(R.font.poppins)
            FontChoice.JOST -> variableFamily(R.font.jost)
            FontChoice.LEXEND -> variableFamily(R.font.lexend)
            FontChoice.ATKINSON -> singleFamily(R.font.atkinson_hyperlegible)
            FontChoice.LORA -> variableFamily(R.font.lora)
            FontChoice.LITERATA -> variableFamily(R.font.literata)
            FontChoice.NEWSREADER -> variableFamily(R.font.newsreader)
            FontChoice.VOLLKORN -> singleFamily(R.font.vollkorn)
        }
    }
}

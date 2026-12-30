package app.strata.tools

import android.graphics.Typeface
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.strata.skin.LocalSkin
import app.strata.skin.skinCard
import app.strata.vfs.FontFacts
import app.strata.vfs.Paths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private class OpenFont(val family: FontFamily, val facts: FontFacts?)

/** Shows a font file: what it says about itself, and words set in it at several sizes. */
@Composable
fun FontScreen(path: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val colors = LocalSkin.current.colors
    var problem by remember(path) { mutableStateOf<String?>(null) }
    val font by produceState<OpenFont?>(null, path) {
        value = withContext(Dispatchers.IO) {
            try {
                val file = localFile(context, path).file
                // Only the tables at the start are needed for the facts, but they can sit anywhere, so the file is read whole up to a limit.
                val facts = if (file.length() <= 64L * 1024 * 1024) FontFacts.read(file.readBytes()) else null
                val typeface = Typeface.createFromFile(file)
                if (typeface == null || typeface == Typeface.DEFAULT) throw IllegalArgumentException("Android can't use this font")
                OpenFont(FontFamily(typeface), facts)
            } catch (e: Throwable) {
                problem = "This font can't be shown: ${e.message ?: "Android can't read it"}"
                null
            }
        }
    }
    var sample by rememberSaveable { mutableStateOf("") }
    val f = font
    ViewerScaffold(
        title = f?.facts?.fullName ?: Paths.name(path),
        subtitle = f?.facts?.let { listOfNotNull(it.kind, if (it.glyphs > 0) "${it.glyphs} glyphs" else null).joinToString("  ·  ") },
        onBack = onBack,
    ) {
        when {
            problem != null -> ToolMessage(problem!!)
            f == null -> ToolMessage("Opening…")
            else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                OutlinedTextField(
                    value = sample, onValueChange = { sample = it }, singleLine = true,
                    placeholder = { Text("Try your own words") }, modifier = Modifier.fillMaxWidth(),
                )
                val words = sample.ifBlank { "The quick brown fox jumps over the lazy dog" }
                for (size in listOf(14, 20, 28, 40, 56)) {
                    Text("$size", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary, modifier = Modifier.padding(top = 14.dp))
                    Text(words, fontFamily = f.family, fontSize = size.sp, lineHeight = (size * 1.25f).sp)
                }
                if (sample.isBlank()) {
                    Text(
                        "ABCDEFGHIJKLMNOPQRSTUVWXYZ\nabcdefghijklmnopqrstuvwxyz\n0123456789  . , ; : ! ? @ # % & * ( ) [ ] { } + − = / \\ \" ' ₹ $ €",
                        fontFamily = f.family, fontSize = 22.sp, lineHeight = 32.sp, modifier = Modifier.padding(top = 20.dp), // look: a specimen of the font
                    )
                }
                HorizontalDivider(Modifier.padding(vertical = 20.dp))
                val facts = f.facts
                if (facts == null) {
                    Text("The file's own details can't be read.", color = colors.textSecondary)
                } else {
                    SelectionContainer {
                        Column(Modifier.fillMaxWidth().skinCard().padding(16.dp)) {
                            for ((label, value) in listOf(
                                "Family" to facts.family, "Style" to facts.style, "Version" to facts.version,
                                "Name for programs" to facts.postScriptName, "Kind" to facts.kind,
                                "Glyphs" to facts.glyphs.takeIf { it > 0 }?.toString(),
                                "Fonts in this file" to facts.fontsInFile.takeIf { it > 1 }?.let { "$it (the first is shown)" },
                                "Made by" to facts.maker, "Designer" to facts.designer, "Copyright" to facts.copyright, "Licence" to facts.licence,
                            )) {
                                if (value.isNullOrBlank()) continue
                                Row(Modifier.padding(vertical = 4.dp)) {
                                    Text(label, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, modifier = Modifier.width(120.dp))
                                    Text(value.take(600), style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

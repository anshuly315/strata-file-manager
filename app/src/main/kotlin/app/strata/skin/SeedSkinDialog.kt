package app.strata.skin

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Seed colours offered as dots, beyond the accent list: a few softer and darker ones. */
private val SeedChoices: List<Pair<String, String>> = NamedColours + listOf(
    "Teal" to "#009688", "Brown" to "#795548", "Slate" to "#607D8B", "Navy" to "#1A237E", "Wine" to "#880E4F",
)

/**
 * Makes a skin from one colour: pick the colour (or take the wallpaper's), a style and how strong the
 * contrast is, see it, and keep it. [onMake] gets the finished skin.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SeedSkinDialog(onDismiss: () -> Unit, onMake: (Skin) -> Unit) {
    val context = LocalContext.current
    val colors = LocalSkin.current.colors
    val resources = androidx.compose.ui.platform.LocalResources.current
    val wallpaperHex = remember(resources) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { Colors.toHex(resources.getColor(android.R.color.system_accent1_500, context.theme)) }.getOrNull()
        } else null
    }
    var seed by rememberSaveable { mutableStateOf(wallpaperHex ?: "#2196F3") }
    var typed by rememberSaveable { mutableStateOf(seed) }
    var style by rememberSaveable { mutableStateOf(SeedStyle.TONAL) }
    var contrast by rememberSaveable { mutableStateOf(SeedContrast.STANDARD) }
    var dark by rememberSaveable { mutableStateOf(false) }
    val skin = remember(seed, style, contrast) { runCatching { SeedSkins.make(seed, style, contrast) }.getOrNull() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("A skin from one colour") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Colour", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (wallpaperHex != null) {
                        FilterChip(
                            selected = seed.equals(wallpaperHex, ignoreCase = true),
                            onClick = { seed = wallpaperHex; typed = wallpaperHex },
                            label = { Text("Wallpaper") },
                        )
                    }
                    for ((name, hex) in SeedChoices) {
                        val picked = seed.equals(hex, ignoreCase = true)
                        Spacer(
                            Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(hex.toColor())
                                .border(if (picked) 3.dp else 1.dp, if (picked) colors.text else colors.line, CircleShape)
                                .clickable(onClickLabel = name) { seed = hex; typed = hex },
                        )
                    }
                }
                OutlinedTextField(
                    value = typed,
                    onValueChange = { v -> typed = v.trim(); Colors.parse(typed)?.let { seed = Colors.toHex(it) } },
                    label = { Text("Or a colour code") },
                    singleLine = true,
                    isError = Colors.parse(typed) == null,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Style", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (s in SeedStyle.entries) FilterChip(selected = style == s, onClick = { style = s }, label = { Text(s.label) })
                }
                Text(style.note, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                Text("Contrast", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (c in SeedContrast.entries) FilterChip(selected = contrast == c, onClick = { contrast = c }, label = { Text(c.label) })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !dark, onClick = { dark = false }, label = { Text("Light") })
                    FilterChip(selected = dark, onClick = { dark = true }, label = { Text("Dark") })
                }
                if (skin != null) SkinListPreview(skin, dark, height = 220.dp)
                Text(
                    "It joins your skins, light and dark, and can be changed further in the editor.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
            }
        },
        confirmButton = {
            TextButton(enabled = skin != null, onClick = {
                skin?.let { onMake(it.copy(id = "user-seed-${System.currentTimeMillis()}", author = "")) }
            }) { Text("Make and use") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

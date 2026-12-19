package app.strata.skin

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.SegmentedButton
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.Image
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.isSystemInDarkTheme
import app.strata.vfs.FileEntry

private enum class ShowcaseTab(val label: String) { BROWSE("Browse"), HOME("Home"), ICONS("Icons") }

/** Sample files that show off a skin's icons: special folders, then one file of each common kind. */
private val ShowcaseFiles = listOf(
    FileEntry("/preview/Download", "Download", true, 0, 0),
    FileEntry("/preview/DCIM", "DCIM", true, 0, 0),
    FileEntry("/preview/Music", "Music", true, 0, 0),
    FileEntry("/preview/Projects", "Projects", true, 0, 0),
    FileEntry("/preview/Lease agreement.pdf", "Lease agreement.pdf", false, 0, 0),
    FileEntry("/preview/budget-2026.xlsx", "budget-2026.xlsx", false, 0, 0),
    FileEntry("/preview/strata.apk", "strata.apk", false, 0, 0),
    FileEntry("/preview/photos-backup.zip", "photos-backup.zip", false, 0, 0),
)

/**
 * A full-screen look at a skin before using it: its file list, Home and icons, in light or dark, with
 * buttons to use it or to customise a copy.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun SkinShowcase(
    skin: Skin,
    inUse: Boolean,
    onUse: () -> Unit,
    onCustomise: () -> Unit,
    onClose: () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    var dark by remember(skin.id) { mutableStateOf(skin.isDark(systemDark)) }
    var tab by remember(skin.id) { mutableStateOf(ShowcaseTab.BROWSE) }
    val colors = LocalSkin.current.colors
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxSize().background(colors.background).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(skin.name, style = MaterialTheme.typography.headlineSmall, fontFamily = skin.type.titleFont.family(), color = colors.text)
                    if (skin.description.isNotBlank()) {
                        Text(skin.description, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                    }
                }
                IconButton(onClick = onClose) { PackIcon(IconRole.CLOSE, Icons.Filled.Close, contentDescription = "Close preview") }
            }
            // Tabs on the left, light or dark as a small sun and moon on the right: one line even with the Icons tab.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (t in ShowcaseTab.entries.filter { it != ShowcaseTab.ICONS || skin.layout.iconSet.drawn }) {
                        FilterChip(selected = tab == t, onClick = { tab = t }, label = { Text(t.label, maxLines = 1, softWrap = false) })
                    }
                }
                Spacer(Modifier.width(8.dp))
                androidx.compose.material3.SingleChoiceSegmentedButtonRow {
                    listOf(false to Icons.Filled.LightMode, true to Icons.Filled.DarkMode)
                        .forEachIndexed { i, (isDark, picture) ->
                            SegmentedButton(
                                selected = dark == isDark,
                                onClick = { dark = isDark },
                                shape = androidx.compose.material3.SegmentedButtonDefaults.itemShape(i, 2),
                                icon = {},
                                label = { Icon(picture, contentDescription = if (isDark) "Dark" else "Light", modifier = Modifier.size(18.dp)) },
                            )
                        }
                }
            }
            when (tab) {
                ShowcaseTab.BROWSE -> SkinListPreview(skin, dark, height = 470.dp, files = ShowcaseFiles)
                ShowcaseTab.HOME -> ShowcaseHome(skin, dark)
                ShowcaseTab.ICONS -> ShowcaseIcons(skin, dark)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = onUse, enabled = !inUse, modifier = Modifier.weight(1f)) { Text(if (inUse) "In use" else "Use this skin") }
                OutlinedButton(onClick = onCustomise, modifier = Modifier.weight(1f)) { Text("Customise a copy") }
            }
        }
    }
}

/** Shows [skin] in one mode only, so its theme uses those colours whatever the phone is set to. */
private fun Skin.inMode(dark: Boolean): Skin =
    if (dark && this.dark != null) copy(light = null) else if (!dark && light != null) copy(dark = null) else this

/** A sketch of the Home screen in the skin: a storage card and the file kind badges. */
@Composable
private fun ShowcaseHome(skin: Skin, dark: Boolean) {
    SkinTheme(skin.inMode(dark)) {
        val active = LocalSkin.current
        val c = active.colors
        SkinBackdrop(Modifier.fillMaxWidth().height(470.dp).clip(RoundedCornerShape(16.dp)).border(1.dp, c.line, RoundedCornerShape(16.dp))) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(barTitle("Home"), style = MaterialTheme.typography.headlineMedium, color = c.text, fontWeight = FontWeight.SemiBold)
                Column(Modifier.fillMaxWidth().skinCard().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ShowcasePicture(IconRole.INTERNAL, c.accent, 30.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Internal storage", color = c.text, style = MaterialTheme.typography.titleSmall)
                            Text("164 GB of 256 GB used", color = c.textSecondary, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Row(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(c.line)) {
                        for ((tint, share) in listOf(c.kindImage to 0.22f, c.kindVideo to 0.18f, c.kindAudio to 0.08f, c.kindDocument to 0.06f, c.kindApp to 0.1f)) {
                            Box(Modifier.weight(share).fillMaxSize().background(tint))
                        }
                        Box(Modifier.weight(0.36f))
                    }
                }
                val kinds = listOf(
                    Triple("Images", IconRole.IMAGE, c.kindImage), Triple("Videos", IconRole.VIDEO, c.kindVideo),
                    Triple("Audio", IconRole.AUDIO, c.kindAudio), Triple("Documents", IconRole.WORD, c.kindDocument),
                    Triple("Apps", IconRole.APK, c.kindApp), Triple("Archives", IconRole.ARCHIVE, c.kindArchive),
                )
                Column(Modifier.fillMaxWidth().skinCard().padding(vertical = 10.dp)) {
                    for (row in kinds.chunked(3)) {
                        Row(Modifier.fillMaxWidth()) {
                            for ((label, role, tint) in row) {
                                Column(Modifier.weight(1f).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(Modifier.size(50.dp).clip(CircleShape).background(tint.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                                        ShowcasePicture(role, tint, 26.dp)
                                    }
                                    Text(label, color = c.text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Every folder, file and button picture of the skin's icons, so a pack can be judged whole. */
@Composable
private fun ShowcaseIcons(skin: Skin, dark: Boolean) {
    SkinTheme(skin.inMode(dark)) {
        val c = LocalSkin.current.colors
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.card).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(LocalSkin.current.skin.layout.iconSet.label, color = c.text, style = MaterialTheme.typography.titleSmall)
            for (row in IconRole.entries.chunked(8)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    for (role in row) Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) { ShowcasePicture(role, c.text, 28.dp) }
                    repeat(8 - row.size) { Spacer(Modifier.size(36.dp)) }
                }
            }
        }
    }
}

/** A pack picture for [role] in the skin's icons, or a coloured dot where the skin uses Material symbols. */
@Composable
private fun ShowcasePicture(role: IconRole, tint: Color, size: androidx.compose.ui.unit.Dp) {
    val picture = rememberPackIcon(LocalSkin.current.skin.layout.iconSet, role)
    when {
        picture != null && role.button -> Icon(picture, contentDescription = null, tint = tint, modifier = Modifier.size(size))
        picture != null -> Image(picture, contentDescription = null, modifier = Modifier.size(size))
        else -> Box(Modifier.size(size * 0.5f).clip(CircleShape).background(tint))
    }
}

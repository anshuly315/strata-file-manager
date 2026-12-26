package app.strata.skin

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Handyman
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.strata.browser.rowTextColors
import app.strata.browser.selectedLook
import kotlin.math.roundToInt

/** The size the small phone is drawn at. It is then scaled as a whole, so it keeps a phone's shape at any width. */
private val DrawnWidth = 200.dp
private val DrawnHeight = 380.dp

/** [skin] as the app would draw it, for pictures of it: [dark] picks its side, the rest is laid over it as in [SkinTheme]. */
@Composable
internal fun rememberStill(skin: Skin, dark: Boolean, accent: String? = null, trueBlack: Boolean = false): ActiveSkin {
    val context = LocalContext.current
    return remember(skin, dark, accent, trueBlack) { skin.still(context, dark, accent, trueBlack) }
}

/**
 * Strata's Home on a small phone, in the look of [active]: its bar, cards, icons, fonts, picked row and backdrop, drawn by
 * the same code as the real ones. As wide as it is told to be; its height follows. [search] leaves out the magnifier where
 * something else sits on that corner.
 */
@Composable
internal fun SkinMiniature(active: ActiveSkin, modifier: Modifier = Modifier, corner: Dp = 14.dp, search: Boolean = true) {
    val density = LocalDensity.current
    val shape = RoundedCornerShape(corner)
    Box(
        modifier
            .clip(shape)
            .border(0.75.dp, LocalSkin.current.colors.text.copy(alpha = 0.14f), shape)
            // A picture: its words are not for reading aloud.
            .clearAndSetSemantics {}
            .layout { measurable, given ->
                val drawnWidth = DrawnWidth.roundToPx()
                val drawnHeight = DrawnHeight.roundToPx()
                val width = if (given.hasBoundedWidth) given.maxWidth else drawnWidth
                val scale = width / drawnWidth.toFloat()
                val drawn = measurable.measure(Constraints.fixed(drawnWidth, drawnHeight))
                layout(width, (drawnHeight * scale).roundToInt()) {
                    drawn.placeWithLayer(0, 0) {
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(0f, 0f)
                    }
                }
            },
    ) {
        // It keeps its proportions whatever text size the phone is set to.
        CompositionLocalProvider(LocalSkin provides active, LocalDensity provides Density(density.density, 1f)) {
            SkinBackdrop { SmallHome(search) }
        }
    }
}

@Composable
private fun SmallHome(search: Boolean) {
    val active = LocalSkin.current
    val c = active.colors
    val skin = active.skin
    val titles = skin.type.titleFont.family()
    val words = skin.type.bodyFont.family()
    // Corners a little smaller than on the real page, as the cards are.
    val card = (skin.shape.card * 0.62f).dp
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().height(42.dp).background(skinBarColor()).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(barTitle("Strata"), color = c.barText, fontFamily = titles, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, maxLines = 1, modifier = Modifier.weight(1f))
            if (search) Icon(Icons.Rounded.Search, contentDescription = null, tint = c.barIcons, modifier = Modifier.size(18.dp))
        }
        Column(Modifier.weight(1f).padding(start = 10.dp, end = 10.dp, top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.fillMaxWidth().skinCard(card).padding(horizontal = 12.dp, vertical = 9.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("86 GB", color = c.text, fontFamily = titles, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 20.sp, maxLines = 1)
                    Text("of 128", color = c.textSecondary, fontFamily = words, fontSize = 11.sp, maxLines = 1, modifier = Modifier.padding(start = 6.dp))
                }
                Box(Modifier.padding(top = 7.dp).fillMaxWidth().height(7.dp).clip(CircleShape).background(c.progressTrack)) {
                    Box(Modifier.fillMaxWidth(0.67f).fillMaxHeight().clip(CircleShape).background(c.progress))
                }
            }
            Row(Modifier.fillMaxWidth().skinCard(card).padding(horizontal = 9.dp, vertical = 9.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                SmallBadge(Icons.Rounded.Image, IconRole.IMAGE, c.kindImage, 33.dp)
                SmallBadge(Icons.Rounded.PlayArrow, IconRole.VIDEO, c.kindVideo, 33.dp)
                SmallBadge(Icons.Rounded.MusicNote, IconRole.AUDIO, c.kindAudio, 33.dp)
                SmallBadge(Icons.Rounded.Description, IconRole.TEXT, c.kindDocument, 33.dp)
            }
            Column(Modifier.fillMaxWidth().skinCard(card).padding(4.dp)) {
                SmallRow("Camera", 44.dp, Icons.Rounded.Folder, IconRole.FOLDER, c.folder)
                SmallRow("Holiday", 30.dp, Icons.Rounded.Image, IconRole.IMAGE, c.kindImage, picked = true)
                SmallRow("Song", 38.dp, Icons.Rounded.MusicNote, IconRole.AUDIO, c.kindAudio)
                SmallRow("Work", 26.dp, Icons.Rounded.FolderZip, IconRole.ARCHIVE, c.kindArchive)
            }
        }
        Row(Modifier.fillMaxWidth().height(40.dp).background(skinBarColor()), verticalAlignment = Alignment.CenterVertically) {
            for ((icon, on) in listOf(Icons.Rounded.Home to true, Icons.Rounded.Handyman to false)) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    val tint = if (on) c.barMark else c.barQuiet
                    Box(Modifier.clip(CircleShape).background(if (on) tint.copy(alpha = 0.18f) else Color.Transparent).padding(horizontal = 14.dp, vertical = 4.dp)) {
                        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(17.dp))
                    }
                }
            }
        }
    }
}

/** A file kind's icon as the skin draws it: from its own pack, or a symbol in its badge. */
@Composable
private fun SmallBadge(symbol: ImageVector, role: IconRole, colour: Color, size: Dp, bare: Boolean = false) {
    val active = LocalSkin.current
    val c = active.colors
    val layout = active.skin.layout
    val own = rememberSkinPackIcon(active.skin, c.isDark, role, c.card, c.accent)
    if (own != null) {
        Image(own, contentDescription = null, modifier = Modifier.size(size))
        return
    }
    val tint = if (layout.oneKindColor && role != IconRole.FOLDER) c.accent else colour
    val shape = remember(layout.iconShape, active.skin.shape.thumbnail, size) { layout.iconShape.toShape((active.skin.shape.thumbnail * size.value / 44f).dp) }
    val ink = c.mark(tint)
    if (bare || layout.iconStyle == IconStyle.PLAIN) {
        Box(Modifier.size(size), contentAlignment = Alignment.Center) { Icon(symbol, contentDescription = null, tint = if (bare) tint else ink, modifier = Modifier.size(size * 0.86f)) }
        return
    }
    val badge = when (layout.iconStyle) {
        IconStyle.GRADIENT -> Modifier.background(Brush.linearGradient(listOf(lerp(tint, Color.White, 0.18f), lerp(tint, Color.Black, 0.12f))))
        IconStyle.FILLED -> Modifier.background(tint)
        IconStyle.OUTLINED -> Modifier.border(1.5.dp, ink.copy(alpha = 0.8f), shape)
        else -> Modifier.background(tint.copy(alpha = ((if (c.isDark) 0.24f else 0.15f) * layout.badgeStrength).coerceIn(0.06f, 0.5f)))
    }
    val solid = layout.iconStyle == IconStyle.FILLED || layout.iconStyle == IconStyle.GRADIENT
    Box(Modifier.size(size).clip(shape).then(badge), contentAlignment = Alignment.Center) {
        Icon(symbol, contentDescription = null, tint = if (!solid) ink else if (tint.luminance() > 0.6f) Color.Black else Color.White, modifier = Modifier.size(size * 0.56f))
    }
}

/** One file: its icon, its name, and a line where its details would be too small to read. [picked] marks it as the skin does. */
@Composable
private fun SmallRow(name: String, details: Dp, symbol: ImageVector, role: IconRole, colour: Color, picked: Boolean = false) {
    val active = LocalSkin.current
    val c = active.colors
    val layout = active.skin.layout
    val shape = RoundedCornerShape((active.skin.shape.card * 0.4f).dp)
    val solid = picked && layout.selected == SelectedRow.SOLID
    val (nameInk, detailInk) = rowTextColors(picked)
    Row(Modifier.fillMaxWidth().selectedLook(picked, shape).padding(horizontal = 6.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        SmallBadge(symbol, role, if (solid) nameInk else colour, 24.dp, bare = role == IconRole.FOLDER && layout.bareFolders)
        Spacer(Modifier.width(9.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                name, color = nameInk, fontFamily = active.skin.type.bodyFont.family(), fontWeight = if (layout.boldNames) FontWeight.Bold else FontWeight.Medium,
                fontSize = 12.sp, lineHeight = 14.sp, maxLines = 1,
            )
            Box(Modifier.width(details).height(4.dp).clip(CircleShape).background(detailInk.copy(alpha = 0.45f)))
        }
    }
}

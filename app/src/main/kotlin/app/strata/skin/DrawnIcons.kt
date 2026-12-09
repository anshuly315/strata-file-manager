package app.strata.skin

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp

/**
 * Folder colours the person chose: one for every folder, and one each for single folders.
 * [set] stores a colour ("#RRGGBB", or null to clear) for the given folder paths.
 */
@Stable
class FolderColors(
    val all: Color? = null,
    val byPath: Map<String, Color> = emptyMap(),
    /** The same single-folder colours as text, for showing which one is chosen. */
    val hexes: Map<String, String> = emptyMap(),
    val set: (paths: List<String>, hex: String?) -> Unit = { _, _ -> },
) {
    /** The chosen colour for the folder at [path], or null if it should take the skin's. */
    fun colorFor(path: String): Color? = byPath[path] ?: all
}

val LocalFolderColors = staticCompositionLocalOf { FolderColors() }

/** Colours offered for folders: the named colours plus the three desktop folder colours. */
val FolderColourChoices: List<Pair<String, String>> =
    listOf("Sky" to "#3D9BF0", "Amber" to "#F2B63C", "Tangerine" to "#E95420") + NamedColours +
        listOf("Teal" to "#009688", "Brown" to "#795548", "Graphite" to "#607D8B")

/** The folder colour a drawn icon set uses when the person hasn't chosen one. */
fun IconSet.folderColor(): Color = when (this) {
    IconSet.MAC -> Color(0xFF3D9BF0)
    IconSet.WINDOWS -> Color(0xFFF2B63C)
    IconSet.UBUNTU -> Color(0xFFE95420)
    else -> Color.Unspecified
}

/**
 * A full-colour icon for the drawn sets: a folder, or a sheet of paper carrying the kind's symbol.
 * These are Strata's own drawings in the manner of each desktop, not copies of its artwork.
 */
@Composable
fun DrawnIcon(set: IconSet, folder: Boolean, tint: Color, glyph: ImageVector, box: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(box), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(box)) {
            if (folder) {
                when (set) {
                    IconSet.WINDOWS -> windowsFolder(tint)
                    IconSet.UBUNTU -> ubuntuFolder(tint)
                    else -> macFolder(tint)
                }
            } else {
                when (set) {
                    IconSet.WINDOWS -> sheet(fold = 0.20f, radius = 0.03f, paper = Color(0xFFFDFDFE), edge = Color(0xFF9AA3AE), corner = Color(0xFFDDE3EA))
                    IconSet.UBUNTU -> ubuntuSheet(tint)
                    else -> sheet(fold = 0.24f, radius = 0.09f, paper = Color(0xFFFAFAFC), edge = Color(0x33000000), corner = Color(0xFFD6D8DE))
                }
            }
        }
        if (!folder) {
            Icon(
                glyph,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(box * 0.40f).offset(y = box * (if (set == IconSet.UBUNTU) -0.04f else 0.07f)),
            )
        }
    }
}

private fun darker(color: Color, amount: Float) = lerp(color, Color.Black, amount)
private fun lighter(color: Color, amount: Float) = lerp(color, Color.White, amount)

private fun DrawScope.block(color: Color, l: Float, t: Float, r: Float, b: Float, radius: Float) {
    drawRoundRect(
        color,
        topLeft = Offset(size.width * l, size.height * t),
        size = Size(size.width * (r - l), size.height * (b - t)),
        cornerRadius = CornerRadius(size.width * radius),
    )
}

private fun DrawScope.front(top: Color, bottom: Color, l: Float, t: Float, r: Float, b: Float, radius: Float) {
    drawRoundRect(
        Brush.verticalGradient(listOf(top, bottom), startY = size.height * t, endY = size.height * b),
        topLeft = Offset(size.width * l, size.height * t),
        size = Size(size.width * (r - l), size.height * (b - t)),
        cornerRadius = CornerRadius(size.width * radius),
    )
}

/** Soft and round: a pale tab behind a glossy front. */
private fun DrawScope.macFolder(tint: Color) {
    val back = darker(tint, 0.16f)
    block(back, 0.06f, 0.14f, 0.46f, 0.40f, 0.08f)
    block(back, 0.06f, 0.22f, 0.94f, 0.86f, 0.10f)
    front(lighter(tint, 0.32f), tint, 0.06f, 0.31f, 0.94f, 0.86f, 0.10f)
    drawLine(
        Color.White.copy(alpha = 0.45f),
        Offset(size.width * 0.14f, size.height * 0.325f),
        Offset(size.width * 0.86f, size.height * 0.325f),
        strokeWidth = size.height * 0.012f,
    )
}

/** Flat and angular: a darker back with a small tab, and a lighter front that fades down. */
private fun DrawScope.windowsFolder(tint: Color) {
    val back = darker(tint, 0.14f)
    block(back, 0.04f, 0.15f, 0.40f, 0.34f, 0.04f)
    block(back, 0.04f, 0.23f, 0.96f, 0.85f, 0.05f)
    front(lighter(tint, 0.38f), lighter(tint, 0.05f), 0.04f, 0.33f, 0.96f, 0.86f, 0.05f)
}

/** Squarer, with a deep back and a wide tab, and a strip of light along the front's top edge. */
private fun DrawScope.ubuntuFolder(tint: Color) {
    val back = darker(tint, 0.38f)
    block(back, 0.08f, 0.13f, 0.54f, 0.40f, 0.07f)
    block(back, 0.08f, 0.23f, 0.92f, 0.85f, 0.08f)
    front(tint, darker(tint, 0.10f), 0.08f, 0.35f, 0.92f, 0.86f, 0.08f)
    block(lighter(tint, 0.35f), 0.08f, 0.35f, 0.92f, 0.385f, 0.02f)
}

/** A sheet of paper with its top right corner folded over. */
private fun DrawScope.sheet(fold: Float, radius: Float, paper: Color, edge: Color, corner: Color) {
    val w = size.width
    val h = size.height
    val l = w * 0.19f
    val r = w * 0.81f
    val t = h * 0.06f
    val b = h * 0.94f
    val f = w * fold
    val c = w * radius
    val page = Path().apply {
        moveTo(l + c, t)
        lineTo(r - f, t)
        lineTo(r, t + f)
        lineTo(r, b - c)
        quadraticTo(r, b, r - c, b)
        lineTo(l + c, b)
        quadraticTo(l, b, l, b - c)
        lineTo(l, t + c)
        quadraticTo(l, t, l + c, t)
        close()
    }
    drawPath(page, paper)
    drawPath(page, edge, style = Stroke(width = w * 0.022f))
    val flap = Path().apply {
        moveTo(r - f, t)
        lineTo(r, t + f)
        lineTo(r - f, t + f)
        close()
    }
    drawPath(flap, corner)
}

/** A rounded sheet with a band of the kind's colour along the bottom. */
private fun DrawScope.ubuntuSheet(tint: Color) {
    block(Color(0x26000000), 0.17f, 0.07f, 0.83f, 0.955f, 0.11f)
    block(tint, 0.17f, 0.06f, 0.83f, 0.94f, 0.11f)
    block(Color(0xFFF7F5F3), 0.17f, 0.06f, 0.83f, 0.78f, 0.11f)
    // Square off the paper's lower corners where it meets the band.
    block(Color(0xFFF7F5F3), 0.17f, 0.60f, 0.83f, 0.78f, 0f)
}

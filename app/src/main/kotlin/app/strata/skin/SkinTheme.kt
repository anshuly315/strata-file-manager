package app.strata.skin

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.strata.motion.LocalMotion
import app.strata.motion.MotionChoice
import app.strata.motion.SkinMotion
import androidx.compose.material3.Shapes as M3Shapes

/** Colours resolved from the active skin for the current light or dark mode. */
data class SkinColors(
    val background: Color,
    val card: Color,
    val bar: Color,
    val text: Color,
    val textSecondary: Color,
    val line: Color,
    val accent: Color,
    val onAccent: Color,
    val accent2: Color,
    val accent3: Color,
    val folder: Color,
    val error: Color,
    val kindImage: Color,
    val kindVideo: Color,
    val kindAudio: Color,
    val kindDocument: Color,
    val kindArchive: Color,
    val kindApp: Color,
    val kindCode: Color,
    val kindOther: Color,
    val isDark: Boolean,
)

data class ActiveSkin(val skin: Skin, val colors: SkinColors)

val LocalSkin = staticCompositionLocalOf<ActiveSkin> { error("No skin provided") }

fun String.toColor(): Color = Color(Colors.parse(this) ?: 0xFFFF00FF.toInt())

private fun Palette.resolve(isDark: Boolean, tint: Float): SkinColors {
    val accentInt = Colors.parse(accent) ?: 0
    fun tinted(hex: String): Color {
        val base = Colors.parse(hex) ?: 0
        return Color(if (tint > 0f) Colors.mix(base, accentInt, tint) else base)
    }
    return SkinColors(
        background = background.toColor(), card = tinted(card), bar = tinted(bar),
        text = text.toColor(), textSecondary = textSecondary.toColor(), line = line.toColor(),
        accent = accent.toColor(), onAccent = onAccent.toColor(), accent2 = accent2.toColor(),
        accent3 = accent3.toColor(), folder = folder.toColor(), error = error.toColor(),
        kindImage = kindImage.toColor(), kindVideo = kindVideo.toColor(), kindAudio = kindAudio.toColor(),
        kindDocument = kindDocument.toColor(), kindArchive = kindArchive.toColor(), kindApp = kindApp.toColor(),
        kindCode = kindCode.toColor(), kindOther = kindOther.toColor(), isDark = isDark,
    )
}

private fun SkinColors.withDynamic(scheme: ColorScheme): SkinColors = copy(
    background = scheme.background, card = scheme.surfaceContainer, bar = scheme.surfaceContainer,
    text = scheme.onSurface, textSecondary = scheme.onSurfaceVariant, line = scheme.outlineVariant,
    accent = scheme.primary, onAccent = scheme.onPrimary, accent2 = scheme.secondary,
    accent3 = scheme.tertiary, folder = scheme.primary, error = scheme.error,
)

private fun SkinColors.toScheme(): ColorScheme {
    val container = Color(Colors.mix(card.toArgbInt(), accent.toArgbInt(), 0.22f))
    val base = if (isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = accent, onPrimary = onAccent,
        primaryContainer = container, onPrimaryContainer = text,
        secondary = accent2, onSecondary = if (isDark) Color.Black else Color.White,
        secondaryContainer = container, onSecondaryContainer = text,
        tertiary = accent3, onTertiary = if (isDark) Color.Black else Color.White,
        background = background, onBackground = text,
        surface = background, onSurface = text,
        surfaceVariant = card, onSurfaceVariant = textSecondary,
        surfaceContainerLowest = background, surfaceContainerLow = card, surfaceContainer = card,
        surfaceContainerHigh = card, surfaceContainerHighest = card,
        surfaceTint = accent,
        outline = line, outlineVariant = line,
        error = error, onError = if (isDark) Color.Black else Color.White,
    )
}

private fun Color.toArgbInt(): Int {
    val a = (alpha * 255 + 0.5f).toInt()
    val r = (red * 255 + 0.5f).toInt()
    val g = (green * 255 + 0.5f).toInt()
    val b = (blue * 255 + 0.5f).toInt()
    return (a shl 24) or (r shl 16) or (g shl 8) or b
}

private fun Typography.skinned(t: app.strata.skin.Typography): Typography {
    val title = t.titleFont.family()
    val body = t.bodyFont.family()
    fun TextStyle.with(f: FontFamily) = copy(
        fontFamily = f,
        fontSize = fontSize * t.scale,
        lineHeight = lineHeight * t.scale,
    )
    return copy(
        displayLarge = displayLarge.with(title), displayMedium = displayMedium.with(title),
        displaySmall = displaySmall.with(title), headlineLarge = headlineLarge.with(title),
        headlineMedium = headlineMedium.with(title), headlineSmall = headlineSmall.with(title),
        titleLarge = titleLarge.with(title), titleMedium = titleMedium.with(title),
        titleSmall = titleSmall.with(title), bodyLarge = bodyLarge.with(body),
        bodyMedium = bodyMedium.with(body), bodySmall = bodySmall.with(body),
        labelLarge = labelLarge.with(body), labelMedium = labelMedium.with(body),
        labelSmall = labelSmall.with(body),
    )
}

/** Each colour glides to its new value when the skin or light/dark mode changes. */
@Composable
private fun SkinColors.morphing(motion: SkinMotion): SkinColors {
    if (!motion.enabled) return this
    val spec = remember(motion) { motion.effect<Color>(380) }

    @Composable
    fun glide(target: Color): Color = animateColorAsState(target, spec, label = "skin colour").value

    return SkinColors(
        background = glide(background), card = glide(card), bar = glide(bar), text = glide(text),
        textSecondary = glide(textSecondary), line = glide(line), accent = glide(accent), onAccent = glide(onAccent),
        accent2 = glide(accent2), accent3 = glide(accent3), folder = glide(folder), error = glide(error),
        kindImage = glide(kindImage), kindVideo = glide(kindVideo), kindAudio = glide(kindAudio),
        kindDocument = glide(kindDocument), kindArchive = glide(kindArchive), kindApp = glide(kindApp),
        kindCode = glide(kindCode), kindOther = glide(kindOther), isDark = isDark,
    )
}

/** Swaps the accent for [hex], nudged until it shows on this background, with readable text on top of it. */
private fun SkinColors.withAccent(hex: String): SkinColors {
    val seed = Colors.parse(hex) ?: return this
    val shade = Colors.ensureContrast(seed, background.toArgbInt(), 3.0)
    return copy(
        accent = Color(shade),
        onAccent = Color(Colors.onColor(shade)),
        // Folders follow the accent only in skins where they already did.
        folder = if (folder == accent) Color(shade) else folder,
    )
}

/**
 * Applies [skin] to everything inside [content]. [motionChoice] can overrule how the skin moves and
 * [accent] ("#RRGGBB") its accent colour.
 */
@Composable
fun SkinTheme(
    skin: Skin,
    motionChoice: MotionChoice = MotionChoice.SKIN,
    accent: String? = null,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val isDark = skin.isDark(systemDark)
    val context = LocalContext.current
    val motion = remember(skin.motion, motionChoice) { motionChoice.resolve(skin.motion) }
    val target = remember(skin, isDark, accent) {
        val resolved = skin.palette(systemDark).resolve(isDark, skin.surface.tonalTint)
        val base = if (skin.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            resolved.withDynamic(if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context))
        } else {
            resolved
        }
        if (accent != null) base.withAccent(accent) else base
    }
    val colors = target.morphing(motion)
    val scheme = remember(colors) { colors.toScheme() }
    val shapes = remember(skin.shape) {
        M3Shapes(
            extraSmall = RoundedCornerShape((skin.shape.button / 2).dp),
            small = RoundedCornerShape(skin.shape.thumbnail.dp),
            medium = RoundedCornerShape(skin.shape.card.dp),
            large = RoundedCornerShape(skin.shape.card.dp),
            extraLarge = RoundedCornerShape(skin.shape.dialog.dp),
        )
    }
    val typography = remember(skin.type) { Typography().skinned(skin.type) }
    CompositionLocalProvider(LocalSkin provides ActiveSkin(skin, colors), LocalMotion provides motion) {
        MaterialTheme(colorScheme = scheme, shapes = shapes, typography = typography, content = content)
    }
}

/** The page background: flat colour, or the skin's gradient faded toward it. */
@Composable
fun SkinBackdrop(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val active = LocalSkin.current
    val backdrop = active.skin.backdrop
    Box(modifier.fillMaxSize().background(active.colors.background)) {
        if (backdrop.kind == BackdropKind.GRADIENT && backdrop.colors.size >= 2) {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(backdrop.colors.map { it.toColor() })))
            if (backdrop.dim > 0f) {
                Box(Modifier.fillMaxSize().background(active.colors.background.copy(alpha = backdrop.dim)))
            }
        }
        // Text and icons drawn straight on the backdrop take the skin's text colour.
        CompositionLocalProvider(LocalContentColor provides active.colors.text, content = content)
    }
}

/** Card look from the skin: translucent fill, optional outline, skin corner radius (or [corner], while pressed). */
@Composable
fun Modifier.skinCard(corner: Dp? = null): Modifier {
    val active = LocalSkin.current
    val shape = RoundedCornerShape(corner ?: active.skin.shape.card.dp)
    val fill = active.colors.card.copy(alpha = active.skin.surface.cardOpacity)
    val outline = active.skin.surface.outline
    val base = clip(shape).background(fill)
    return if (outline > 0f) base.border(outline.dp, active.colors.line.copy(alpha = 0.7f), shape) else base
}

@Composable
fun skinBarColor(): Color {
    val active = LocalSkin.current
    return active.colors.bar.copy(alpha = active.skin.surface.barOpacity)
}

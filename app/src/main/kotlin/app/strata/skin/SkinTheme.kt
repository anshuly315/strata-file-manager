package app.strata.skin

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.Image
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.draw.blur
import androidx.compose.ui.layout.ContentScale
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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.strata.motion.LocalMotion
import app.strata.motion.MotionChoice
import app.strata.motion.SkinMotion
import app.strata.motion.rememberSystemMotionOff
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
    /** Colours of single parts of the screen: the skin's own where it gives them, worked out otherwise. */
    val parts: Map<Part, Color> = emptyMap(),
    /** What stands out on the title bar itself and quieter words there, made to read on it; see [barMark] and [barQuiet]. */
    val onBarMark: Color? = null,
    val onBarQuiet: Color? = null,
) {
    /** Title text on the title bar. */
    val barText: Color get() = parts[Part.BAR_TEXT] ?: text
    val barIcons: Color get() = parts[Part.BAR_ICONS] ?: barText
    /** Tabs that aren't open, on the tab strip. Quieter words on the title bar itself are [barQuiet]. */
    val barMuted: Color get() = parts[Part.TAB_TEXT] ?: textSecondary
    /** What stands out on the tab strip: the open tab's marker. */
    val barAccent: Color get() = parts[Part.TAB_MARKER] ?: accent
    val tabSelected: Color get() = parts[Part.TAB_SELECTED] ?: barText

    /**
     * What stands out on the bar itself and what is quieter there: Home's tabs, buttons made of text, the line under a title. Where the tab strip has
     * a colour of its own, the tab colours are made for that strip and may vanish on the bar (Windows Fluent: blue on blue),
     * so the bar's own are used.
     */
    val barMark: Color get() = onBarMark ?: if (Part.TAB_BAR in parts) barIcons else barAccent
    val barQuiet: Color get() = onBarQuiet ?: if (Part.TAB_BAR in parts) barText.copy(alpha = 0.8f) else barMuted
    val searchText: Color get() = parts[Part.SEARCH_TEXT] ?: barText
    val pathText: Color get() = parts[Part.PATH_TEXT] ?: textSecondary
    val pathCurrent: Color get() = parts[Part.PATH_CURRENT] ?: accent
    val fileName: Color get() = parts[Part.FILE_NAME] ?: text
    val fileDetails: Color get() = parts[Part.FILE_DETAILS] ?: textSecondary
    val divider: Color get() = parts[Part.DIVIDER] ?: line

    /** Where a banner in the accent ends: deeper, but never so deep that [onAccent] stops reading on it. */
    val bannerEnd: Color get() = Color(Readability.bannerEnd(accent.toArgbInt(), onAccent.toArgbInt()))

    /** The page colour for something that must hide what lies under it. A skin's own may be a little see-through (Windows Fluent's is). */
    val solidPage: Color get() = background.copy(alpha = 1f)

    /** The accent under the phone's clock and battery, which are [white] or black there, see [whiteClock]. */
    fun underClock(white: Boolean): Color = Color(Readability.fit(accent.toArgbInt(), listOf(if (white) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()), Readability.TEXT))

    /** [colour], hue kept, for a symbol drawn in it on a card or on a light tint of itself. */
    fun mark(colour: Color): Color {
        val under = card.toArgbInt()
        return Color(Readability.fit(colour.toArgbInt(), listOf(under, Colors.mix(under, colour.toArgbInt(), 0.24f)), Readability.MARK))
    }

    /** [colour], hue kept, for words written in it on the page or on a card: code, log levels, values in a tree. */
    fun words(colour: Color): Color = if (colour == Color.Unspecified) colour else Color(
        Readability.settle(colour.toArgbInt(), listOf(background.toArgbInt(), card.toArgbInt()), Readability.TEXT, Readability.MARK),
    )
    val progress: Color get() = parts[Part.PROGRESS] ?: accent
    val progressTrack: Color get() = parts[Part.PROGRESS_TRACK] ?: line.copy(alpha = 0.5f)
}

/** [glassColors]: in a glass skin, [colors] with what is drawn on bars made to read on glass instead of on its solid bar. */
data class ActiveSkin(val skin: Skin, val colors: SkinColors, private val glassColors: SkinColors? = null) {
    /** This skin for what lies on glass. Whatever draws glass gives it to its content as [LocalSkin]. */
    val onGlass: ActiveSkin by lazy(LazyThreadSafetyMode.NONE) { if (glassColors == null) this else ActiveSkin(skin, glassColors) }

    private val grounds by lazy(LazyThreadSafetyMode.NONE) {
        Readability.grounds(skin, colors.background.toArgbInt(), colors.card.toArgbInt(), colors.bar.toArgbInt(), colors.isDark)
    }
    /** Every colour the bare page shows: its background, or each colour of its gradient. */
    internal val pages: List<Int> get() = grounds.page
    /** Every colour the solid title bar shows, with what shines through it. */
    internal val bars: List<Int> get() = grounds.bar
    /** The same for a bar of glass. */
    internal val glassBars: List<Int> get() = grounds.glass

    /**
     * [colour], hue kept, for a symbol drawn in it on the bare page or on a card, wherever the gradient behind it stands,
     * and on a [wash] (0 to 1) of that colour if it has one.
     */
    fun symbol(colour: Color, wash: Float = 0f): Color = Color(Readability.symbol(colour.toArgbInt(), grounds.page + grounds.card, wash))

    /**
     * The ink of a bare symbol drawn in [colour], one of the icon pack's own: the accent where that colour can't be made out on
     * the page at all. At night a deep one (a dark blue) grows lighter, hue kept, until it is as easy to see as words are.
     */
    fun packInk(colour: Color): Color = when {
        Colors.contrast(colour.toArgbInt(), colors.background.toArgbInt()) < 2.2 -> colors.accent
        colors.isDark -> Color(Readability.settle(colour.toArgbInt(), grounds.page + grounds.card, Readability.TEXT, Readability.MARK))
        else -> colour
    }

    /** The name and the details of a picked row filled with the skin's colour for it, as strong as the skin gives it. */
    val pickedText: Pair<Color, Color> by lazy(LazyThreadSafetyMode.NONE) { picked(colors.parts[Part.SELECTED_ROW]?.alpha ?: Readability.TINT) }

    /** The same where only a light wash of that colour is drawn, however solid the skin's own is. */
    val pickedPale: Pair<Color, Color> by lazy(LazyThreadSafetyMode.NONE) { picked(PALE) }

    private fun picked(strength: Float): Pair<Color, Color> {
        val tint = (colors.parts[Part.SELECTED_ROW] ?: colors.accent).toArgbInt()
        fun on(c: Color) = Color(Readability.onPicked(c.toArgbInt(), grounds.page + grounds.card, tint, strength))
        return on(colors.fileName) to on(colors.fileDetails)
    }
}

/** The strongest of the light washes a picked row or cell is drawn with (see squareSelection). */
internal const val PALE = 0.26f

/** The fill of a solid tile in this colour and the symbol on it, see [Readability.tile]. */
fun Color.tile(): Pair<Color, Color> = Readability.tile(toArgbInt()).let { (fill, symbol) -> Color(fill) to Color(symbol) }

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

internal fun SkinColors.withDynamic(scheme: ColorScheme): SkinColors = copy(
    background = scheme.background, card = scheme.surfaceContainer, bar = scheme.surfaceContainer,
    text = scheme.onSurface, textSecondary = scheme.onSurfaceVariant, line = scheme.outlineVariant,
    accent = scheme.primary, onAccent = scheme.onPrimary, accent2 = scheme.secondary,
    accent3 = scheme.tertiary, folder = scheme.primary, error = scheme.error,
)

/**
 * Fills in the colour of every [Part]: the skin's own colour where it has one, otherwise one worked
 * out from the main colours so that it can be read where it sits. Also turns the bar into the
 * accent colour when the skin asks for that.
 */
private fun SkinColors.withParts(given: Map<Part, String>, bars: Bars, glass: Boolean): SkinColors {
    val accentBar = bars.accentTitle && !glass
    val barFill = if (accentBar) accent else bar
    fun readable(preferred: Color, on: Color, least: Double = 3.0): Color =
        if (glass || Colors.contrast(preferred.toArgbInt(), on.toArgbInt()) >= least) preferred else Color(Colors.onColor(on.toArgbInt()))
    val own = given.mapValues { it.value.toColor() }
    val barText = own[Part.BAR_TEXT] ?: if (accentBar) onAccent else readable(text, barFill)
    val tabBar = own[Part.TAB_BAR]
    // What tab names sit on: the tab strip's own colour if it has one and is solid, else the bar.
    val tabGround = tabBar?.takeIf { it.alpha > 0.6f } ?: barFill
    val tabSelected = own[Part.TAB_SELECTED] ?: if (tabBar == null) barText else readable(barText, tabGround)
    val all = HashMap<Part, Color>(own)
    all[Part.BAR_TEXT] = barText
    all[Part.BAR_ICONS] = own[Part.BAR_ICONS] ?: barText
    all[Part.SEARCH_TEXT] = own[Part.SEARCH_TEXT] ?: barText
    all[Part.TAB_SELECTED] = tabSelected
    all[Part.TAB_TEXT] = own[Part.TAB_TEXT]
        ?: if (accentBar || tabBar != null || barText != text) tabSelected.copy(alpha = 0.72f) else textSecondary
    all[Part.TAB_MARKER] = own[Part.TAB_MARKER] ?: if (accentBar) onAccent else readable(accent, tabGround, 2.0)
    val button = own[Part.BUTTON]
    if (button != null && Part.BUTTON_CONTENT !in own) all[Part.BUTTON_CONTENT] = Color(Colors.onColor(button.toArgbInt()))
    val strip = own[Part.SNACKBAR]
    if (strip != null && Part.SNACKBAR_TEXT !in own) all[Part.SNACKBAR_TEXT] = Color(Colors.onColor(strip.toArgbInt()))
    return copy(bar = barFill, parts = all)
}

/**
 * The last word on every skin, whoever made it: text, marks and the accent are nudged darker or lighter,
 * hue kept, until they read on whatever they sit on, gradients and see-through cards included.
 */
private fun SkinColors.readableIn(skin: Skin, onGlass: Boolean = false): SkinColors {
    val before = Readability.Set(
        background.toArgbInt(), card.toArgbInt(), bar.toArgbInt(), text.toArgbInt(), textSecondary.toArgbInt(),
        accent.toArgbInt(), onAccent.toArgbInt(), parts.mapValues { it.value.toArgbInt() }, error.toArgbInt(),
    )
    val after = Readability.repair(skin, before, isDark, onGlass)
    if (after == before) return this
    return copy(
        text = Color(after.text), textSecondary = Color(after.textSecondary),
        accent = Color(after.accent), onAccent = Color(after.onAccent),
        parts = after.parts.mapValues { Color(it.value) }, error = after.error?.let { Color(it) } ?: error,
        onBarMark = after.barMark?.let { Color(it) }, onBarQuiet = after.barQuiet?.let { Color(it) },
    )
}

internal fun SkinColors.toScheme(): ColorScheme {
    val container = Color(Colors.mix(card.toArgbInt(), accent.toArgbInt(), 0.22f))
    val base = if (isDark) darkColorScheme() else lightColorScheme()
    // Words on a tinted chip or button, and on a fill of one of the skin's other colours.
    val onContainer = Color(Readability.settle(text.toArgbInt(), listOf(container.toArgbInt()), Readability.COMFORT, Readability.TEXT))
    fun on(fill: Color) = Color(Colors.onColor(fill.toArgbInt()))
    val strip = parts[Part.SNACKBAR] ?: text
    return base.copy(
        primary = accent, onPrimary = onAccent,
        primaryContainer = parts[Part.BUTTON] ?: container, onPrimaryContainer = parts[Part.BUTTON_CONTENT] ?: onContainer,
        secondary = accent2, onSecondary = on(accent2),
        secondaryContainer = container, onSecondaryContainer = onContainer,
        tertiary = accent3, onTertiary = on(accent3),
        background = background, onBackground = text,
        surface = background, onSurface = text,
        surfaceVariant = card, onSurfaceVariant = textSecondary,
        surfaceContainerLowest = background, surfaceContainerLow = card,
        // Menus are drawn on surfaceContainer and dialogs on surfaceContainerHigh.
        surfaceContainer = parts[Part.MENU] ?: card,
        surfaceContainerHigh = parts[Part.DIALOG] ?: card, surfaceContainerHighest = card,
        // The message strip at the bottom of the screen.
        inverseSurface = strip, inverseOnSurface = parts[Part.SNACKBAR_TEXT] ?: background,
        // "Undo" is a word, so it needs what words need.
        inversePrimary = Color(Readability.fit(accent.toArgbInt(), listOf(strip.copy(alpha = 1f).toArgbInt()), Readability.TEXT)),
        surfaceTint = accent,
        // Dividers stay soft, but Material draws switches, check boxes and text-field edges in `outline`:
        // a control's edge needs 3:1 against its card, where the skin's line colour is often near 1.2:1.
        outline = run {
            val under = card.copy(alpha = 1f).toArgbInt()
            val seen = Colors.mix(under, line.copy(alpha = 1f).toArgbInt(), line.alpha)
            // Fields stand in dialogs too, which may have a ground of their own.
            val dialog = (parts[Part.DIALOG] ?: card).copy(alpha = 1f).toArgbInt()
            Color(Readability.fit(seen, listOf(under, dialog), Readability.MARK))
        },
        outlineVariant = line,
        error = error, onError = on(error),
    )
}

internal fun Color.toArgbInt(): Int {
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
        // The smallest words stay at 12 sp or more, also in the skins that set their text a little smaller.
        fontSize = (fontSize.value * t.scale).coerceAtLeast(12f).sp,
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

/**
 * Black behind everything for OLED screens. Cards and bars sit a shade above black, keeping a hint of
 * their own tone, so their edges still show.
 */
private fun SkinColors.inTrueBlack(): SkinColors {
    fun raised(c: Color, lift: Float) = Color(Colors.mix(0xFF000000.toInt(), c.toArgbInt(), lift))
    return copy(
        background = Color.Black,
        card = raised(card, 0.45f),
        bar = if (bar == background) Color.Black else raised(bar, 0.45f),
        line = raised(line, 0.6f),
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

/** The skin's colours for one side, with the wallpaper's, an accent and true black laid over them where asked for. */
private fun Skin.ownColors(context: android.content.Context, systemDark: Boolean, accent: String?, trueBlack: Boolean): SkinColors {
    val isDark = isDark(systemDark)
    val resolved = palette(systemDark).resolve(isDark, surface.tonalTint)
    val base = if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        resolved.withDynamic(if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context))
    } else {
        resolved
    }
    val accented = if (accent != null) base.withAccent(accent) else base
    return if (trueBlack && isDark) accented.inTrueBlack() else accented
}

/** The skin with the colours [SkinTheme] would end up with, standing still: for small pictures of it. */
internal fun Skin.still(context: android.content.Context, systemDark: Boolean, accent: String? = null, trueBlack: Boolean = false): ActiveSkin =
    finished(ownColors(context, systemDark, accent, trueBlack), systemDark)

/** This skin with [colors] as its main ones: every part filled in and made to read. */
internal fun Skin.finished(colors: SkinColors, systemDark: Boolean): ActiveSkin {
    val glass = style == SkinStyle.GLASS
    val all = colors.withParts(palette(systemDark).parts, bars, glass)
    return ActiveSkin(this, all.readableIn(this), if (glass) all.readableIn(this, onGlass = true) else null)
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
    trueBlack: Boolean = false,
    content: @Composable () -> Unit,
) {
    val systemDark = app.strata.settings.wantsDark()
    val isDark = skin.isDark(systemDark)
    val context = LocalContext.current
    // Android's own "Remove animations" wins over the skin and over the choice on the Skins screen.
    val systemOff = rememberSystemMotionOff()
    val motion = remember(skin.motion, motionChoice, systemOff) {
        if (systemOff) SkinMotion(MotionStyle.NONE, 1f) else motionChoice.resolve(skin.motion)
    }
    val target = remember(skin, isDark, accent, trueBlack) {
        skin.ownColors(context, systemDark, accent, trueBlack)
    }
    val morphed = target.morphing(motion)
    val active = remember(morphed, systemDark, skin) { skin.finished(morphed, systemDark) }
    val scheme = remember(active.colors) { active.colors.toScheme() }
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
    CompositionLocalProvider(LocalSkin provides active, LocalMotion provides motion) {
        MaterialTheme(colorScheme = scheme, shapes = shapes, typography = typography, content = content)
    }
}

/** The page background: flat colour, the skin's gradient or photo faded toward it, then its drawn scene. */
@Composable
fun SkinBackdrop(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val active = LocalSkin.current
    val backdrop = active.skin.backdrop
    Box(modifier.fillMaxSize().background(active.colors.background)) {
        var covered = false
        var fade = backdrop.dim
        if (backdrop.kind == BackdropKind.GRADIENT && backdrop.colors.size >= 2) {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(backdrop.stops(active.colors.isDark).map { it.toColor() })))
            covered = true
            fade = remember(active) {
                Readability.gradientFade(active.skin, active.colors.background.toArgbInt(), active.colors.card.toArgbInt(), active.colors.isDark)
            }
        } else if (backdrop.kind == BackdropKind.PHOTO && backdrop.image.isNotEmpty()) {
            val photo = rememberBackdropPhoto(backdrop.image)
            if (photo != null) {
                Image(
                    bitmap = photo,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().then(if (backdrop.blur > 0) Modifier.blur(backdrop.blur.dp) else Modifier),
                )
                covered = true
                // A photo knows nothing of the skin: it fades a little more than asked where words wouldn't read on it.
                val tones = rememberPhotoTones(backdrop.image)
                fade = remember(tones, active.colors, backdrop.dim) {
                    val c = active.colors
                    Readability.fade(tones, c.background.toArgbInt(), c.text.toArgbInt(), c.textSecondary.toArgbInt(), backdrop.dim)
                }
            }
        }
        if (covered && fade > 0f) {
            Box(Modifier.fillMaxSize().background(active.colors.background.copy(alpha = fade)))
        }
        if (backdrop.scene != Scene.NONE) SceneLayer(backdrop.scene, active.colors, active.pages, Modifier.fillMaxSize())
        // Text and icons drawn straight on the backdrop take the skin's text colour.
        CompositionLocalProvider(LocalContentColor provides active.colors.text, content = content)
    }
}

/** Card look from the skin: translucent fill, optional outline, skin corner radius (or [corner], while pressed). */
@Composable
fun Modifier.skinCard(corner: Dp? = null): Modifier {
    val active = LocalSkin.current
    val shape = RoundedCornerShape(corner ?: active.skin.shape.card.dp)
    if (active.skin.style == SkinStyle.SOFT) return softRaised(shape).clip(shape).background(active.colors.card)
    val fill = active.colors.card.copy(alpha = active.skin.surface.cardOpacity)
    val outline = active.skin.surface.outline
    val base = clip(shape).background(fill)
    return if (outline > 0f) base.border(outline.dp, active.colors.line.copy(alpha = 0.7f), shape) else base
}

/** Whether the soft raised (neumorphic) look is on. */
@Composable
fun softActive(): Boolean = LocalSkin.current.skin.style == SkinStyle.SOFT

/**
 * Raises a shape out of the background, neumorphic style: a light shadow up and to the left, a dark one
 * down and to the right, both soft. Put it before the shape's own clip and fill; the shadows spill outside.
 */
@Composable
fun Modifier.softRaised(shape: androidx.compose.ui.graphics.Shape, depth: Dp = 5.dp): Modifier {
    val colors = LocalSkin.current.colors
    val base = colors.background
    val lit = if (colors.isDark) androidx.compose.ui.graphics.lerp(base, Color.White, 0.09f) else Color.White.copy(alpha = 0.9f)
    val shade = if (colors.isDark) Color.Black.copy(alpha = 0.55f)
        else androidx.compose.ui.graphics.lerp(base, Color(0xFF16202E), 0.30f).copy(alpha = 0.7f)
    return drawBehind {
        val d = depth.toPx()
        val path = androidx.compose.ui.graphics.Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawBehind)) }.asAndroidPath()
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = base.toArgb() }
        drawIntoCanvas { canvas ->
            paint.setShadowLayer(d * 2f, d, d, shade.toArgb())
            canvas.nativeCanvas.drawPath(path, paint)
            paint.setShadowLayer(d * 2f, -d, -d, lit.toArgb())
            canvas.nativeCanvas.drawPath(path, paint)
        }
    }
}

@Composable
fun skinBarColor(): Color {
    val active = LocalSkin.current
    return active.colors.bar.copy(alpha = active.skin.surface.barOpacity)
}

/** Title bar colours from the skin. [transparent] is for a bar that sits on a surface of its own. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun skinTopBarColors(transparent: Boolean = false): TopAppBarColors {
    val colors = LocalSkin.current.colors
    val fill = if (transparent) Color.Transparent else skinBarColor()
    return TopAppBarDefaults.topAppBarColors(
        containerColor = fill,
        scrolledContainerColor = fill,
        navigationIconContentColor = colors.barIcons,
        titleContentColor = colors.barText,
        actionIconContentColor = colors.barIcons,
    )
}

/** A title as the skin wants it on bars: in capitals if it says so. */
@Composable
fun barTitle(text: String): String = if (LocalSkin.current.skin.bars.upperCase) text.uppercase() else text

/** Colours for a button made of text that sits on the title bar. */
@Composable
fun barTextButtonColors(): ButtonColors = ButtonDefaults.textButtonColors(contentColor = LocalSkin.current.colors.barMark)

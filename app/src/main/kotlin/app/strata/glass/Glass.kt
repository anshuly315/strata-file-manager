package app.strata.glass

import app.strata.skin.toArgbInt
import app.strata.skin.Readability
import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.strata.skin.BackdropKind
import app.strata.skin.LocalSkin
import app.strata.skin.SkinColors
import app.strata.skin.SkinStyle
import app.strata.skin.toColor
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight

/*
 * The liquid-glass surface. From Lede (https://github.com/anshuly315/Lede, GPL-3.0),
 * brief/ui/glass/Glass.kt, which grew out of Brief You and Read You.
 *
 * Ported there from SimpMusic (https://github.com/maxrave-dev/SimpMusic, GPL-3.0), whose
 * LiquidGlass.kt / LiquidGlassContainer.kt draw the same effect with Kyant's `backdrop` library.
 * The effect settings are SimpMusic's; grain, shine and rim follow Lede.
 *
 * How it works: one part of a page is the SOURCE ([glassSource], here the file list), and glass
 * surfaces drawn next to it (never inside it) refract what is behind them. In a skin that isn't
 * glass, or when there is no source on screen, [GlassOrSurface] draws the ordinary surface instead.
 *
 * Changed for Strata: the look comes from the active skin (Skin.glass) instead of a settings page,
 * the source also paints the skin's gradient, and the web-view still picture is left out.
 */

/** The backdrop of the glass source currently on screen (one browser at a time). */
object GlassHost {
    var backdrop by mutableStateOf<LayerBackdrop?>(null)
}

/** Whether the glass look is on: a glass skin, a phone that can draw it (Android 13+), and not saving power. */
@Composable
fun glassActive(): Boolean {
    if (LocalSkin.current.skin.style != SkinStyle.GLASS || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
    PowerSave.watch(androidx.compose.ui.platform.LocalContext.current)
    return !PowerSave.on
}

/**
 * Battery saver, followed live. Blurring what is behind every bar costs power, so while the phone
 * saves power the bars are drawn solid in the skin's colours instead.
 */
object PowerSave {
    var on by mutableStateOf(false)
        private set
    private var watching = false

    fun watch(context: android.content.Context) {
        if (watching) return
        watching = true
        val app = context.applicationContext
        val power = app.getSystemService(android.os.PowerManager::class.java) ?: return
        on = power.isPowerSaveMode
        app.registerReceiver(
            object : android.content.BroadcastReceiver() {
                override fun onReceive(c: android.content.Context, intent: android.content.Intent) { on = power.isPowerSaveMode }
            },
            android.content.IntentFilter(android.os.PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
        )
    }
}

/** Marks this part of the page as what glass surfaces next to it refract. */
@Composable
fun Modifier.glassSource(): Modifier {
    if (!glassActive()) return this
    val active = LocalSkin.current
    val background = active.colors.background
    val gradient = active.skin.backdrop.takeIf { it.kind == BackdropKind.GRADIENT && it.colors.size >= 2 }
    // The same stops and the same fade as SkinBackdrop paints on the page: a skin's light gradient by day.
    val dark = active.colors.isDark
    val wash = remember(gradient, dark) { gradient?.stops(dark)?.map { it.toColor() }?.let { Brush.verticalGradient(it) } }
    val dim = remember(active) {
        if (gradient == null) 0f
        else Readability.gradientFade(active.skin, background.toArgbInt(), active.colors.card.toArgbInt(), dark)
    }
    // A new backdrop whenever what it paints changes, so it never keeps an old skin's colours.
    val backdrop = key(background, wash, dim) {
        rememberLayerBackdrop {
            drawRect(background)
            if (wash != null) {
                drawRect(wash)
                if (dim > 0f) drawRect(background.copy(alpha = dim.coerceIn(0f, 1f)))
            }
            drawContent()
        }
    }
    DisposableEffect(backdrop) {
        GlassHost.backdrop = backdrop
        onDispose { if (GlassHost.backdrop === backdrop) GlassHost.backdrop = null }
    }
    return this.layerBackdrop(backdrop)
}

/** A small square of frosted noise, made once and tiled under the glass's grain. */
private val grainImage: ImageBitmap by lazy {
    val n = 96
    val bmp = android.graphics.Bitmap.createBitmap(n, n, android.graphics.Bitmap.Config.ARGB_8888)
    val rnd = java.util.Random(7)
    for (y in 0 until n) for (x in 0 until n) {
        val v = rnd.nextInt(256)
        val a = 60 + rnd.nextInt(196)
        bmp.setPixel(x, y, android.graphics.Color.argb(a, v, v, v))
    }
    bmp.asImageBitmap()
}

/**
 * The glass effect for any shape, drawn over [backdrop], from the skin's glass settings: blur,
 * frost, tint, colour strength and refraction, plus grain, shine and rim.
 * [overText]: file names scroll right behind this glass, so it turns a little more solid to keep
 * its own text and icons readable.
 */
@Composable
fun Modifier.glass(backdrop: LayerBackdrop, shape: Shape, overText: Boolean = false): Modifier {
    val active = LocalSkin.current
    val look = active.skin.glass
    val isDark = active.colors.isDark
    val scrim = if (isDark) Color.Black else Color.White
    val tint = active.colors.accent
    val blurDp = if (overText) maxOf(look.blur, 10f) else look.blur
    val frost = if (overText) Readability.frostOverText(look, isDark) else look.frost
    val tintAmount = look.tint
    val saturation = look.saturation
    val grain = look.grain
    val shine = look.shine
    val rim = look.rim
    val lens = look.refraction
    // A square bar gets no lens; it bends the page at the bar's ends into streaks.
    val squareShape = shape == RectangleShape || shape == RoundedCornerShape(0.dp)
    val grainBrush = remember { ShaderBrush(ImageShader(grainImage, TileMode.Repeated, TileMode.Repeated)) }
    return this.drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        highlight = { if (rim > 0.01f) Highlight(width = 1.dp, alpha = rim.coerceIn(0f, 1f)) else null },
        effects = {
            vibrancy()
            colorControls(brightness = 0.05f, contrast = 1f, saturation = saturation)
            if (blurDp > 0f) blur(blurDp.dp.toPx())
            if (lens && !squareShape) lens(size.minDimension / 4f, size.minDimension / 2f, false)
        },
        onDrawBackdrop = { drawBackdrop -> drawBackdrop() },
        onDrawSurface = {
            drawRect(scrim.copy(alpha = frost.coerceIn(0f, 1f)))
            if (tintAmount > 0f) drawRect(tint.copy(alpha = tintAmount.coerceIn(0f, 1f)))
            if (grain > 0f) drawRect(grainBrush, alpha = grain.coerceIn(0f, 1f))
            if (shine > 0f) drawRect(
                Brush.verticalGradient(
                    0f to Color.White.copy(alpha = shine.coerceIn(0f, 1f)),
                    0.45f to Color.White.copy(alpha = (shine * 0.25f).coerceIn(0f, 1f)),
                    1f to Color.Transparent,
                ),
            )
        },
    )
}

/**
 * Glass in a glass skin with a source on screen; otherwise the normal surface. Inside, [LocalSkin]'s bar colours are those
 * that read on whichever of the two is drawn, and [ink] picks the content's colour from them.
 */
@Composable
fun GlassOrSurface(
    shape: Shape,
    color: Color,
    ink: (SkinColors) -> Color,
    modifier: Modifier = Modifier,
    tonalElevation: Dp = 0.dp,
    shadowElevation: Dp = 0.dp,
    /** The glass sits over file names. */
    overText: Boolean = false,
    content: @Composable () -> Unit,
) {
    val backdrop = GlassHost.backdrop
    if (glassActive() && backdrop != null) {
        Box(modifier.glass(backdrop, shape, overText)) {
            val skin = LocalSkin.current.onGlass
            CompositionLocalProvider(LocalSkin provides skin, LocalContentColor provides ink(skin.colors), content = content)
        }
    } else {
        Surface(
            modifier = modifier,
            shape = shape,
            color = color,
            contentColor = ink(LocalSkin.current.colors),
            tonalElevation = tonalElevation,
            shadowElevation = shadowElevation,
            content = content,
        )
    }
}

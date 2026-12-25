package app.strata.skin

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.random.Random

/**
 * The drawings a skin can lay behind the files. Each is drawn here, in the skin's own colours,
 * and stays still. The same seed is used every time, so a scene never jumps around.
 */
@Composable
internal fun SceneLayer(scene: Scene, colors: SkinColors, pages: List<Int>, modifier: Modifier = Modifier) {
    val calm = remember(colors, pages) { Calm(pages, colors.textSecondary.toArgbInt()) }
    Canvas(modifier) {
        when (scene) {
            Scene.NONE -> Unit
            Scene.GRID -> grid(colors, calm)
            Scene.DOTS -> dots(colors)
            Scene.STARS -> stars(colors, calm)
            Scene.SUNSET -> sunset(colors, calm)
            Scene.PETALS -> petals(colors, calm)
            Scene.SNOW -> snow(colors, calm)
        }
    }
}

private fun DrawScope.grid(c: SkinColors, calm: Calm) {
    val step = 22.dp.toPx()
    val thin = c.line.copy(alpha = 0.28f)
    val bold = c.line.copy(alpha = calm.shape(c.line, 0.6f))
    var i = 0
    var x = 0f
    while (x <= size.width) {
        val major = i % 5 == 0
        drawLine(if (major) bold else thin, Offset(x, 0f), Offset(x, size.height), if (major) 1.dp.toPx() else 1f)
        x += step
        i++
    }
    i = 0
    var y = 0f
    while (y <= size.height) {
        val major = i % 5 == 0
        drawLine(if (major) bold else thin, Offset(0f, y), Offset(size.width, y), if (major) 1.dp.toPx() else 1f)
        y += step
        i++
    }
}

/** Holds a scene back to where the quietest words, sizes and dates, still read when they cross it. */
private class Calm(private val pages: List<Int>, private val words: Int) {
    /** How strongly a shape in [mark], big enough to lie behind whole words, may show: up to [wanted]. */
    fun shape(mark: Color, wanted: Float): Float = Readability.calm(mark.toArgbInt(), pages, words, wanted)

    /** The same for specks smaller than a letter, which may be stronger. */
    fun speck(mark: Color, wanted: Float): Float = Readability.calm(mark.toArgbInt(), pages, words, wanted, Readability.MARK)
}

private fun DrawScope.dots(c: SkinColors) {
    val step = 14.dp.toPx()
    val points = ArrayList<Offset>()
    var y = step / 2
    while (y < size.height) {
        var x = step / 2
        while (x < size.width) {
            points += Offset(x, y)
            x += step
        }
        y += step
    }
    drawPoints(points, PointMode.Points, c.text.copy(alpha = 0.13f), strokeWidth = 2.6.dp.toPx(), cap = StrokeCap.Round)
}

private fun DrawScope.stars(c: SkinColors, calm: Calm) {
    val random = Random(11)
    val light = if (c.isDark) c.text else c.textSecondary
    val most = calm.speck(light, 0.85f)
    repeat(150) {
        // More stars toward the top of the sky.
        val y = random.nextFloat().let { it * it } * size.height
        val x = random.nextFloat() * size.width
        drawCircle(light, (0.5f + random.nextFloat() * 1.2f).dp.toPx(), Offset(x, y), alpha = (0.2f + random.nextFloat() * 0.65f).coerceAtMost(most))
    }
    val r = 30.dp.toPx()
    val centre = Offset(size.width * 0.78f, size.height * 0.17f)
    val moon = lerpColor(light, c.accent3, 0.25f)
    drawCircle(Brush.radialGradient(listOf(moon.copy(alpha = 0.22f), Color.Transparent), centre, r * 2.6f), r * 2.6f, centre)
    // A crescent: the disc with a second disc bitten out of it.
    val disc = Path().apply { addOval(Rect(centre, r)) }
    val bite = Path().apply { addOval(Rect(Offset(centre.x - r * 0.42f, centre.y - r * 0.18f), r * 0.92f)) }
    drawPath(Path.combine(PathOperation.Difference, disc, bite), moon, alpha = calm.shape(moon, 0.92f))
}

private fun DrawScope.sunset(c: SkinColors, calm: Calm) {
    val horizon = size.height * 0.62f
    val r = size.width * 0.27f
    val centre = Offset(size.width / 2f, horizon - r * 0.3f)
    val sun = Brush.verticalGradient(listOf(c.accent3, c.accent), startY = centre.y - r, endY = centre.y + r)
    drawCircle(Brush.radialGradient(listOf(c.accent.copy(alpha = calm.shape(c.accent, 0.28f)), Color.Transparent), centre, r * 1.9f), r * 1.9f, centre)
    // Names and dates run across the sun, so it glows behind them instead of blazing.
    val sunlight = minOf(calm.shape(c.accent, 1f), calm.shape(c.accent3, 1f))
    // The sun is drawn in slices, with gaps that widen toward the horizon.
    var top = centre.y - r
    for (i in 0 until 7) {
        val gapTop = centre.y + r * (0.02f + i * 0.14f)
        val gap = r * (0.025f + i * 0.016f)
        val bottom = minOf(gapTop, horizon)
        if (bottom > top) clipRect(0f, top, size.width, bottom) { drawCircle(sun, r, centre, alpha = sunlight) }
        top = gapTop + gap
        if (top >= horizon) break
    }
    val lines = c.accent2.copy(alpha = calm.shape(c.accent2, 0.55f))
    val w = 1.2.dp.toPx()
    clipRect(0f, horizon, size.width, size.height) {
        val ground = size.height - horizon
        for (k in 1..10) {
            val y = horizon + ground * (k / 10f) * (k / 10f)
            drawLine(lines, Offset(0f, y), Offset(size.width, y), w)
        }
        for (j in -9..9) {
            drawLine(lines, Offset(size.width / 2f + j * size.width * 0.03f, horizon), Offset(size.width / 2f + j * size.width * 0.26f, size.height), w)
        }
    }
    drawLine(c.accent, Offset(0f, horizon), Offset(size.width, horizon), 2.dp.toPx())
}

private fun DrawScope.petals(c: SkinColors, calm: Calm) {
    val random = Random(5)
    // Leaves drift behind the words, so they stay faint and never as strong as what is written over them.
    val most = minOf(calm.shape(c.accent, 0.3f), calm.shape(c.accent3, 0.3f))
    repeat(46) {
        val length = (9f + random.nextFloat() * 11f).dp.toPx()
        val width = length * 0.5f
        val x = random.nextFloat() * size.width
        val y = random.nextFloat() * size.height
        val colour = lerpColor(c.accent, c.accent3, random.nextFloat() * 0.35f)
        val petal = Path().apply {
            moveTo(0f, -length / 2f)
            quadraticTo(width, 0f, 0f, length / 2f)
            quadraticTo(-width, 0f, 0f, -length / 2f)
            close()
        }
        translate(x, y) {
            rotate(random.nextFloat() * 360f, Offset.Zero) {
                drawPath(petal, colour, alpha = (0.12f + random.nextFloat() * 0.18f).coerceAtMost(most))
            }
        }
    }
}

private fun DrawScope.snow(c: SkinColors, calm: Calm) {
    // A line of firs along the bottom edge.
    val trees = 9
    val tree = c.accent2.copy(alpha = calm.shape(c.accent2, if (c.isDark) 0.28f else 0.2f))
    val random = Random(3)
    for (i in 0 until trees) {
        val cx = size.width * (i + 0.5f) / trees + (random.nextFloat() - 0.5f) * 18.dp.toPx()
        val height = (64f + random.nextFloat() * 56f).dp.toPx()
        val half = height * 0.3f
        val path = Path()
        // Three tiers, each a little wider than the one above.
        for (tier in 0 until 3) {
            val top = size.height - height + tier * height * 0.24f
            val bottom = top + height * 0.5f
            val reach = half * (0.55f + tier * 0.225f)
            path.moveTo(cx, top)
            path.lineTo(cx + reach, bottom)
            path.lineTo(cx - reach, bottom)
            path.close()
        }
        drawPath(path, tree)
        drawRect(tree, Offset(cx - half * 0.1f, size.height - height * 0.14f), androidx.compose.ui.geometry.Size(half * 0.2f, height * 0.14f))
    }
    val flake = if (c.isDark) Color.White else c.line
    val most = calm.speck(flake, 1f)
    repeat(120) {
        drawCircle(
            flake,
            (0.9f + random.nextFloat() * 2.3f).dp.toPx(),
            Offset(random.nextFloat() * size.width, random.nextFloat() * size.height),
            alpha = (if (c.isDark) 0.25f + random.nextFloat() * 0.6f else 0.5f + random.nextFloat() * 0.5f).coerceAtMost(most),
        )
    }
}

private fun lerpColor(a: Color, b: Color, t: Float): Color = androidx.compose.ui.graphics.lerp(a, b, t)

/** Photos chosen as a skin's backdrop: copied into the app's own storage, read small, kept in memory. */
internal object BackdropPhotos {
    private val cache = LruCache<String, ImageBitmap>(2)

    fun cached(path: String): ImageBitmap? = cache.get(path)

    fun load(path: String): ImageBitmap? {
        val bitmap = decode(path, 1600) ?: return null
        return bitmap.asImageBitmap().also { cache.put(path, it) }
    }

    /** The photo's pixels at thumbnail size, for working out its colours. */
    fun pixels(path: String): IntArray? {
        val bitmap = decode(path, 96) ?: return null
        return IntArray(bitmap.width * bitmap.height).also { bitmap.getPixels(it, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height) }
    }

    /** Copies the picked image into app storage and returns where it now lives, or null if it can't be read. */
    fun keep(context: Context, uri: Uri): String? = try {
        val dir = File(context.filesDir, "backdrops").apply { mkdirs() }
        val file = File(dir, "photo-${System.currentTimeMillis()}")
        context.contentResolver.openInputStream(uri)!!.use { input -> file.outputStream().use { input.copyTo(it) } }
        if (decode(file.path, 96) == null) {
            file.delete()
            null
        } else {
            file.path
        }
    } catch (_: Exception) {
        null
    }

    private fun decode(path: String, longest: Int): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > longest) sample *= 2
        val raw = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
        // Camera photos are often stored sideways with a note saying how to turn them.
        val turn = when (ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (raw == null || turn == 0f) raw else Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postRotate(turn) }, true)
    } catch (_: Throwable) {
        null
    }
}

@Composable
internal fun rememberBackdropPhoto(path: String): ImageBitmap? {
    val state = produceState(BackdropPhotos.cached(path), path) {
        value = BackdropPhotos.cached(path) ?: withContext(Dispatchers.IO) { BackdropPhotos.load(path) }
    }
    return state.value
}

/** The darkest and lightest tones of the photo at [path], empty until they are known. */
@Composable
internal fun rememberPhotoTones(path: String): List<Int> {
    val state = produceState(emptyList<Int>(), path) {
        value = withContext(Dispatchers.IO) { BackdropPhotos.pixels(path)?.let(Readability::tones).orEmpty() }
    }
    return state.value
}

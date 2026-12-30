package app.strata.tools

import app.strata.motion.BackSwipe
import kotlin.math.roundToInt
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import app.strata.feel.unspoken
import app.strata.feel.slides
import app.strata.feel.ChoiceChip
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.strata.browser.BrowserViewModel
import app.strata.motion.MovingDialog
import app.strata.skin.LocalSkin
import app.strata.vfs.JpegDetails
import app.strata.vfs.Paths
import app.strata.vfs.Trash
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

/** The changes made to a photo, all undoable until it is saved. */
private data class PhotoLook(
    /** Quarter turns to the right. */
    val turns: Int = 0,
    val flip: Boolean = false,
    /** The part that is kept, as shares of the turned picture. */
    val crop: Rect = WHOLE,
    /** -1 to 1 each. */
    val light: Float = 0f,
    val contrast: Float = 0f,
    val colour: Float = 0f,
    val warmth: Float = 0f,
    /** What was drawn on it, placed on the turned picture. */
    val marks: List<Mark> = emptyList(),
) {
    val recoloured: Boolean get() = light != 0f || contrast != 0f || colour != 0f || warmth != 0f
    val onlyTurned: Boolean get() = !flip && crop == WHOLE && !recoloured && marks.isEmpty()

    fun colours(): FloatArray {
        val m = ColorMatrix().apply { setSaturation(1f + colour) }
        val c = if (contrast >= 0) 1f + contrast * 0.8f else 1f + contrast * 0.6f
        val lift = 128f * (1f - c) + light * 80f
        m.postConcat(ColorMatrix(floatArrayOf(c, 0f, 0f, 0f, lift + warmth * 22f, 0f, c, 0f, 0f, lift, 0f, 0f, c, 0f, lift - warmth * 22f, 0f, 0f, 0f, 1f, 0f)))
        return m.array
    }

    companion object { val WHOLE = Rect(0f, 0f, 1f, 1f) }
}

private fun turned(b: Bitmap, look: PhotoLook): Bitmap =
    if (look.turns % 4 == 0 && !look.flip) b
    else Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { if (look.flip) postScale(-1f, 1f); postRotate(90f * look.turns) }, true)

/** Which camera notes go along to an edited copy. Its size, thumbnail and turn no longer fit, so those don't. */
private val KEPT_NOTES = listOf(
    ExifInterface.TAG_DATETIME, ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_DATETIME_DIGITIZED, "OffsetTimeOriginal", ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL,
    ExifInterface.TAG_F_NUMBER, ExifInterface.TAG_EXPOSURE_TIME, ExifInterface.TAG_ISO_SPEED_RATINGS, ExifInterface.TAG_FOCAL_LENGTH, ExifInterface.TAG_FLASH,
    ExifInterface.TAG_WHITE_BALANCE, ExifInterface.TAG_IMAGE_DESCRIPTION, ExifInterface.TAG_ARTIST, ExifInterface.TAG_COPYRIGHT,
    ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF, ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF,
    ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF, ExifInterface.TAG_GPS_DATESTAMP, ExifInterface.TAG_GPS_TIMESTAMP,
)

private val GPS_NOTES = listOf(
    ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF, ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF,
    ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF, ExifInterface.TAG_GPS_DATESTAMP, ExifInterface.TAG_GPS_TIMESTAMP,
    ExifInterface.TAG_GPS_PROCESSING_METHOD, ExifInterface.TAG_GPS_AREA_INFORMATION, ExifInterface.TAG_GPS_DEST_LATITUDE, ExifInterface.TAG_GPS_DEST_LATITUDE_REF,
    ExifInterface.TAG_GPS_DEST_LONGITUDE, ExifInterface.TAG_GPS_DEST_LONGITUDE_REF, ExifInterface.TAG_GPS_IMG_DIRECTION, ExifInterface.TAG_GPS_IMG_DIRECTION_REF,
    ExifInterface.TAG_GPS_SPEED, ExifInterface.TAG_GPS_SPEED_REF, ExifInterface.TAG_GPS_TRACK, ExifInterface.TAG_GPS_TRACK_REF,
    ExifInterface.TAG_GPS_DEST_BEARING, ExifInterface.TAG_GPS_DEST_BEARING_REF, ExifInterface.TAG_GPS_DEST_DISTANCE, ExifInterface.TAG_GPS_DEST_DISTANCE_REF,
    ExifInterface.TAG_GPS_MAP_DATUM, ExifInterface.TAG_GPS_DOP, ExifInterface.TAG_GPS_MEASURE_MODE, ExifInterface.TAG_GPS_SATELLITES, ExifInterface.TAG_GPS_STATUS, ExifInterface.TAG_GPS_DIFFERENTIAL,
)

private fun turnOf(path: String): Int = when (runCatching { ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }.getOrDefault(1)) {
    ExifInterface.ORIENTATION_ROTATE_90 -> 1
    ExifInterface.ORIENTATION_ROTATE_180 -> 2
    ExifInterface.ORIENTATION_ROTATE_270 -> 3
    else -> 0
}

private fun isJpeg(file: File) = file.length() > 2 && file.inputStream().use { it.read() == 0xFF && it.read() == 0xD8 }

/** A name beside [file] that isn't taken: "photo (edited).jpg", "photo (edited 2).jpg"… */
private fun beside(file: File, type: String): File {
    val base = file.nameWithoutExtension
    var n = 1
    while (true) File(file.parentFile, "$base (edited${if (n > 1) " $n" else ""}).$type").let { if (!it.exists()) return it else n++ }
}

/** Puts [made] in the place of [file], whose old form goes to [bin] first when that is on. Changes nothing if either can't be done. */
private suspend fun swap(file: File, made: File, bin: Trash?) {
    if (bin != null && !bin.put(file.path)) {
        throw java.io.IOException("The old photo couldn't go to the recycle bin, so nothing was changed. Save it as a new photo instead")
    }
    app.strata.vfs.putInPlace(made, file)
}

/**
 * Writes the photo at [path] with [look]: beside it, or in its place. A JPEG that was only turned is not made again;
 * only its note on which way up it is changes, so nothing of the picture is lost. Returns the file and what to say.
 */
private suspend fun save(path: String, look: PhotoLook, replace: Boolean, bin: Trash?): Pair<File, String> = withContext(Dispatchers.IO) {
    val file = File(path)
    val jpeg = isJpeg(file)
    val temp = File(file.parentFile, ".strata-photo-${System.nanoTime().toString(36)}")
    try {
        if (jpeg && look.onlyTurned) {
            val target = if (replace) file else beside(file, file.extension.ifEmpty { "jpg" })
            file.copyTo(temp, overwrite = true)
            val exif = ExifInterface(temp.path)
            val now = (turnOf(path) + look.turns) % 4
            exif.setAttribute(ExifInterface.TAG_ORIENTATION, listOf(1, 6, 3, 8)[now].toString())
            exif.saveAttributes()
            if (replace) swap(file, temp, bin) else if (!temp.renameTo(target)) throw java.io.IOException("Couldn't write beside the photo")
            return@withContext target to if (replace) "Turned" else "Saved as ${target.name}"
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0) throw java.io.IOException("Android can't read this picture")
        // The picture is held in memory twice while it is made. One too large for that comes out smaller, and it says so.
        val room = Runtime.getRuntime().let { it.maxMemory() - (it.totalMemory() - it.freeMemory()) }.coerceAtLeast(96L shl 20) * 7 / 10
        var sample = 1
        while (bounds.outWidth.toLong() * bounds.outHeight * 4 / (sample * sample) * 2 > maxOf(room, 220L shl 20)) sample *= 2
        val raw = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: throw java.io.IOException("Android can't read this picture")
        val whole = turned(raw, PhotoLook(turns = turnOf(path))).let { turned(it, look) }
        val x = (look.crop.left * whole.width).toInt().coerceIn(0, whole.width - 1)
        val y = (look.crop.top * whole.height).toInt().coerceIn(0, whole.height - 1)
        val w = (look.crop.width * whole.width).toInt().coerceIn(1, whole.width - x)
        val h = (look.crop.height * whole.height).toInt().coerceIn(1, whole.height - y)
        val clear = whole.hasAlpha()
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(whole, -x.toFloat(), -y.toFloat(), Paint().apply { if (look.recoloured) colorFilter = ColorMatrixColorFilter(look.colours()) })
        if (look.marks.isNotEmpty()) Canvas(out).let { canvas ->
            canvas.translate(-x.toFloat(), -y.toFloat())
            drawMarks(canvas, look.marks, whole.width.toFloat(), whole.height.toFloat(), BlurStore(whole), if (look.recoloured) ColorMatrixColorFilter(look.colours()) else null)
        }
        val type = file.extension.lowercase()
        // Kinds Android can't write come out as a new JPEG or PNG beside the old picture.
        val (kind, ending) = when {
            type == "png" || (clear && type != "webp") -> Bitmap.CompressFormat.PNG to "png"
            type == "webp" -> @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP to "webp"
            else -> Bitmap.CompressFormat.JPEG to if (type in setOf("jpg", "jpeg")) file.extension else "jpg"
        }
        val inPlace = replace && ending.equals(file.extension, ignoreCase = true)
        temp.outputStream().use { if (!out.compress(kind, 95, it)) throw java.io.IOException("Couldn't write the picture") }
        if (kind == Bitmap.CompressFormat.JPEG && jpeg) runCatching {
            val from = ExifInterface(path)
            val to = ExifInterface(temp.path)
            for (note in KEPT_NOTES) from.getAttribute(note)?.let { to.setAttribute(note, it) }
            to.setAttribute(ExifInterface.TAG_ORIENTATION, "1")
            to.saveAttributes()
        }
        val target = if (inPlace) file else beside(file, ending)
        if (inPlace) swap(file, temp, bin) else if (!temp.renameTo(target)) throw java.io.IOException("Couldn't write beside the photo")
        target to (if (inPlace) "Saved" else "Saved as ${target.name}") + if (sample > 1) " at ${w}×$h: the full size is too large for this phone's memory" else ""
    } finally {
        temp.delete()
    }
}

/** Turn, flip, crop, light and drawing for one photo. Nothing is written until Save. */
@Composable
fun PhotoEditScreen(path: String, binOn: Boolean, onClose: () -> Unit, onSaved: (path: String, note: String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val base by produceState<Bitmap?>(null, path) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, bounds)
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1800) sample *= 2
                BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })?.let { turned(it, PhotoLook(turns = turnOf(path))) }
            }.getOrNull()
        }
    }
    var look by remember { mutableStateOf(PhotoLook()) }
    var shape by remember { mutableIntStateOf(0) }
    var drawing by remember { mutableStateOf(false) }
    var pencil by remember { mutableStateOf(Pencil()) }
    var undone by remember { mutableStateOf(emptyList<Mark>()) }
    var saving by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var askLeave by remember { mutableStateOf(false) }
    fun leave() { if (saving) return; if (look == PhotoLook()) onClose() else askLeave = true }
    val unchanged = look == PhotoLook() && !saving
    BackHandler(!unchanged) { leave() }
    BackSwipe(enabled = unchanged) { leave() }
    val shown = remember(base, look.turns, look.flip) { base?.let { turned(it, look) } }

    val blurs = remember(shown) { shown?.let { BlurStore(it) } }

    fun store(replace: Boolean) {
        saving = true
        problem = null
        scope.launch {
            try {
                val (file, note) = save(path, look, replace, if (binOn) app.strata.browser.Bins.trash(context) else null)
                rescan(context, listOf(file.path))
                onSaved(file.path, note)
            } catch (e: OutOfMemoryError) {
                problem = "The photo is too large for this phone's memory"
            } catch (e: Exception) {
                problem = e.message ?: "The photo couldn't be saved"
            }
            saving = false
        }
    }

    // Drags beside the controls stop here instead of turning the pages of the viewer behind.
    Column(Modifier.fillMaxSize().pointerInput(Unit) { detectDragGestures { event, _ -> event.consume() } }.background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = ::leave) { Icon(Icons.Filled.Close, contentDescription = "Leave without saving", tint = Color.White) }
            Text(problem ?: "Edit photo", color = if (problem != null) Color(0xFFFFB4AB) else Color.White, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (saving) CircularProgressIndicator(Modifier.size(24.dp), color = Color.White) else if (look != PhotoLook()) {
                TextButton(onClick = { store(true) }) { Text("Replace", color = Color.White) }
                TextButton(onClick = { store(false) }) { Text("Save a copy", color = Color.White) }
            }
            Spacer(Modifier.width(4.dp))
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
            val picture = shown
            if (picture == null) CircularProgressIndicator(color = Color.White) else {
                val fit = minOf(maxWidth.value / picture.width, maxHeight.value / picture.height)
                val ratio = SHAPES[shape].second
                Box(Modifier.size((picture.width * fit).dp, (picture.height * fit).dp)) {
                    Image(
                        picture.asImageBitmap(), contentDescription = Paths.name(path), contentScale = ContentScale.FillBounds,
                        colorFilter = if (look.recoloured) ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix(look.colours())) else null,
                        modifier = Modifier.fillMaxSize(),
                    )
                    blurs?.let { store ->
                        DrawLayer(look.marks, look.crop, store, if (look.recoloured) ColorMatrixColorFilter(look.colours()) else null, pencil.takeIf { drawing && !saving }) {
                            look = look.copy(marks = it)
                            undone = emptyList()
                        }
                    }
                    if (!drawing) CropFrame(look.crop, ratio?.let { it * picture.height / picture.width }) { look = look.copy(crop = it) }
                }
            }
        }
        val slide = rememberScrollState()
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).verticalScroll(rememberScrollState(), enabled = false)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((label, page) in listOf("Adjust" to false, "Draw" to true)) TextButton(onClick = { drawing = page }, modifier = Modifier.semantics { role = Role.Tab; selected = drawing == page }) {
                    Text(label, color = Color.White.copy(alpha = if (drawing == page) 1f else 0.55f), fontWeight = if (drawing == page) FontWeight.Bold else FontWeight.Normal)
                }
            }
            if (drawing) {
                DrawControls(
                    pencil, { pencil = it }, canUndo = look.marks.isNotEmpty(), canRedo = undone.isNotEmpty(),
                    onUndo = { undone = undone + look.marks.last(); look = look.copy(marks = look.marks.dropLast(1)) },
                    onRedo = { look = look.copy(marks = look.marks + undone.last()); undone = undone.dropLast(1) },
                )
                return@Column
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(slide), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                fun turn(by: Int) { look = look.copy(turns = (look.turns + by + 4) % 4, crop = PhotoLook.WHOLE, marks = look.marks.map { it.turned(by) }); undone = emptyList(); shape = 0 }
                IconButton(onClick = { turn(-1) }) { Icon(Icons.AutoMirrored.Filled.RotateLeft, contentDescription = "Turn left", tint = Color.White) }
                IconButton(onClick = { turn(1) }) { Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = "Turn right", tint = Color.White) }
                // Flipped as it is seen: a picture on its side is turned the other way after the flip.
                IconButton(onClick = { look = look.copy(flip = !look.flip, turns = (4 - look.turns) % 4, crop = PhotoLook.WHOLE, marks = look.marks.map { it.flipped() }); undone = emptyList(); shape = 0 }) {
                    Icon(Icons.Filled.Flip, contentDescription = "Flip", tint = Color.White)
                }
                SHAPES.forEachIndexed { i, (label, ratio) ->
                    ChoiceChip(
                        selected = shape == i,
                        onClick = { shape = i; look = look.copy(crop = ratio?.let { r -> shown?.let { p -> centred(r * p.height / p.width) } } ?: PhotoLook.WHOLE) },
                        label = { Text(label) },
                        colors = FilterChipDefaults.filterChipColors(labelColor = Color.White),
                    )
                }
            }
            @Composable
            fun dial(label: String, value: Float, set: (Float) -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, color = Color.White, style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(80.dp).unspoken())
                Slider(value, { set(if (kotlin.math.abs(it) < 0.04f) 0f else it) }, valueRange = -1f..1f, modifier = Modifier.weight(1f).slides(label, dialWords(value)))
            }
            dial("Light", look.light) { look = look.copy(light = it) }
            dial("Contrast", look.contrast) { look = look.copy(contrast = it) }
            dial("Colour", look.colour) { look = look.copy(colour = it) }
            dial("Warmth", look.warmth) { look = look.copy(warmth = it) }
        }
    }
    if (askLeave) MovingDialog(
        onDismissRequest = { askLeave = false },
        title = { Text("Leave without saving?") },
        text = { Text("The photo stays as it was.") },
        confirmButton = { TextButton(onClick = { askLeave = false; onClose() }) { Text("Leave") } },
        dismissButton = { TextButton(onClick = { askLeave = false }) { Text("Keep editing") } },
    )
}

private val SHAPES = listOf<Pair<String, Float?>>("Free" to null, "Square" to 1f, "4:3" to 4f / 3, "3:4" to 3f / 4, "16:9" to 16f / 9, "9:16" to 9f / 16)

/** The largest frame in the middle whose width is [ratio] times its height, in shares of the picture. */
private fun centred(ratio: Float): Rect {
    val w = minOf(1f, ratio)
    val h = minOf(1f, 1f / ratio)
    return Rect((1 - w) / 2, (1 - h) / 2, (1 + w) / 2, (1 + h) / 2)
}

/** A dial from -1 to 1 in words. */
internal fun dialWords(value: Float): String = (value * 100).roundToInt().let { if (it == 0) "unchanged" else if (it > 0) "plus $it" else "minus ${-it}" }

/** The frame round what is kept: drag a corner or an edge to size it, the middle to move it. [ratio] holds its shape. */
@Composable
private fun CropFrame(crop: Rect, ratio: Float?, onChange: (Rect) -> Unit) {
    val now by rememberUpdatedState(crop)
    val change by rememberUpdatedState(onChange)
    val reach = with(LocalDensity.current) { 32.dp.toPx() }
    Box(
        Modifier.fillMaxSize()
            .pointerInput(ratio) {
                var left = false; var top = false; var right = false; var bottom = false; var move = false
                detectDragGestures(
                    onDragStart = { at ->
                        val r = Rect(now.left * size.width, now.top * size.height, now.right * size.width, now.bottom * size.height)
                        left = kotlin.math.abs(at.x - r.left) < reach; right = !left && kotlin.math.abs(at.x - r.right) < reach
                        top = kotlin.math.abs(at.y - r.top) < reach; bottom = !top && kotlin.math.abs(at.y - r.bottom) < reach
                        // With a fixed shape only the corners size the frame.
                        if (ratio != null && !((left || right) && (top || bottom))) { left = false; right = false; top = false; bottom = false }
                        move = !left && !right && !top && !bottom && r.contains(at)
                    },
                ) { event, by ->
                    event.consume()
                    val dx = by.x / size.width
                    val dy = by.y / size.height
                    val r = now
                    if (move) {
                        val x = dx.coerceIn(-r.left, 1f - r.right)
                        val y = dy.coerceIn(-r.top, 1f - r.bottom)
                        change(r.translate(Offset(x, y)))
                    } else if (ratio == null) {
                        change(Rect(
                            if (left) (r.left + dx).coerceIn(0f, r.right - LEAST) else r.left, if (top) (r.top + dy).coerceIn(0f, r.bottom - LEAST) else r.top,
                            if (right) (r.right + dx).coerceIn(r.left + LEAST, 1f) else r.right, if (bottom) (r.bottom + dy).coerceIn(r.top + LEAST, 1f) else r.bottom,
                        ))
                    } else if (left || right) {
                        // The corner across stays put and the frame grows as far as the picture reaches.
                        val most = minOf(if (left) r.right else 1f - r.left, (if (top) r.bottom else 1f - r.top) * ratio)
                        val w = (r.width + if (left) -dx else dx).coerceIn(minOf(LEAST, most), most)
                        val h = w / ratio
                        change(Rect(if (left) r.right - w else r.left, if (top) r.bottom - h else r.top, if (left) r.right else r.left + w, if (top) r.bottom else r.top + h))
                    }
                }
            }
            .drawWithContent {
                drawContent()
                val r = Rect(crop.left * size.width, crop.top * size.height, crop.right * size.width, crop.bottom * size.height)
                val shade = Color.Black.copy(alpha = 0.55f)
                drawRect(shade, Offset.Zero, Size(size.width, r.top))
                drawRect(shade, Offset(0f, r.bottom), Size(size.width, size.height - r.bottom))
                drawRect(shade, Offset(0f, r.top), Size(r.left, r.height))
                drawRect(shade, Offset(r.right, r.top), Size(size.width - r.right, r.height))
                drawRect(Color.White, r.topLeft, r.size, style = Stroke(1.5.dp.toPx()))
                for (i in 1..2) {
                    drawLine(Color.White.copy(alpha = 0.35f), Offset(r.left + r.width * i / 3, r.top), Offset(r.left + r.width * i / 3, r.bottom))
                    drawLine(Color.White.copy(alpha = 0.35f), Offset(r.left, r.top + r.height * i / 3), Offset(r.right, r.top + r.height * i / 3))
                }
                val arm = 18.dp.toPx()
                val thick = 4.dp.toPx()
                for (x in listOf(r.left, r.right)) for (y in listOf(r.top, r.bottom)) {
                    drawLine(Color.White, Offset(x, y), Offset(if (x == r.left) x + arm else x - arm, y), thick)
                    drawLine(Color.White, Offset(x, y), Offset(x, if (y == r.top) y + arm else y - arm), thick)
                }
            },
    )
}

private const val LEAST = 0.06f

/** What a photo says about itself, to change or take out: caption, author, date, and the place it was taken. JPEG only. */
@Composable
fun PhotoNotesDialog(path: String, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    val context = LocalContext.current
    val colors = LocalSkin.current.colors
    val scope = rememberCoroutineScope()
    var caption by remember { mutableStateOf("") }
    var author by remember { mutableStateOf("") }
    var date by remember { mutableStateOf("") }
    var was by remember { mutableStateOf<Triple<String, String, String>?>(null) }
    var place by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val written = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply { isLenient = false } }
    val stored = remember { SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US) }
    LaunchedEffect(path) {
        withContext(Dispatchers.IO) {
            runCatching {
                if (!isJpeg(File(path))) throw java.io.IOException("Only JPEG photos keep details that can be changed here")
                val exif = ExifInterface(path)
                caption = exif.getAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION)?.trim().orEmpty()
                author = exif.getAttribute(ExifInterface.TAG_ARTIST)?.trim().orEmpty()
                date = (exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) ?: exif.getAttribute(ExifInterface.TAG_DATETIME))
                    ?.let { runCatching { written.format(stored.parse(it)!!) }.getOrNull() }.orEmpty()
                place = exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE) != null
                was = Triple(caption, author, date)
            }.onFailure { problem = it.message ?: "This photo's details can't be read" }
        }
    }
    /** Changes a copy beside the photo, which then takes its place. */
    fun change(note: String, work: (File, File) -> Unit) {
        busy = true
        problem = null
        scope.launch {
            val file = File(path)
            val temp = File(file.parentFile, ".strata-photo-${System.nanoTime().toString(36)}")
            val wrong = withContext(Dispatchers.IO) {
                try {
                    work(file, temp)
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(temp.path, bounds)
                    if (bounds.outWidth <= 0) throw java.io.IOException("The new photo can't be read, so the old one was left as it was")
                    if (!temp.renameTo(file)) temp.inputStream().use { i -> file.outputStream().use { i.copyTo(it) } }
                    null
                } catch (e: Exception) {
                    e.message ?: "The details couldn't be changed"
                } finally {
                    temp.delete()
                }
            }
            busy = false
            if (wrong == null) { rescan(context, listOf(path)); onDone(note) } else problem = wrong
        }
    }
    val badDate = date.isNotBlank() && runCatching { written.parse(date.trim()) }.getOrNull() == null
    MovingDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Photo details") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (was != null) {
                    OutlinedTextField(caption, { caption = it }, label = { Text("Caption") }, maxLines = 3, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(author, { author = it }, label = { Text("Taken by") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(
                        date, { date = it }, label = { Text("Taken on") }, placeholder = { Text("2026-12-23 14:30") }, singleLine = true, isError = badDate, modifier = Modifier.fillMaxWidth(),
                    )
                    if (place) TextButton(enabled = !busy, onClick = {
                        change("The place was taken out") { file, temp ->
                            // The place can stand twice: in the camera's notes and in an editing program's.
                            file.inputStream().use { i -> temp.outputStream().buffered().use { JpegDetails.withoutSidecars(i, it) } }
                            ExifInterface(temp.path).apply { GPS_NOTES.forEach { setAttribute(it, null) }; saveAttributes() }
                            if (ExifInterface(temp.path).getLatLong(FloatArray(2))) throw java.io.IOException("The place couldn't be taken out")
                        }
                    }) { Text("Remove the place") } else Text("No place is saved in this photo.", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                    TextButton(enabled = !busy, onClick = {
                        change("All details were taken out") { file, temp ->
                            val turn = ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)
                            file.inputStream().use { i -> temp.outputStream().buffered().use { JpegDetails.strip(i, it, turn) } }
                        }
                    }) { Text("Remove all details") }
                    Text("The picture itself isn't changed. Removing all details takes out the camera, dates, place and any film kept inside the photo.", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                }
                problem?.let { Text(it, color = colors.error, style = MaterialTheme.typography.bodyMedium) }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && was != null && !badDate && Triple(caption.trim(), author.trim(), date.trim()) != was, onClick = {
                change("Details saved") { file, temp ->
                    file.copyTo(temp, overwrite = true)
                    ExifInterface(temp.path).apply {
                        // Android's Exif writer keeps plain letters only, so others are refused rather than lost.
                        for (text in listOf(caption, author)) if (text.any { it.code > 126 }) throw java.io.IOException("Captions and names here can only use plain Latin letters")
                        setAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION, caption.trim().ifEmpty { null })
                        setAttribute(ExifInterface.TAG_ARTIST, author.trim().ifEmpty { null })
                        if (date.trim() != was?.third) {
                            val text = date.trim().ifEmpty { null }?.let { stored.format(written.parse(it)!!) }
                            for (tag in listOf(ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_DATETIME_DIGITIZED, ExifInterface.TAG_DATETIME)) setAttribute(tag, text)
                        }
                        saveAttributes()
                    }
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("Close") } },
    )
}

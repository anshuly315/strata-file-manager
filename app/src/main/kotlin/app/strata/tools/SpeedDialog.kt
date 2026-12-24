package app.strata.tools

import android.os.StatFs
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.strata.motion.MovingDialog
import app.strata.skin.LocalSkin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import kotlin.random.Random

/** How fast a drive takes data: one large file, and many small ones. */
internal class DriveSpeed(val bytesPerSecond: Long, val smallPerSecond: Int)

/** What a speed like this is good for. */
internal fun speedWords(bytesPerSecond: Long): String = when ((bytesPerSecond / 1_000_000).toInt()) {
    in 0..9 -> "Slow. Fine for music and documents, too slow for video recording."
    in 10..29 -> "Enough for Full HD video."
    in 30..89 -> "Enough for 4K video."
    else -> "Fast."
}

/** Writes test files into [folder] and removes them again, whatever happens. */
internal suspend fun measure(folder: File, onPart: (Float) -> Unit): DriveSpeed = withContext(Dispatchers.IO) {
    val free = StatFs(folder.path).availableBytes
    val size = minOf(256L shl 20, free / 4) shr 20 shl 20
    if (size < 16L shl 20) throw java.io.IOException("Too little free space for a test")
    val work = File(folder, ".strata-speed-${System.nanoTime().toString(36)}")
    if (!work.mkdir()) throw java.io.IOException("Strata can't write here")
    try {
        // Noise, so a drive that squeezes data can't make itself look faster.
        val block = Random.nextBytes(4 shl 20)
        val start = System.nanoTime()
        RandomAccessFile(File(work, "large"), "rw").use { f ->
            var done = 0L
            while (done < size) {
                ensureActive()
                val n = minOf(block.size.toLong(), size - done).toInt()
                f.write(block, 0, n)
                done += n
                // Asked for as it goes, so the bar follows the drive and not the phone's memory.
                if (done % (32L shl 20) == 0L) f.fd.sync()
                onPart(0.9f * done / size)
            }
            f.fd.sync()
        }
        val large = size * 1_000_000_000L / (System.nanoTime() - start).coerceAtLeast(1)
        val begun = System.nanoTime()
        var made = 0
        while (made < 400 && System.nanoTime() - begun < 5_000_000_000L) {
            ensureActive()
            RandomAccessFile(File(work, "s$made"), "rw").use { it.write(block, 0, 4096); it.fd.sync() }
            made++
            onPart(0.9f + 0.1f * made / 400)
        }
        DriveSpeed(large, (made * 1_000_000_000L / (System.nanoTime() - begun).coerceAtLeast(1)).toInt())
    } finally {
        work.deleteRecursively()
    }
}

/** Measures how fast the drive that holds [folder] takes data. */
@Composable
fun SpeedDialog(folder: String, onDismiss: () -> Unit) {
    val colors = LocalSkin.current.colors
    var part by remember { mutableFloatStateOf(0f) }
    var round by remember { mutableIntStateOf(0) }
    var speed by remember { mutableStateOf<DriveSpeed?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(round) {
        speed = null; problem = null; part = 0f
        try { speed = measure(File(folder)) { part = it } } catch (e: java.io.IOException) { problem = e.message ?: "The test didn't work" } catch (e: IllegalArgumentException) { problem = "This place can't be tested" }
    }
    MovingDialog(
        onDismissRequest = onDismiss, title = { Text("Write speed") },
        text = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val found = speed
                if (problem != null) Text(problem!!, color = colors.error)
                else if (found == null) {
                    Text("Writing test files, which are removed afterwards…", style = MaterialTheme.typography.bodyMedium)
                    LinearProgressIndicator(progress = { part }, modifier = Modifier.fillMaxWidth(), color = colors.progress, trackColor = colors.progressTrack)
                } else {
                    Text("${found.bytesPerSecond / 1_000_000} MB per second", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                    Text(speedWords(found.bytesPerSecond))
                    Text("Small files: ${found.smallPerSecond} per second")
                    Text("Reading isn't measured: Android answers from memory what was just written, so the number would be far too high.", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(if (speed == null && problem == null) "Stop" else "Close") } },
        dismissButton = { if (speed != null || problem != null) TextButton(onClick = { round++ }) { Text("Test again") } },
    )
}

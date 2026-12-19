package app.strata.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.strata.skin.LocalSkin
import app.strata.vfs.Archives
import app.strata.vfs.PasswordNeededException
import app.strata.vfs.Progress
import app.strata.vfs.WrongPasswordException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Tests an archive: every file in it is read to its end and checked against its checksum. Nothing is
 * written. Asks for the password when the archive needs one.
 */
@Composable
fun ArchiveTestDialog(path: String, name: String, onDismiss: () -> Unit) {
    val colors = LocalSkin.current.colors
    val context = LocalContext.current
    var progress by remember { mutableStateOf<Progress?>(null) }
    var result by remember { mutableStateOf<Archives.TestResult?>(null) }
    var failed by remember { mutableStateOf<String?>(null) }
    var needsPassword by remember { mutableStateOf(false) }
    var wrongPassword by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    // Bumped to start again with a password.
    var run by remember { mutableIntStateOf(0) }
    var cancelled by remember { mutableStateOf(false) }
    LaunchedEffect(run) {
        if (needsPassword && run == 0) return@LaunchedEffect
        failed = null
        result = null
        progress = Progress(0, 0, 0, 0, name)
        try {
            val file = localCopy(context, path, limit = 4L shl 30)
            result = withContext(Dispatchers.IO) {
                Archives.test(file, password.ifEmpty { null }, isCancelled = { cancelled }) { progress = it }
            }
            needsPassword = false
        } catch (_: PasswordNeededException) {
            needsPassword = true
        } catch (_: WrongPasswordException) {
            needsPassword = true
            wrongPassword = true
        } catch (e: Exception) {
            if (!cancelled) failed = e.message ?: "The test couldn't run"
        }
        progress = null
    }
    AlertDialog(
        onDismissRequest = { cancelled = true; onDismiss() },
        title = { Text("Test $name") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val r = result
                val p = progress
                when {
                    needsPassword && p == null -> {
                        Text(if (wrongPassword) "That password didn't work. Try again." else "Its files are protected. Type the password to test them.")
                        OutlinedTextField(
                            value = password, onValueChange = { password = it }, singleLine = true,
                            label = { Text("Password") }, visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    p != null -> {
                        Text("Reading every file and checking it…", color = colors.textSecondary)
                        if (p.bytesTotal > 0) {
                            LinearProgressIndicator(progress = { (p.bytesDone.toFloat() / p.bytesTotal).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth(), color = colors.progress, trackColor = colors.progressTrack)
                        } else {
                            LinearProgressIndicator(Modifier.fillMaxWidth(), color = colors.progress, trackColor = colors.progressTrack)
                        }
                        Text(p.currentName, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 1)
                    }
                    failed != null -> Text(failed.orEmpty())
                    r != null && r.ok -> {
                        Text("No damage found.", fontWeight = FontWeight.SemiBold, color = colors.accent)
                        Text(
                            "${if (r.files == 1) "1 file" else "%,d files".format(r.files)} read in full and checked" +
                                if (r.files > 0) ", ${android.text.format.Formatter.formatShortFileSize(context, r.bytes)} in all." else ".",
                        )
                    }
                    r != null -> {
                        Text(
                            if (r.problems.size == 1) "1 problem found" else "${r.problems.size} problems found",
                            fontWeight = FontWeight.SemiBold, color = colors.error,
                        )
                        Text("${if (r.files == 1) "1 file" else "%,d files".format(r.files)} read.", color = colors.textSecondary)
                        for ((file, why) in r.problems.take(50)) {
                            Column {
                                if (file.isNotEmpty()) Text(file.removePrefix("/"), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                                Text(why, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                            }
                        }
                        if (r.problems.size > 50) Text("And ${r.problems.size - 50} more.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            when {
                needsPassword && progress == null -> TextButton(enabled = password.isNotEmpty(), onClick = { wrongPassword = false; run++ }) { Text("Test") }
                progress != null -> TextButton(onClick = { cancelled = true; onDismiss() }) { Text("Stop") }
                else -> TextButton(onClick = onDismiss) { Text("Done") }
            }
        },
        dismissButton = if (needsPassword && progress == null) ({ TextButton(onClick = onDismiss) { Text("Cancel") } }) else null,
    )
}

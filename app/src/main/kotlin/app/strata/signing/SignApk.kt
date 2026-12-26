package app.strata.signing

import androidx.compose.ui.semantics.Role
import app.strata.feel.picks
import app.strata.feel.turns
import android.content.Context
import android.os.Environment
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.strata.skin.LocalSkin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Where a signed copy goes: beside the original when that folder can be written, else Download. */
private fun outputDir(source: File): File =
    source.parentFile?.takeIf { it.canWrite() } ?: Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)

/** A name not yet taken in [dir]: "name.apk", then "name (2).apk"… */
private fun freeName(dir: File, wanted: String): File {
    val stem = wanted.substringBeforeLast('.')
    val ext = wanted.substringAfterLast('.', "")
    var file = File(dir, wanted)
    var n = 2
    while (file.exists()) file = File(dir, "$stem ($n)${if (ext.isEmpty()) "" else ".$ext"}").also { n++ }
    return file
}

/** Signs [files] (one APK, or the parts of a bundle) with the chosen key and says where the copy went. */
private fun signAll(context: Context, keyId: String, source: File, files: List<File>, outName: String, v1: Boolean, v2: Boolean, v3: Boolean): File {
    val dir = outputDir(source).apply { mkdirs() }
    if (files.size == 1) {
        val out = freeName(dir, outName)
        SigningKeys.sign(context, keyId, files[0], out, v1, v2, v3)
        return out
    }
    // Every part must carry the same signature, so each is signed and they're packed into one .apks.
    val work = File(context.cacheDir, "signing").apply { deleteRecursively(); mkdirs() }
    try {
        val signed = files.map { part -> File(work, part.name).also { SigningKeys.sign(context, keyId, part, it, v1, v2, v3) } }
        val out = freeName(dir, outName)
        val part = File(out.path + ".part")
        ZipOutputStream(part.outputStream().buffered()).use { zip ->
            for (f in signed) {
                zip.putNextEntry(ZipEntry(f.name))
                f.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        if (!part.renameTo(out)) { part.copyTo(out, true); part.delete() }
        return out
    } finally {
        work.deleteRecursively()
    }
}

/**
 * Signs an APK, or the ticked parts of a bundle, with one of Strata's keys. v1 is only needed for
 * Android 6 and older, so it is ticked when the app still supports those.
 */
@Composable
fun SignApkDialog(source: File, files: List<File>, minSdk: Int, onDismiss: () -> Unit, onManageKeys: () -> Unit, onSigned: (File) -> Unit) {
    val context = LocalContext.current
    val colors = LocalSkin.current.colors
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { SigningKeys.load(context) } }
    var keyId by remember { mutableStateOf<String?>(null) }
    if (keyId == null && SigningKeys.keys.size == 1) keyId = SigningKeys.keys[0].id
    var v1 by remember { mutableStateOf(minSdk in 1..23) }
    var v2 by remember { mutableStateOf(true) }
    var v3 by remember { mutableStateOf(true) }
    val bundle = files.size > 1
    var outName by remember { mutableStateOf(source.name.substringBeforeLast('.') + "-signed." + if (bundle) "apks" else "apk") }
    var working by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!working) onDismiss() },
        title = { Text(if (bundle) "Sign ${files.size} parts" else "Sign this APK") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (SigningKeys.keys.isEmpty()) {
                    Text("You have no signing keys yet.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    Text("Key", style = MaterialTheme.typography.labelLarge)
                    for (key in SigningKeys.keys) {
                        Row(Modifier.fillMaxWidth().picks(keyId == key.id) { keyId = key.id }, verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = keyId == key.id, onClick = null, modifier = Modifier.padding(8.dp))
                            Column {
                                Text(key.name, style = MaterialTheme.typography.bodyLarge)
                                Text(key.sha256.take(23) + "…", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                            }
                        }
                    }
                }
                TextButton(onClick = onManageKeys) { Text("Manage keys") }
                Text("Signature schemes", style = MaterialTheme.typography.labelLarge)
                Scheme("v1, for Android 6 and older", v1) { v1 = it }
                Scheme("v2, Android 7 and newer", v2) { v2 = it }
                Scheme("v3, lets a key be replaced later (Android 9+)", v3) { v3 = it }
                OutlinedTextField(outName, { outName = it }, singleLine = true, label = { Text("Save as") }, enabled = !working)
                Text(
                    "Saved in ${outputDir(source).path.replace("/storage/emulated/0", "Internal storage")}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
                if (working) LinearProgressIndicator(Modifier.fillMaxWidth(), color = colors.progress, trackColor = colors.progressTrack)
                problem?.let { Text(it, color = colors.error, style = MaterialTheme.typography.bodyMedium) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !working && keyId != null && (v1 || v2 || v3) && outName.isNotBlank() && '/' !in outName,
                onClick = {
                    working = true
                    problem = null
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            runCatching { signAll(context, keyId!!, source, files, outName.trim(), v1, v2, v3) }
                        }
                        working = false
                        result.fold(onSigned) { problem = "Couldn't sign: ${it.message ?: it.javaClass.simpleName}" }
                    }
                },
            ) { Text("Sign") }
        },
        dismissButton = { TextButton(enabled = !working, onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun Scheme(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().turns(on, role = Role.Checkbox, onChange = onChange), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = on, onCheckedChange = null, modifier = Modifier.padding(8.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

/** The result of checking each file's signature, in words. */
@Composable
fun SignatureCheckResult(results: List<Pair<String, SignatureCheck>>) {
    val colors = LocalSkin.current.colors
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val good = results.all { it.second.verified }
        Text(
            if (good) "Signature is valid${results.singleOrNull()?.second?.schemes?.takeIf { it.isNotEmpty() }?.let { ": " + it.joinToString() } ?: ""}"
            else "Android would refuse this signature",
            style = MaterialTheme.typography.bodyLarge,
            color = if (good) colors.accent else colors.error,
        )
        for ((name, check) in results) {
            if (results.size > 1) {
                Text(
                    "$name: " + if (check.verified) "valid (${check.schemes.joinToString()})" else "not valid",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (check.verified) colors.textSecondary else colors.error,
                )
            }
            check.errors.take(4).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = colors.error) }
            check.warnings.take(3).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary) }
        }
        if (results.size > 1 && results.map { r -> r.second.signers.firstOrNull()?.let { SigningKeys.fingerprint(it) } }.distinct().size > 1) {
            Text("The parts are signed with different keys: Android won't install them together.", style = MaterialTheme.typography.bodySmall, color = colors.error)
        }
    }
}

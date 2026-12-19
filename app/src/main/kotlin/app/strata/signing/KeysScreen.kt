package app.strata.signing

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.strata.skin.IconRole
import app.strata.skin.LocalSkin
import app.strata.skin.PackIcon
import app.strata.skin.SkinBackdrop
import app.strata.skin.barTitle
import app.strata.skin.skinCard
import app.strata.skin.skinTopBarColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/** Strata's signing keys: make one, bring one in, keep a copy safe, rename or remove it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KeysScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val colors = LocalSkin.current.colors
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    fun say(text: String) { scope.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(text) } }
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { SigningKeys.load(context) } }

    var making by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf<List<Uri>?>(null) }
    var exporting by remember { mutableStateOf<SigningKey?>(null) }
    var exportPassword by remember { mutableStateOf<CharArray?>(null) }
    var renaming by remember { mutableStateOf<SigningKey?>(null) }
    var deleting by remember { mutableStateOf<SigningKey?>(null) }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) importing = uris
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/x-pkcs12")) { uri ->
        val key = exporting
        val password = exportPassword
        exporting = null
        exportPassword = null
        if (uri != null && key != null && password != null) {
            scope.launch {
                val problem = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)!!.use { SigningKeys.export(context, key.id, password, it) }
                    }.exceptionOrNull()
                }
                password.fill(' ')
                say(if (problem == null) "Saved a copy of ${key.name}" else "Couldn't save it: ${problem.message}")
            }
        }
    }

    SkinBackdrop {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = colors.text,
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                TopAppBar(
                    colors = skinTopBarColors(),
                    navigationIcon = { IconButton(onClick = onBack) { PackIcon(IconRole.BACK, Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
                    title = { Text(barTitle("Signing keys")) },
                )
            },
        ) { padding ->
            Column(
                Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.fillMaxWidth().skinCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "An app must always be signed with the same key, or Android won't install updates over it. " +
                            "Keys stay locked inside Strata; export a copy with a password to keep it safe.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { making = true }) { Text("Make a key") }
                        FilledTonalButton(onClick = { pick.launch(arrayOf("*/*")) }) { Text("Bring one in") }
                    }
                    Text(
                        "Bring in a .p12, .pfx or .bks keystore, or pick a .pk8 key and its .pem certificate together.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                }
                if (SigningKeys.keys.isEmpty()) {
                    Text("No keys yet.", style = MaterialTheme.typography.bodyLarge, color = colors.textSecondary, modifier = Modifier.padding(8.dp))
                }
                for (key in SigningKeys.keys) {
                    KeyCard(
                        key,
                        onRename = { renaming = key },
                        onExport = { exporting = key },
                        onDelete = { deleting = key },
                    )
                }
            }
        }
    }

    if (making) MakeKeyDialog(onDismiss = { making = false }) { name, person, org, years, bits ->
        making = false
        say("Making the key… this takes a few seconds")
        scope.launch {
            val problem = withContext(Dispatchers.Default) { runCatching { SigningKeys.generate(context, name, person, org, years, bits) }.exceptionOrNull() }
            say(if (problem == null) "Made $name" else "Couldn't make the key: ${problem.message}")
        }
    }
    importing?.let { uris ->
        ImportDialog(
            uris = uris,
            nameOf = { uri -> displayName(context, uri) },
            onDismiss = { importing = null },
        ) { name, storePassword, keyPassword ->
            importing = null
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val files = uris.map { u -> displayName(context, u) to context.contentResolver.openInputStream(u)!!.use { it.readBytes() } }
                        if (files.size == 2) {
                            val (key, cert) = files.partition { it.first.endsWith(".pk8", true) }
                            if (key.size != 1) throw IllegalArgumentException("Pick one .pk8 key and one certificate")
                            SigningKeys.importPair(context, key[0].second, cert[0].second, name)
                            1
                        } else if (files.size == 1) {
                            SigningKeys.importKeystore(context, files[0].second, storePassword, keyPassword, name)
                        } else {
                            throw IllegalArgumentException("Pick one keystore, or a .pk8 key and its certificate")
                        }
                    }
                }
                storePassword.fill(' ')
                keyPassword?.fill(' ')
                say(result.fold({ if (it == 1) "Brought in 1 key" else "Brought in $it keys" }, { it.message ?: "Couldn't bring it in" }))
            }
        }
    }
    exporting?.let { key ->
        if (exportPassword == null) {
            ExportDialog(key.name, onDismiss = { exporting = null }) { password ->
                exportPassword = password
                save.launch(key.name.replace(Regex("[^A-Za-z0-9 _-]+"), "_") + ".p12")
            }
        }
    }
    renaming?.let { key ->
        var name by remember(key) { mutableStateOf(key.name) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rename key") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name") }) },
            confirmButton = { TextButton(onClick = { SigningKeys.rename(context, key.id, name); renaming = null }) { Text("Rename") } },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } },
        )
    }
    deleting?.let { key ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Remove ${key.name}?") },
            text = { Text("Apps signed with this key can't be updated without it. Export a copy first if you may need it again.") },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    scope.launch {
                        withContext(Dispatchers.IO) { SigningKeys.delete(context, key.id) }
                        say("Removed ${key.name}")
                    }
                }) { Text("Remove", color = colors.error) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Keep") } },
        )
    }
}

@Composable
private fun KeyCard(key: SigningKey, onRename: () -> Unit, onExport: () -> Unit, onDelete: () -> Unit) {
    val colors = LocalSkin.current.colors
    var menu by remember { mutableStateOf(false) }
    val expired = key.validUntil < System.currentTimeMillis()
    Column(Modifier.fillMaxWidth().skinCard().padding(start = 16.dp, top = 8.dp, bottom = 14.dp, end = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(key.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(key.subject, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "More for ${key.name}") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; onRename() })
                    DropdownMenuItem(text = { Text("Export a copy…") }, onClick = { menu = false; onExport() })
                    DropdownMenuItem(text = { Text("Remove") }, onClick = { menu = false; onDelete() })
                }
            }
        }
        Text(
            "${key.algorithm}${if (key.bits > 0) " ${key.bits}" else ""} · " +
                (if (expired) "expired " else "valid until ") + DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(key.validUntil)),
            style = MaterialTheme.typography.bodySmall,
            color = if (expired) colors.error else colors.textSecondary,
            modifier = Modifier.padding(end = 12.dp),
        )
        Text("SHA-256", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary, modifier = Modifier.padding(top = 6.dp))
        SelectionContainer {
            Text(key.sha256, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(end = 12.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MakeKeyDialog(onDismiss: () -> Unit, onMake: (String, String, String, Int, Int) -> Unit) {
    var name by remember { mutableStateOf("") }
    var person by remember { mutableStateOf("") }
    var org by remember { mutableStateOf("") }
    var years by remember { mutableIntStateOf(30) }
    var bits by remember { mutableIntStateOf(4096) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Make a signing key") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Key name in Strata") })
                OutlinedTextField(person, { person = it }, singleLine = true, label = { Text("Your name (in the certificate)") })
                OutlinedTextField(org, { org = it }, singleLine = true, label = { Text("Organisation (optional)") })
                Text("Valid for", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (y in listOf(25, 30, 50)) FilterChip(selected = years == y, onClick = { years = y }, label = { Text("$y years") })
                }
                Text("Strength", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = bits == 2048, onClick = { bits = 2048 }, label = { Text("RSA 2048") })
                    FilterChip(selected = bits == 4096, onClick = { bits = 4096 }, label = { Text("RSA 4096") })
                }
                Text("The Play Store asks for at least 25 years.", style = MaterialTheme.typography.bodySmall, color = LocalSkin.current.colors.textSecondary)
            }
        },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onMake(name.trim(), person.trim(), org.trim(), years, bits) }) { Text("Make") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ImportDialog(uris: List<Uri>, nameOf: (Uri) -> String, onDismiss: () -> Unit, onImport: (String, CharArray, CharArray?) -> Unit) {
    val names = remember(uris) { uris.map(nameOf) }
    val pair = uris.size == 2
    var name by remember { mutableStateOf(names.first().substringBeforeLast('.')) }
    var storePassword by remember { mutableStateOf("") }
    var keyPassword by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Bring in a key") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(names.joinToString("\n"), style = MaterialTheme.typography.bodySmall, color = LocalSkin.current.colors.textSecondary)
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Key name in Strata") })
                if (!pair) {
                    OutlinedTextField(
                        storePassword, { storePassword = it }, singleLine = true, label = { Text("Keystore password") },
                        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    )
                    OutlinedTextField(
                        keyPassword, { keyPassword = it }, singleLine = true, label = { Text("Key password, if different") },
                        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                onImport(name.trim(), storePassword.toCharArray(), keyPassword.takeIf { it.isNotEmpty() }?.toCharArray())
            }) { Text("Bring in") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ExportDialog(name: String, onDismiss: () -> Unit, onExport: (CharArray) -> Unit) {
    var password by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    val ok = password.length >= 6 && password == again
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Export $name") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Saves the key as a .p12 file locked with this password. Anyone with the file and the password can sign as you.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    password, { password = it }, singleLine = true, label = { Text("Password (6 or more)") },
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
                OutlinedTextField(
                    again, { again = it }, singleLine = true, label = { Text("Password again") },
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    isError = again.isNotEmpty() && again != password,
                )
            }
        },
        confirmButton = { TextButton(enabled = ok, onClick = { onExport(password.toCharArray()) }) { Text("Choose where") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun displayName(context: android.content.Context, uri: Uri): String =
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment.orEmpty().substringAfterLast('/')

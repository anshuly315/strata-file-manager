package app.strata.tools

import androidx.compose.ui.semantics.Role
import app.strata.feel.turns
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import app.strata.motion.MovingDialog
import app.strata.net.Age
import app.strata.net.PeopleKeys
import app.strata.net.Person
import app.strata.net.QrCode
import app.strata.skin.LocalSkin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Name and key of somebody new. */
@Composable
private fun AddPerson(onDone: () -> Unit) {
    val context = LocalContext.current
    var name by remember { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf<String?>(null) }
    MovingDialog(
        onDismissRequest = onDone, title = { Text("Add a person") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it; wrong = null }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(key, { key = it; wrong = null }, label = { Text("Their key") }, placeholder = { Text("age1…") }, maxLines = 3, isError = wrong != null, modifier = Modifier.fillMaxWidth())
                Text(wrong ?: "They find it in Strata under Settings, Security, Keys for sharing files, or in any other age program.", style = MaterialTheme.typography.bodySmall, color = if (wrong != null) LocalSkin.current.colors.error else LocalSkin.current.colors.textSecondary)
            }
        },
        confirmButton = { TextButton(onClick = { wrong = PeopleKeys.add(context, name, key); if (wrong == null) onDone() }) { Text("Add") } },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } },
    )
}

/** Chooses who will be able to open the selected files. */
@Composable
fun LockForDialog(count: Int, onDismiss: () -> Unit, onLock: (keys: List<String>, names: String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var chosen by remember { mutableStateOf(emptySet<Person>()) }
    var me by remember { mutableStateOf(true) }
    var adding by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { PeopleKeys.load(context) }
    if (adding) return AddPerson { adding = false }
    @Composable
    fun row(text: String, on: Boolean, flip: () -> Unit) = Row(Modifier.fillMaxWidth().turns(on, role = Role.Checkbox) { flip() }, verticalAlignment = Alignment.CenterVertically) {
        Checkbox(on, null, Modifier.padding(12.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
    MovingDialog(
        onDismissRequest = onDismiss, title = { Text(if (count == 1) "Lock for a person" else "Lock $count files for a person") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                for (person in PeopleKeys.people) row(person.name, person in chosen) { chosen = if (person in chosen) chosen - person else chosen + person }
                row("Me too", me) { me = !me }
                TextButton(onClick = { adding = true }) { Text("Add a person") }
                Text(
                    problem ?: "A locked copy (.age) is made beside each file. Only the people ticked can open it, with no password to pass on. The file itself stays as it is.",
                    style = MaterialTheme.typography.bodySmall, color = if (problem != null) LocalSkin.current.colors.error else LocalSkin.current.colors.textSecondary,
                )
            }
        },
        confirmButton = {
            TextButton(enabled = chosen.isNotEmpty() || me, onClick = {
                scope.launch {
                    val mine = if (!me) null else runCatching { withContext(Dispatchers.IO) { Age.publicOf(PeopleKeys.secret(context))!! } }.getOrElse { problem = it.message; return@launch }
                    onLock(chosen.map { it.key } + listOfNotNull(mine), chosen.joinToString { it.name }.ifEmpty { "you" })
                }
            }) { Text("Lock") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** A tap on a file locked for a person: [onOpen] unlocks it with this phone's key, [onOther] hands it to another app. */
@Composable
fun OpenForMeDialog(name: String, onDismiss: () -> Unit, onOther: () -> Unit, onOpen: () -> Unit) = MovingDialog(
    onDismissRequest = onDismiss,
    title = { Text("Unlock with my key") },
    text = { Text("$name was locked for chosen people. If you are one of them, the unlocked file is written beside it.") },
    confirmButton = { TextButton(onClick = onOpen) { Text("Unlock") } },
    dismissButton = {
        Row {
            TextButton(onClick = onOther) { Text("Other app") }
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    },
)

/** My own key to hand out, a copy of the secret one, and the people files can be locked for. */
@Composable
fun PeopleKeysDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val colors = LocalSkin.current.colors
    val scope = rememberCoroutineScope()
    var round by remember { mutableIntStateOf(0) }
    var public by remember { mutableStateOf<String?>(null) }
    var said by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    var askReplace by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(round) {
        PeopleKeys.load(context)
        runCatching { withContext(Dispatchers.IO) { Age.publicOf(PeopleKeys.secret(context)) } }.onSuccess { public = it }.onFailure { public = null; said = it.message }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) scope.launch {
            said = runCatching {
                withContext(Dispatchers.IO) {
                    val secret = PeopleKeys.secret(context)
                    context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write("# public key: ${Age.publicOf(secret)}\n$secret\n".toByteArray()) }
                }
                "Saved. Whoever has this file can open everything locked for you, so keep it somewhere safe."
            }.getOrElse { "Couldn't save the copy: ${it.message}" }
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)!!.use { i -> val b = ByteArray(64 * 1024); var n = 0; while (n < b.size) { val g = i.read(b, n, b.size - n); if (g < 0) break; n += g }; String(b, 0, n) } }.getOrNull()
            }
            if (text == null || text.lines().none { Age.publicOf(it.trim()) != null }) said = "There is no secret key in that file" else askReplace = text
        }
    }
    if (adding) return AddPerson { adding = false }
    askReplace?.let { text ->
        return MovingDialog(
            onDismissRequest = { askReplace = null }, title = { Text("Use the key from this file?") },
            text = { Text("It takes the place of the key on this phone. Files locked for the present key can then only be opened with a copy of it.") },
            confirmButton = { TextButton(onClick = { said = if (PeopleKeys.bringBack(context, text)) "Your key is back" else "There is no secret key in that file"; askReplace = null; round++ }) { Text("Use it") } },
            dismissButton = { TextButton(onClick = { askReplace = null }) { Text("Cancel") } },
        )
    }
    MovingDialog(
        onDismissRequest = onDismiss, title = { Text("Keys for sharing files") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                public?.let { key ->
                    Text("Your key", style = MaterialTheme.typography.titleSmall)
                    Text("Give it to anybody who wants to lock files for you. It can't open anything.", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                    QrCode(key, Modifier.align(Alignment.CenterHorizontally).size(160.dp))
                    SelectionContainer { Text(key, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) }
                    TextButton(onClick = { runCatching { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, key), null)) } }) { Text("Send your key") }
                }
                Text("People", style = MaterialTheme.typography.titleSmall)
                for (person in PeopleKeys.people) Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(person.name)
                        Text(person.key.take(12) + "…" + person.key.takeLast(6), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                    }
                    TextButton(onClick = { PeopleKeys.remove(context, person) }) { Text("Remove") }
                }
                TextButton(onClick = { adding = true }) { Text("Add a person") }
                Text("Secret key", style = MaterialTheme.typography.titleSmall)
                Text("It opens files locked for you and stays on this phone. If Strata is uninstalled it is gone, so keep a copy.", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                Row(Modifier.padding(top = 2.dp)) {
                    TextButton(enabled = public != null, onClick = { save.launch("Strata secret key.txt") }) { Text("Save a copy") }
                    TextButton(onClick = { pick.launch(arrayOf("text/plain", "application/octet-stream")) }) { Text("Bring back") }
                }
                said?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

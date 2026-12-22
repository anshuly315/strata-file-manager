package app.strata.net

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.strata.motion.MovingDialog
import app.strata.skin.LocalSkin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/** Signs in to MEGA with an e-mail address and password; the two-step code is asked for only when MEGA wants it. */
@Composable
internal fun MegaDialog(taken: Set<String>, onDismiss: () -> Unit, onSignedIn: (NetConfig) -> Unit) {
    val colors = LocalSkin.current.colors
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var wantsCode by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }

    MovingDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Sign in to MEGA") },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field("E-mail", email, keyboard = KeyboardType.Email, enabled = !busy) { email = it }
                Field("Password", password, secret = true, enabled = !busy) { password = it }
                if (wantsCode) Field("Two-step code", code, keyboard = KeyboardType.Number, enabled = !busy) { code = it.filter(Char::isDigit).take(6) }
                Text(
                    "Your password goes to nobody: MEGA is only sent proof that you know it, and Strata doesn't keep it. " +
                        "Files are unlocked on this phone. Folders others share with you are not shown.",
                    style = MaterialTheme.typography.bodySmall, color = colors.textSecondary,
                )
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = colors.progress, trackColor = colors.progressTrack)
                problem?.let { Text(it, color = if (wantsCode && code.isEmpty()) colors.text else colors.error) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && email.isNotBlank() && password.isNotEmpty() && (!wantsCode || code.length == 6),
                onClick = {
                    busy = true
                    problem = null
                    scope.launch {
                        try {
                            val session = withContext(Dispatchers.IO) { Mega.signIn(email, password, code.ifEmpty { null }) }
                            var name = "MEGA"
                            var n = 2
                            while (name in taken) name = "MEGA (${n++})"
                            onSignedIn(NetConfig(id = UUID.randomUUID().toString(), name = name, kind = NetKind.MEGA, host = "", user = email.trim(), password = session.secret))
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: MegaRefusal) {
                            if (e.code == -26) wantsCode = true else code = ""
                            problem = if (e.code == -26) "This account uses two-step sign-in. Type the code from your authenticator app." else e.message
                        } catch (e: Exception) {
                            problem = e.message ?: "Couldn't sign in to MEGA"
                        }
                        busy = false
                    }
                },
            ) { Text("Sign in") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("Cancel") } },
    )
}

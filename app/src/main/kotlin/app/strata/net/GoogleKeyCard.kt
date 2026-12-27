package app.strata.net

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.strata.motion.MovingDialog
import app.strata.skin.LocalSkin

/** One step of making the key, and the page of Google's it is done on. */
private class KeyStep(val title: String, val words: String, val page: String?)

// Google's names for its pages and buttons, as of December 2026. docs/GOOGLE_DRIVE.md says the same at more length.
private val STEPS = listOf(
    KeyStep("Make a project", "Name it Strata and tap Create.", "https://console.cloud.google.com/projectcreate"),
    KeyStep("Switch on Drive", "With that project chosen at the top, tap Enable.", "https://console.cloud.google.com/apis/library/drive.googleapis.com"),
    KeyStep("Fill in the consent page", "Tap Get started. App name: Strata. Your own e-mail address in both places. Audience: External. Then Create.", "https://console.cloud.google.com/auth/overview"),
    KeyStep("Publish it", "Tap Publish app, then Confirm. Without this, Google signs you out every 7 days.", "https://console.cloud.google.com/auth/audience"),
    KeyStep("Make the key", "Tap Create client. Application type: Desktop app. Tap Create, then copy the client ID and the client secret. The secret is shown only this once.", "https://console.cloud.google.com/auth/clients"),
    KeyStep("Paste both here and sign in", "Google warns that it hasn't verified the app. The app is your own: tap Advanced, then Go to Strata.", null),
)

/**
 * How to get a Google key of one's own, step by step, and where to paste it. What is typed stays while the person goes
 * back and forth between Strata and the browser.
 */
@Composable
internal fun GoogleKeyCard(saved: GoogleKey?, onDismiss: () -> Unit, onSignIn: (GoogleKey) -> Unit) {
    val context = LocalContext.current
    val colors = LocalSkin.current.colors
    var id by rememberSaveable { mutableStateOf(saved?.id.orEmpty()) }
    var secret by rememberSaveable { mutableStateOf(saved?.secret.orEmpty()) }
    var problem by rememberSaveable { mutableStateOf<String?>(null) }
    // The file Google offers beside a new key can be pasted into either box; it fills both.
    fun typed(text: String, plain: (String) -> Unit) {
        problem = null
        val both = GoogleKey.fromFile(text)
        if (both != null) { id = both.id; secret = both.secret } else plain(text)
    }
    MovingDialog(
        onDismissRequest = onDismiss,
        title = { Text("Google Drive with your own key") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Google lets Strata into your Drive only with a key you make yourself. It is free, takes about five minutes, and is done once.")
                STEPS.forEachIndexed { i, step ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).semantics(mergeDescendants = true) { }) {
                            Text("${i + 1}. ${step.title}", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.semantics { heading() })
                            Text(step.words, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                        }
                        if (step.page != null) TextButton(
                            onClick = { if (!browse(context, step.page)) problem = "There's no browser on this phone" },
                        ) { Text("Open", Modifier.semantics { contentDescription = "Open the page for step ${i + 1}" }) }
                    }
                }
                OutlinedTextField(
                    value = id, onValueChange = { text -> typed(text) { id = it } }, label = { Text("Client ID") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = secret, onValueChange = { text -> typed(text) { secret = it } }, label = { Text("Client secret") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                problem?.let { Text(it, color = colors.error) }
                Text(
                    "The key stays on this phone, encrypted. On another phone, use the same one.",
                    style = MaterialTheme.typography.bodySmall, color = colors.textSecondary,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val key = GoogleKey(id.trim(), secret.trim())
                problem = key.problem()
                if (problem == null) onSignIn(key)
            }) { Text("Sign in") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

private fun browse(context: Context, page: String): Boolean =
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(page)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess

package app.strata.tools

import android.view.WindowManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.strata.browser.clipboardText
import app.strata.browser.findActivity
import app.strata.motion.MovingDialog
import app.strata.net.LinkDownload
import app.strata.net.LinkShare
import app.strata.net.LocalAddresses
import app.strata.net.QrCode
import app.strata.skin.LocalSkin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

/** Asks for a web link to download into the open folder. A link on the clipboard is filled in already. */
@Composable
fun DownloadLinkDialog(onDismiss: () -> Unit, onDownload: (String) -> Unit) {
    val context = LocalContext.current
    var link by remember { mutableStateOf(clipboardText(context)?.trim()?.takeIf { it.startsWith("http") && it.none(Char::isWhitespace) }.orEmpty()) }
    MovingDialog(
        onDismissRequest = onDismiss,
        title = { Text("Download from a link") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    link, { link = it }, label = { Text("Link") }, placeholder = { Text("https://…") }, maxLines = 4, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Uri),
                )
                Text("The file is saved in this folder.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(enabled = LinkDownload.isLink(link), onClick = { onDownload(link.trim()) }) { Text("Download") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Offers [paths] to anyone on the same Wi-Fi who scans the code or types the link, until the window is closed. */
@Composable
fun SendLinkDialog(paths: List<String>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val colors = LocalSkin.current.colors
    val clipboard = LocalClipboardManager.current
    var link by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var sent by remember { mutableIntStateOf(0) }
    val share = remember { LinkShare(paths.map(::File)) }
    LaunchedEffect(Unit) {
        val address = withContext(Dispatchers.IO) { LocalAddresses.find().firstOrNull() }
        if (address == null) problem = "Connect this phone to Wi-Fi, or turn on its hotspot, first."
        else runCatching { withContext(Dispatchers.IO) { share.start() } }
            .onSuccess { link = "http://$address${share.link}" }.onFailure { problem = it.message ?: "The link couldn't be made" }
        while (true) { delay(700); sent = share.sent }
    }
    // The screen stays on meanwhile: a sleeping phone would break off the download.
    DisposableEffect(Unit) {
        val window = context.findActivity()?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            Thread { share.close() }.start()
        }
    }
    MovingDialog(
        onDismissRequest = {},
        title = { Text(if (paths.size == 1) "Send by link" else "Send ${paths.size} items by link") },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                link?.let { address ->
                    QrCode(address, Modifier.size(200.dp))
                    SelectionContainer { Text(address, fontFamily = FontFamily.Monospace, color = colors.accent, textAlign = TextAlign.Center) }
                    TextButton(onClick = { clipboard.setText(AnnotatedString(address)) }) { Text("Copy link") }
                    Text(
                        "Scan the code or open the link in any browser on the same Wi-Fi. Only what you picked can be downloaded, and only while this window is open.",
                        style = MaterialTheme.typography.bodySmall, color = colors.textSecondary,
                    )
                    if (sent > 0) Text(if (sent == 1) "1 download started" else "$sent downloads started", style = MaterialTheme.typography.bodyMedium)
                }
                problem?.let { Text(it, color = colors.error) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(if (link != null) "Stop sending" else "Close") } },
    )
}

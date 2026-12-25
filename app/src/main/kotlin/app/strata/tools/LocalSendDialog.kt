package app.strata.tools

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.view.WindowManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.strata.browser.findActivity
import app.strata.motion.MovingDialog
import app.strata.net.LocalAddresses
import app.strata.net.LocalSend
import app.strata.net.LocalSendDesk
import app.strata.net.NearbyArrival
import app.strata.net.NearbyDevice
import app.strata.net.NearbySending
import app.strata.net.ShareKeys
import app.strata.settings.Sizes
import app.strata.skin.LocalSkin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

private fun deviceName(context: Context): String =
    runCatching { Settings.Global.getString(context.contentResolver, "device_name") }.getOrNull()?.takeIf { it.isNotBlank() } ?: Build.MODEL

/** A question about files that want to come in, and its answer. */
private class Knock(val arrival: NearbyArrival) { val answer = CompletableFuture<Boolean>() }

/**
 * Sends [paths] to a device nearby that has LocalSend (or Strata) open, and takes files in from one. With no paths
 * it only receives. Everything stops when the window closes.
 */
@Composable
fun LocalSendDialog(paths: List<String>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val colors = LocalSkin.current.colors
    val scope = rememberCoroutineScope()
    val name = remember { deviceName(context) }
    val folder = remember { Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS) }
    val devices = remember { mutableStateMapOf<String, NearbyDevice>() }
    var desk by remember { mutableStateOf<LocalSendDesk?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var searching by remember { mutableStateOf(true) }
    var knock by remember { mutableStateOf<Knock?>(null) }
    var arrival by remember { mutableStateOf<NearbyArrival?>(null) }
    var sending by remember { mutableStateOf<NearbySending?>(null) }
    var to by remember { mutableStateOf<NearbyDevice?>(null) }
    var said by remember { mutableStateOf<String?>(null) }
    var pinFor by remember { mutableStateOf<NearbyDevice?>(null) }
    var pin by remember { mutableStateOf("") }
    // The counts of what moves are read a few times a second.
    var beat by remember { mutableIntStateOf(0) }

    fun send(device: NearbyDevice, withPin: String? = null) {
        val open = desk ?: return
        said = null
        to = device
        scope.launch {
            val offer = withContext(Dispatchers.IO) { LocalSend.offer(paths.map(::File)) }
            if (offer.isEmpty()) {
                said = "There are no files in what you picked."
                return@launch
            }
            val out = NearbySending(device, offer, open, name, Build.MODEL)
            sending = out
            said = try {
                when (withContext(Dispatchers.IO) { out.send(withPin) }) {
                    NearbySending.End.SENT -> "Sent to ${device.name}."
                    NearbySending.End.TURNED_DOWN -> "${device.name} said no."
                    NearbySending.End.BUSY -> "${device.name} is busy with other files. Try again in a moment."
                    NearbySending.End.STOPPED -> "Stopped."
                    NearbySending.End.NEEDS_PIN -> { pinFor = device; if (withPin == null) null else "That PIN wasn't right." }
                }
            } catch (e: Exception) {
                "Couldn't send: ${e.message ?: "the connection broke off"}"
            }
            sending = null
        }
    }

    LaunchedEffect(Unit) {
        try {
            withContext(Dispatchers.IO) {
                if (LocalAddresses.find().isEmpty()) throw IllegalStateException("Connect this phone to Wi-Fi, or turn on its hotspot, first.")
                val made = LocalSendDesk(
                    name, Build.MODEL, ShareKeys.tlsStore(File(context.filesDir, "share/localsend.p12")), folder,
                    ask = { offer ->
                        val asked = Knock(offer)
                        scope.launch { knock = asked }
                        val yes = runCatching { asked.answer.get(60, TimeUnit.SECONDS) }.getOrDefault(false)
                        scope.launch { if (knock === asked) knock = null }
                        yes
                    },
                    onArrival = { scope.launch { arrival = it } },
                    onDevice = { scope.launch { devices[it.fingerprint] = it } },
                )
                try {
                    made.start()
                } catch (e: Exception) {
                    made.close()
                    throw IllegalStateException("Another app, perhaps LocalSend itself, already receives files on this phone. Close it and try again.")
                }
                desk = made
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            problem = if (e is IllegalStateException && e.message != null) e.message else "Couldn't get ready: ${e.message ?: e.javaClass.simpleName}. Close this window and try again."
            searching = false
            return@LaunchedEffect
        }
        // Calling out finds most devices at once; knocking at every address finds the rest.
        launch(Dispatchers.IO) { desk?.search(); searching = false }
        while (true) {
            delay(5_000)
            withContext(Dispatchers.IO) { desk?.call() }
        }
    }
    LaunchedEffect(sending, arrival) {
        while (sending != null || arrival?.finished == false) { beat++; arrival?.look(); delay(250) }
        beat++
        arrival?.takeIf { it.landed.isNotEmpty() }?.let { done ->
            android.media.MediaScannerConnection.scanFile(context.applicationContext, done.landed.toList().map { it.path }.toTypedArray(), null, null)
        }
    }
    DisposableEffect(Unit) {
        val window = context.findActivity()?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // Phones throw away calls to everyone on the Wi-Fi unless an app asks to hear them.
        val ears = context.applicationContext.getSystemService(WifiManager::class.java)?.createMulticastLock("strata:localsend")?.apply { setReferenceCounted(false) }
        runCatching { ears?.acquire() }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            runCatching { ears?.release() }
            knock?.answer?.complete(false)
            val out = sending
            val open = desk
            Thread { out?.stop(); open?.close() }.start()
        }
    }

    MovingDialog(
        // A tap beside the window must not break off what is moving.
        onDismissRequest = {},
        title = { Text(if (paths.isEmpty()) "LocalSend" else if (paths.size == 1) "Send ${File(paths[0]).name}" else "Send ${paths.size} items", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val asked = knock
                val coming = arrival
                val going = sending
                problem?.let { Text(it, color = colors.error) }
                if (asked != null) {
                    val n = asked.arrival.files.size
                    Text("${asked.arrival.from} wants to send you ${if (n == 1) asked.arrival.files[0].name.substringAfterLast('/') else "$n files"} (${Sizes.short(context, asked.arrival.size)}).", style = MaterialTheme.typography.bodyLarge)
                    Row {
                        TextButton(onClick = { asked.answer.complete(true); knock = null }) { Text("Accept", fontWeight = FontWeight.SemiBold) }
                        TextButton(onClick = { asked.answer.complete(false); knock = null }) { Text("Decline") }
                    }
                }
                if (coming != null) beat.let {
                    Moving(
                        when {
                            !coming.finished -> "From ${coming.from}: ${coming.done} of ${coming.files.size}"
                            coming.problem != null -> "From ${coming.from}: ${coming.problem}. ${coming.done} of ${coming.files.size} arrived."
                            else -> "${if (coming.done == 1) "1 file" else "${coming.done} files"} from ${coming.from} in ${folder.name}."
                        },
                        coming.bytes, coming.size, !coming.finished,
                    ) { coming.stop() }
                }
                if (going != null) beat.let {
                    Moving(
                        if (going.bytes == 0L && going.done == 0) "Waiting for ${to?.name} to accept\u2026" else "To ${to?.name}: ${going.done} of ${going.count}",
                        going.bytes, going.size, true,
                    ) { Thread { going.stop() }.start() }
                }
                said?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                pinFor?.let { device ->
                    OutlinedTextField(pin, { pin = it }, singleLine = true, label = { Text("PIN shown on ${device.name}") }, modifier = Modifier.fillMaxWidth())
                    TextButton(enabled = pin.isNotBlank(), onClick = { pinFor = null; send(device, pin.trim()); pin = "" }) { Text("Send with PIN") }
                }
                if (desk == null && problem == null) {
                    // The first time, this phone makes a key of its own, which takes a while on slow phones.
                    Text("Getting ready\u2026", style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                    LinearProgressIndicator(Modifier.fillMaxWidth(), color = colors.progress, trackColor = colors.progressTrack)
                }
                if (desk != null && going == null) {
                    if (devices.isEmpty()) {
                        Text(
                            if (searching) "Looking for devices\u2026" else "No device found yet. Open LocalSend, or this window in Strata, on the other device. Both must be on the same Wi-Fi.",
                            style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary,
                        )
                        if (searching) LinearProgressIndicator(Modifier.fillMaxWidth(), color = colors.progress, trackColor = colors.progressTrack)
                    }
                    for (device in devices.values.sortedBy { it.name.lowercase() }) {
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(enabled = paths.isNotEmpty()) { send(device) }.padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(if (device.type == "mobile") Icons.Rounded.Smartphone else Icons.Rounded.Computer, contentDescription = null, tint = colors.accent, modifier = Modifier.size(28.dp))
                            Column(Modifier.padding(start = 12.dp)) {
                                Text(device.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(listOf(device.model, device.address).filter { it.isNotBlank() }.joinToString(" \u00b7 "), style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                            }
                        }
                    }
                    Text(
                        (if (paths.isEmpty()) "To send, select files, then More, then LocalSend. " else "") +
                            "While this window is open, others see this phone as \u201c$name\u201d. Files you accept go to ${folder.name}.",
                        style = MaterialTheme.typography.bodySmall, color = colors.textSecondary,
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(if (sending != null || beat >= 0 && arrival?.finished == false) "Stop and close" else "Close") } },
    )
}

/** What is on its way, how far it has got, and a way to stop it. */
@Composable
private fun Moving(words: String, bytes: Long, size: Long, going: Boolean, onStop: () -> Unit) {
    val colors = LocalSkin.current.colors
    Column(Modifier.fillMaxWidth()) {
        Text(words, style = MaterialTheme.typography.bodyMedium)
        if (going) {
            LinearProgressIndicator(
                progress = { if (size <= 0) 0f else (bytes.toFloat() / size).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp), color = colors.progress, trackColor = colors.progressTrack,
            )
            TextButton(onClick = onStop) { Text("Stop") }
        }
    }
}

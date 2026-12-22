package app.strata.net

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.FolderShared
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.KeyboardType
import app.strata.motion.MovingDialog
import app.strata.skin.LocalSkin
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Looks for Windows and Samba computers on the phone's Wi-Fi, lists the folders the chosen one shares,
 * and hands back a filled-in Windows-share connection for the picked folder. Nothing is saved here.
 */
@Composable
internal fun FindComputersDialog(onDismiss: () -> Unit, onPick: (NetConfig) -> Unit) {
    val colors = LocalSkin.current.colors
    val scope = rememberCoroutineScope()
    val found = remember { mutableStateListOf<FoundComputer>() }
    var searching by remember { mutableStateOf(true) }
    var noNetwork by remember { mutableStateOf(false) }
    var chosen by remember { mutableStateOf<FoundComputer?>(null) }
    var shares by remember { mutableStateOf<List<FoundShare>?>(null) }
    var loadingShares by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var user by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var askJob by remember { mutableStateOf<Job?>(null) }
    // Media servers (DLNA) answer a question sent to the whole network, so they are asked alongside the sweep.
    val media = remember { mutableStateListOf<MediaServer>() }

    LaunchedEffect(Unit) {
        runCatching { Dlna.find { server -> scope.launch { if (media.none { it.udn == server.udn && it.location == server.location }) media += server } } }
    }
    LaunchedEffect(Unit) {
        val own = LocalAddresses.find()
        if (own.isEmpty()) {
            noNetwork = true
        } else {
            SmbFinder.sweep(SmbFinder.neighbours(own)) { computer ->
                scope.launch { if (found.none { it.address == computer.address }) found += computer }
            }
        }
        searching = false
    }

    fun askShares(computer: FoundComputer) {
        askJob?.cancel()
        chosen = computer
        shares = null
        problem = null
        loadingShares = true
        askJob = scope.launch {
            try {
                shares = SmbFinder.shares(computer.address, computer.port, user.trim(), password)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                problem = if (user.isBlank()) {
                    "${computer.name} wants a user name and password to show its shared folders."
                } else {
                    "${computer.name} didn't accept that: ${e.message ?: "sign-in failed"}"
                }
            } finally {
                loadingShares = false
            }
        }
    }

    val computer = chosen
    MovingDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (computer == null) "On this Wi-Fi" else computer.name) },
        text = {
            Column(
                Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (computer == null) {
                    if (searching) {
                        Text("Looking for computers that share folders…", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    when {
                        noNetwork -> Text("The phone isn't on a Wi-Fi or local network.")
                        !searching && found.isEmpty() && media.isEmpty() -> Text(
                            "No computer answered. Check that the computer is on the same Wi-Fi and has file sharing turned on.",
                        )
                    }
                    for (m in media.sortedBy { it.name.lowercase() }) {
                        val at = runCatching { java.net.URI(m.control) }.getOrNull()
                        Choice(Icons.Filled.Tv, m.name, "Media server · photos, music and video to play or copy") {
                            if (at == null || at.host == null) return@Choice
                            val taken = Net.store.data.value.connections.map { it.name }.toSet()
                            var name = m.name.replace('/', ' ').trim().ifEmpty { "Media server" }
                            var n = 2
                            while (name in taken) name = "${m.name.replace('/', ' ').trim()} (${n++})"
                            onPick(
                                NetConfig(
                                    id = UUID.randomUUID().toString(),
                                    name = name,
                                    kind = NetKind.DLNA,
                                    host = at.host,
                                    port = if (at.port > 0) at.port else 80,
                                    share = at.rawPath.orEmpty() + (at.rawQuery?.let { "?$it" } ?: ""),
                                    domain = m.udn,
                                    readOnly = true,
                                ),
                            )
                        }
                    }
                    for (c in found.sortedWith(compareBy<FoundComputer> { it.name == it.address }.thenBy { it.name.lowercase() })) {
                        Choice(Icons.Filled.Computer, c.name, if (c.name == c.address) "" else c.address) { askShares(c) }
                    }
                } else {
                    Text(computer.address, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                    if (loadingShares) LinearProgressIndicator(Modifier.fillMaxWidth())
                    problem?.let { Text(it) }
                    val list = shares
                    if (list != null) {
                        if (list.isEmpty()) Text("${computer.name} shares no folders with this sign-in.")
                        for (s in list) {
                            Choice(Icons.Filled.FolderShared, s.name, s.comment) {
                                val taken = Net.store.data.value.connections.map { it.name }.toSet()
                                var name = "${s.name} on ${computer.name}"
                                var n = 2
                                while (name in taken) name = "${s.name} on ${computer.name} (${n++})"
                                onPick(
                                    NetConfig(
                                        id = UUID.randomUUID().toString(),
                                        name = name,
                                        kind = NetKind.SMB,
                                        host = computer.address,
                                        port = if (computer.port == NetKind.SMB.defaultPort) 0 else computer.port,
                                        user = user.trim(),
                                        password = password,
                                        share = s.name,
                                    ),
                                )
                            }
                        }
                    }
                    if (problem != null || (list != null && user.isBlank())) {
                        Field("User name", user, placeholder = "Leave empty for guest") { user = it }
                        Field("Password", password, keyboard = KeyboardType.Password, secret = true) { password = it }
                        TextButton(onClick = { askShares(computer) }, enabled = !loadingShares) { Text("Show shared folders") }
                    }
                }
            }
        },
        confirmButton = {
            if (computer != null) {
                TextButton(onClick = { askJob?.cancel(); chosen = null; shares = null; problem = null }) { Text("Other computers") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

/** The phone's paired Bluetooth devices; Android's leave to use Bluetooth is asked for first. */
@Composable
internal fun BluetoothDialog(onDismiss: () -> Unit, onPick: (BluetoothFiles.Paired) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val colors = LocalSkin.current.colors
    var allowed by remember { mutableStateOf(BluetoothFiles.allowed(context)) }
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { allowed = it }
    MovingDialog(
        onDismissRequest = onDismiss,
        title = { Text("Bluetooth") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val paired = if (allowed) BluetoothFiles.paired(context) else emptyList()
                when {
                    !allowed -> Text("Strata needs Android's leave to see the devices paired with this phone.")
                    !BluetoothFiles.isOn(context) -> Text("Bluetooth is off. Switch it on, then open this again.")
                    paired.isEmpty() -> Text("No device is paired with this phone. Pair one in Android's Bluetooth settings first.")
                    else -> Text(
                        "Only devices that offer their files over Bluetooth can be opened: older phones, some cameras, and computers set up for it. Most newer phones don't.",
                        style = MaterialTheme.typography.bodySmall, color = colors.textSecondary,
                    )
                }
                for (item in paired) Choice(Icons.Filled.Computer, item.name, item.address) { onPick(item) }
            }
        },
        confirmButton = {
            val permission = BluetoothFiles.permission
            if (!allowed && permission != null) TextButton(onClick = { ask.launch(permission) }) { Text("Allow") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

/** What is plugged into the phone's USB socket that Strata can open itself; tapping one asks Android's leave first. */
@Composable
internal fun CableDialog(onDismiss: () -> Unit, onPick: (Cable.Plugged) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var found by remember { mutableStateOf(Cable.plugged(context)) }
    var problem by remember { mutableStateOf<String?>(null) }
    // Something may be plugged in while the list is open.
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(1500); found = Cable.plugged(context) } }
    MovingDialog(
        onDismissRequest = onDismiss,
        title = { Text("On a cable") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (found.isEmpty()) {
                    Text("Nothing Strata can open is plugged in. Connect a camera, another phone or a USB drive to this phone's socket; an adapter (OTG) is usually needed.")
                    Text(
                        "On the other phone, choose \"File transfer\" in its USB notification.",
                        style = MaterialTheme.typography.bodySmall, color = LocalSkin.current.colors.textSecondary,
                    )
                }
                for (item in found) {
                    val drive = item.kind == NetKind.USBDRIVE
                    Choice(
                        if (drive) Icons.Filled.FolderShared else Icons.Filled.Computer,
                        item.name,
                        if (drive) "USB drive · read with Strata's own driver (FAT32 only). Android stops showing it until it is plugged in again." else "Camera or phone · browse and copy its files",
                    ) {
                        problem = null
                        scope.launch {
                            if (Cable.allow(context, item.device)) onPick(item) else problem = "Android didn't let Strata use ${item.name}. Tap it again and choose Allow."
                        }
                    }
                }
                problem?.let { Text(it, color = LocalSkin.current.colors.error) }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun Choice(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, detail: String, onClick: () -> Unit) {
    val colors = LocalSkin.current.colors
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = colors.accent, modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (detail.isNotEmpty()) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

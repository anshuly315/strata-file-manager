package app.strata.net

import android.text.format.Formatter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.strata.feel.LocalHaptics
import app.strata.motion.MovingDialog
import app.strata.skin.IconRole
import app.strata.skin.LocalSkin
import app.strata.skin.PackIcon
import app.strata.skin.SkinBackdrop
import app.strata.skin.barTitle
import app.strata.skin.skinCard
import app.strata.skin.skinTopBarColors
import app.strata.vfs.Paths

/**
 * Nearby sharing with the LocalSend apps on other phones and computers. While this screen is open the phone can be
 * seen and sent to. [toSend] holds the files picked in the browser, if this screen was opened to send them.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NearbyScreen(toSend: List<String>, onBack: () -> Unit, onOpenFolder: (String) -> Unit, onSent: () -> Unit) {
    val context = LocalContext.current
    val colors = LocalSkin.current.colors
    val devices by Nearby.devices.collectAsStateWithLifecycle()
    val ask by Nearby.ask.collectAsStateWithLifecycle()
    val transfer by Nearby.transfer.collectAsStateWithLifecycle()
    val problem by Nearby.problem.collectAsStateWithLifecycle()
    val haptics = LocalHaptics.current
    DisposableEffect(Unit) {
        Nearby.open(context)
        onDispose { Nearby.close() }
    }

    SkinBackdrop {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = colors.text,
            topBar = {
                TopAppBar(
                    colors = skinTopBarColors(),
                    navigationIcon = {
                        IconButton(onClick = onBack) { PackIcon(IconRole.BACK, Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                    },
                    title = { Text(barTitle("Nearby sharing")) },
                    actions = {
                        IconButton(onClick = { Nearby.refresh() }) {
                            PackIcon(IconRole.REFRESH, Icons.Filled.Refresh, contentDescription = "Look again")
                        }
                    },
                )
            },
        ) { padding ->
            Column(
                Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    "Other devices see this phone as “${Nearby.alias}” while this screen is open. " +
                        "They need the free LocalSend app and the same Wi-Fi.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                )
                problem?.let { Text(it, color = colors.error) }

                if (toSend.isNotEmpty()) {
                    val what = if (toSend.size == 1) Paths.name(toSend[0]) else "${toSend.size} items"
                    Text("Send $what to…", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                } else {
                    Text("Devices nearby", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
                if (devices.isEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LinearProgressIndicator(Modifier.weight(1f))
                    }
                    Text(
                        "Looking… Open LocalSend on the other device. If nothing shows up, check both are on the same Wi-Fi " +
                            "and that the Wi-Fi doesn't keep devices apart (guest networks often do).",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                }
                for (device in devices) {
                    val busy = transfer?.let { !it.finished } == true
                    DeviceRow(device, enabled = toSend.isNotEmpty() && !busy) {
                        haptics.tap()
                        Nearby.send(device, toSend)
                    }
                }
                if (toSend.isEmpty() && devices.isNotEmpty()) {
                    Text(
                        "To send, select files in a folder and pick More › Send to a nearby device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                }

                AnimatedVisibility(visible = transfer != null) {
                    transfer?.let { t -> TransferCard(t, onOpenFolder = onOpenFolder, onDone = { Nearby.dismissTransfer(); if (t.sending && t.problem == null) onSent() }) }
                }
            }
        }
    }

    ask?.let { a ->
        MovingDialog(
            onDismissRequest = {},
            title = { Text("${a.from.name} wants to send") },
            text = {
                Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "${a.files.size} file${if (a.files.size == 1) "" else "s"}, ${app.strata.settings.Sizes.short(context, a.totalSize)}. " +
                            "They go to Download/Strata.",
                    )
                    for (f in a.files.take(20)) {
                        Text(f.fileName, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (a.files.size > 20) Text("and ${a.files.size - 20} more", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                }
            },
            confirmButton = { TextButton(onClick = { Nearby.answer(true) }) { Text("Accept") } },
            dismissButton = { TextButton(onClick = { Nearby.answer(false) }) { Text("Decline") } },
        )
    }
}

private fun iconFor(device: NearbyDevice): ImageVector = when (device.info.deviceType) {
    "mobile" -> Icons.Filled.PhoneAndroid
    "web" -> Icons.Filled.Language
    "server", "headless" -> Icons.Filled.Storage
    else -> Icons.Filled.Computer
}

@Composable
private fun DeviceRow(device: NearbyDevice, enabled: Boolean, onClick: () -> Unit) {
    val colors = LocalSkin.current.colors
    Row(
        Modifier.fillMaxWidth().skinCard().clickable(enabled = enabled, onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(iconFor(device), contentDescription = null, tint = colors.accent, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(device.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(device.info.deviceModel, device.address).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TransferCard(t: NearbyTransfer, onOpenFolder: (String) -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val colors = LocalSkin.current.colors
    Column(Modifier.fillMaxWidth().skinCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val title = when {
            !t.finished && t.sending && t.total == 0L -> "Waiting for ${t.who} to accept…"
            !t.finished && t.sending -> "Sending to ${t.who}"
            !t.finished -> "Receiving from ${t.who}"
            t.problem != null -> t.problem
            t.sending -> "Sent to ${t.who}"
            else -> "Received from ${t.who}"
        }
        Text(title, style = MaterialTheme.typography.titleSmall, color = if (t.finished && t.problem != null) colors.error else colors.text)
        if (!t.finished) {
            app.strata.motion.ProgressLine(
                fraction = if (t.total > 0) t.done.toFloat() / t.total else null,
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (t.total > 0) {
            Text(
                "${app.strata.settings.Sizes.short(context, t.done)} of ${app.strata.settings.Sizes.short(context, t.total)} · ${t.files} file${if (t.files == 1) "" else "s"}",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
        }
        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
            if (!t.finished && t.sending) TextButton(onClick = { Nearby.cancelSending() }) { Text("Cancel") }
            if (t.finished && !t.sending && t.folder != null) TextButton(onClick = { onOpenFolder(t.folder) }) { Text("Show files") }
            if (t.finished) TextButton(onClick = onDone) { Text("OK") }
        }
    }
}

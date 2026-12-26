package app.strata.elevated

import app.strata.feel.turns
import app.strata.ui.readingWidth
import app.strata.skin.IconRole
import app.strata.skin.PackIcon
import app.strata.skin.barTitle
import app.strata.skin.skinTopBarColors
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import app.strata.feel.FeelSwitch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.strata.adb.AdbStage
import app.strata.adb.PairingNotifier
import app.strata.adb.WirelessAdb
import app.strata.adb.WirelessState
import app.strata.skin.LocalSkin
import app.strata.skin.SkinBackdrop
import app.strata.skin.skinBarColor
import app.strata.skin.skinCard

/** Where the person turns elevated access on and sees which method is in use. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ElevatedScreen(onBack: () -> Unit) {
    val state by Elevated.state.collectAsStateWithLifecycle()
    val wireless by WirelessAdb.state.collectAsStateWithLifecycle()
    val colors = LocalSkin.current.colors
    val context = LocalContext.current

    // Also runs when coming back from Shizuku or Settings, so the cards never show stale news.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { Elevated.recheck() }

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
                    title = { Text(barTitle("Elevated access")) },
                    actions = {
                        IconButton(onClick = {
                            Elevated.recheck()
                            Elevated.nudgeShizuku(context)
                        }) { PackIcon(IconRole.REFRESH, Icons.Filled.Refresh, contentDescription = "Check again") }
                    },
                )
            },
        ) { padding ->
            Column(
                Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).then(Modifier.readingWidth()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.fillMaxWidth().skinCard().padding(16.dp)) {
                    Row(Modifier.turns(state.enabled, onChange = Elevated::setEnabled), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Use elevated access", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Opens Android/data, Android/obb and system folders that normal storage access can't reach.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary,
                            )
                        }
                        FeelSwitch(
                            checked = state.enabled,
                            onCheckedChange = null,
                            modifier = Modifier.padding(start = 12.dp),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        summary(state),
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (state.connected) colors.accent else colors.text,
                        fontWeight = FontWeight.Medium,
                    )
                    if (state.connecting) {
                        LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp), color = LocalSkin.current.colors.progress, trackColor = LocalSkin.current.colors.progressTrack)
                    }
                    state.note?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.error, modifier = Modifier.padding(top = 8.dp))
                    }
                }

                Method(
                    title = "Root",
                    status = when (state.rootAvailable) {
                        null -> "Not checked yet"
                        true -> if (state.mode == ElevatedMode.ROOT) "In use" else "Available"
                        false -> "Not available on this phone"
                    },
                    good = state.rootAvailable == true,
                    detail = "Full access to every folder. Needs a rooted phone; your root manager will ask you to allow Strata.",
                )

                Method(
                    title = "Shizuku",
                    status = when {
                        state.mode == ElevatedMode.SHIZUKU -> "In use"
                        state.shizukuGranted -> "Ready"
                        state.shizukuRunning -> "Running, waiting for your permission"
                        state.shizukuInstalled -> "Installed, but not running"
                        else -> "Not installed"
                    },
                    good = state.shizukuGranted,
                    detail = when {
                        state.shizukuRunning ->
                            "Reaches Android/data, Android/obb and most system folders. " +
                                "Other apps' private data stays closed unless Shizuku itself runs as root."
                        state.shizukuInstalled ->
                            "Start Shizuku inside its own app, with wireless debugging or from a computer. " +
                                "It has to be started again after each restart of the phone."
                        else ->
                            "Shizuku is a free app that lends other apps the access of the adb shell, without root. " +
                                "Install it, start it, then come back here."
                    },
                    actionLabel = when {
                        state.shizukuGranted -> null
                        state.shizukuRunning -> "Allow Strata"
                        state.shizukuInstalled -> "Open Shizuku"
                        else -> null
                    },
                    onAction = {
                        if (state.shizukuRunning) {
                            Elevated.requestShizuku()
                        } else {
                            val launch = context.packageManager.getLaunchIntentForPackage(Elevated.SHIZUKU_PACKAGE)
                            if (launch != null) runCatching { context.startActivity(launch) }
                        }
                    },
                )

                WirelessCard(state, wireless)
            }
        }
    }
}

/** Strata's own route: pair with the phone's Wireless debugging once, then start the helper through it. */
@Composable
private fun WirelessCard(elevated: ElevatedState, wireless: WirelessState) {
    val colors = LocalSkin.current.colors
    val context = LocalContext.current
    var code by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("") }
    // The code is typed into a notification, so ask for notifications before pairing starts.
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        beginPairing(context)
    }
    val pair = {
        val needsAsking = Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (needsAsking) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) else beginPairing(context)
    }
    val waitingForScreen = wireless.stage == AdbStage.WAITING_FOR_CODE_SCREEN
    // Notifications may have been allowed in Settings in the meantime.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { WirelessAdb.showNotification() }
    val pairing = wireless.stage == AdbStage.WAITING_FOR_CODE_SCREEN ||
        wireless.stage == AdbStage.CODE_NEEDED || wireless.stage == AdbStage.PAIRING
    val inUse = elevated.mode == ElevatedMode.ADB
    Column(Modifier.fillMaxWidth().skinCard().padding(16.dp)) {
        Text("Wireless debugging", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
            when {
                !wireless.supported -> "Needs Android 11 or newer"
                inUse -> "In use"
                wireless.stage == AdbStage.STARTING -> "Starting the helper\u2026"
                wireless.stage == AdbStage.PAIRING -> "Pairing\u2026"
                wireless.stage == AdbStage.CODE_NEEDED -> "Waiting for the pairing code"
                wireless.stage == AdbStage.WAITING_FOR_CODE_SCREEN -> "Waiting for the phone's pairing screen"
                wireless.paired && wireless.debuggingOn == false -> "Paired, but Wireless debugging is off"
                wireless.paired -> "Paired"
                else -> "Not paired yet"
            },
            style = MaterialTheme.typography.bodyLarge,
            color = if (inUse || wireless.paired) colors.accent else colors.text,
            modifier = Modifier.padding(top = 2.dp),
        )
        Text(
            when {
                !wireless.supported -> "Wireless debugging arrived with Android 11."
                pairing ->
                    "In Developer options open Wireless debugging and tap \"Pair device with pairing code\". " +
                        "Keep that screen open and type its six-digit code into Strata's notification" +
                        (if (PairingNotifier.allowed(context)) "." else ", or here in split screen. Notifications are off for Strata.") +
                        (if (waitingForScreen) {
                            " If Strata doesn't notice the pairing screen, also enter the port: " +
                                "the number after the colon under \"IP address & Port\" on that screen."
                        } else {
                            ""
                        })
                inUse -> "The helper keeps running until the phone restarts, even if you switch Wireless debugging off again."
                wireless.paired ->
                    "Switch on Wireless debugging in Developer options with Wi-Fi connected, then tap Start. " +
                        "After that the helper keeps running until the phone restarts."
                else ->
                    "No root, extra app or computer needed. Strata pairs once with this phone's own Wireless debugging, " +
                        "then starts its helper with the access of the adb shell. Needs Developer options and Wi-Fi."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary,
            modifier = Modifier.padding(top = 6.dp),
        )
        wireless.note?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.error, modifier = Modifier.padding(top = 8.dp))
        }
        when {
            !wireless.supported || inUse -> Unit
            pairing -> {
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = code,
                        onValueChange = { typed -> code = typed.filter { it.isDigit() }.take(6) },
                        label = { Text("Pairing code") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.weight(1f),
                    )
                    if (waitingForScreen) {
                        OutlinedTextField(
                            value = port,
                            onValueChange = { typed -> port = typed.filter { it.isDigit() }.take(5) },
                            label = { Text("Port") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalButton(
                        onClick = { WirelessAdb.submitCode(code, port.toIntOrNull().takeIf { waitingForScreen }) },
                        enabled = code.length == 6 && wireless.stage != AdbStage.PAIRING &&
                            (!waitingForScreen || port.isNotEmpty()),
                    ) { Text("Pair") }
                    TextButton(onClick = { WirelessAdb.cancelPairing() }, modifier = Modifier.padding(start = 8.dp)) { Text("Cancel") }
                }
            }
            wireless.stage == AdbStage.STARTING -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp), color = LocalSkin.current.colors.progress, trackColor = LocalSkin.current.colors.progressTrack)
            wireless.paired -> {
                if (wireless.askPort) {
                    OutlinedTextField(
                        value = port,
                        onValueChange = { typed -> port = typed.filter { it.isDigit() }.take(5) },
                        label = { Text("Wireless debugging port") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
                Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalButton(onClick = {
                        port.toIntOrNull()?.let { WirelessAdb.rememberPort(it) }
                        Elevated.setEnabled(true)
                    }) { Text("Start") }
                    TextButton(onClick = pair, modifier = Modifier.padding(start = 8.dp)) { Text("Pair again") }
                }
            }
            else -> FilledTonalButton(onClick = pair, modifier = Modifier.padding(top = 12.dp)) {
                Text("Pair with this phone")
            }
        }
    }
}

private fun beginPairing(context: Context) {
    WirelessAdb.startPairing()
    // Developer options, scrolled to the Wireless debugging row where the phone supports that.
    val developer = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
        .putExtra(":settings:fragment_args_key", "toggle_adb_wireless")
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(developer)
    } catch (_: Exception) {
        runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

private fun summary(state: ElevatedState): String = when {
    !state.enabled -> "Off"
    state.mode == ElevatedMode.ROOT -> "On, using root"
    state.mode == ElevatedMode.SHIZUKU -> if (state.helperUid == 0) "On, through Shizuku with root" else "On, through Shizuku"
    state.mode == ElevatedMode.ADB -> "On, through wireless debugging"
    state.connecting -> "Connecting\u2026"
    else -> "On, but no method is ready yet. Set one up below."
}

@Composable
private fun Method(
    title: String,
    status: String,
    good: Boolean,
    detail: String,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
) {
    val colors = LocalSkin.current.colors
    Column(Modifier.fillMaxWidth().skinCard().padding(16.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
            status,
            style = MaterialTheme.typography.bodyLarge,
            color = if (good) colors.accent else colors.text,
            modifier = Modifier.padding(top = 2.dp),
        )
        Text(detail, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary, modifier = Modifier.padding(top = 6.dp))
        if (actionLabel != null) {
            FilledTonalButton(onClick = onAction, modifier = Modifier.padding(top = 12.dp)) { Text(actionLabel) }
        }
    }
}

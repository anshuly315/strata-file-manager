package app.strata.elevated

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.strata.skin.LocalSkin
import app.strata.skin.SkinBackdrop
import app.strata.skin.skinBarColor
import app.strata.skin.skinCard

/** Where the person turns elevated access on and sees which method is in use. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ElevatedScreen(onBack: () -> Unit) {
    val state by Elevated.state.collectAsStateWithLifecycle()
    val colors = LocalSkin.current.colors
    val context = LocalContext.current

    LaunchedEffect(Unit) { Elevated.recheck() }

    SkinBackdrop {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = colors.text,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = skinBarColor()),
                    navigationIcon = {
                        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                    },
                    title = { Text("Elevated access") },
                    actions = {
                        IconButton(onClick = Elevated::recheck) { Icon(Icons.Filled.Refresh, contentDescription = "Check again") }
                    },
                )
            },
        ) { padding ->
            Column(
                Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.fillMaxWidth().skinCard().padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Use elevated access", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Opens Android/data, Android/obb and system folders that normal storage access can't reach.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary,
                            )
                        }
                        Switch(
                            checked = state.enabled,
                            onCheckedChange = Elevated::setEnabled,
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
                        LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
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
            }
        }
    }
}

private fun summary(state: ElevatedState): String = when {
    !state.enabled -> "Off"
    state.mode == ElevatedMode.ROOT -> "On, using root"
    state.mode == ElevatedMode.SHIZUKU -> if (state.helperUid == 0) "On, through Shizuku with root" else "On, through Shizuku"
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

package app.strata.net

import app.strata.feel.ChoiceChip
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import app.strata.feel.turns
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Cable
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.Storage
import androidx.activity.result.IntentSenderRequest
import androidx.compose.material.icons.filled.AddToDrive
import androidx.compose.material.icons.filled.CloudCircle
import androidx.compose.material.icons.filled.CloudQueue
import kotlinx.coroutines.Job
import com.google.android.gms.auth.api.identity.Identity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.filled.FolderShared
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.AssistChip
import app.strata.skin.IconRole
import app.strata.skin.PackIcon
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Usb
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import app.strata.motion.MovingDialog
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
import app.strata.feel.FeelSwitch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.strata.skin.LocalSkin
import app.strata.skin.SkinBackdrop
import app.strata.skin.barTitle
import app.strata.skin.skinCard
import app.strata.skin.skinTopBarColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/** Saved network connections, and the switches that share this phone's files with other devices. */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun NetworkScreen(onBack: () -> Unit, onOpenFolder: (String) -> Unit) {
    val context = LocalContext.current
    val store = remember {
        Net.init(context)
        Net.store
    }
    val data by store.data.collectAsStateWithLifecycle()
    val colors = LocalSkin.current.colors
    var editing by remember { mutableStateOf<NetConfig?>(null) }
    // Opened straight on "Share this phone" (from Tools): Back then leaves the screen instead of showing the list.
    val shareOnly = remember { Net.pendingShare.value.also { Net.pendingShare.value = false } }
    var sharing by remember { mutableStateOf(shareOnly) }
    // Asked for while this screen is already open (the Quick Settings tile held down).
    val shareAsked by Net.pendingShare.collectAsState()
    LaunchedEffect(shareAsked) { if (shareAsked) { Net.pendingShare.value = false; editing = null; sharing = true } }
    fun leave() {
        when {
            editing != null -> editing = null
            sharing && !shareOnly -> sharing = false
            else -> onBack()
        }
    }
    var pickProblem by remember { mutableStateOf<String?>(null) }
    var onCable by remember { mutableStateOf(false) }
    /** The Google account whose shared drives are being looked through. */
    var sharedDrives by remember { mutableStateOf<NetConfig?>(null) }
    var waking by remember { mutableStateOf<String?>(null) }
    var megaSignIn by remember { mutableStateOf(false) }
    var onBluetooth by remember { mutableStateOf(false) }
    val driveScope = rememberCoroutineScope()
    var signingIn by remember { mutableStateOf(false) }
    var oneDriveSteps by remember { mutableStateOf(false) }
    // What has to be set in Dropbox's App Console before its sign-in page lets Strata in.
    var dropboxSetup by remember { mutableStateOf(false) }
    var findingComputers by remember { mutableStateOf(false) }
    // Signed in: learn the account's address from Drive itself, then save the connection and open it.
    fun driveReady(token: String?) {
        if (token == null) {
            signingIn = false
            pickProblem = "Google didn't give Strata access to Drive"
            return
        }
        GoogleDrive.remember(token)
        driveScope.launch {
            try {
                val probe = NetConfig(id = "probe", name = "Google Drive", kind = NetKind.GDRIVE, host = "")
                val email = DriveFileSystem(probe, token = { token }).let { fs -> try { fs.account() } finally { fs.close() } }
                val taken = data.connections.map { it.name }.toSet()
                var name = "Google Drive"
                var n = 2
                while (name in taken) name = "Google Drive (${n++})"
                val config = NetConfig(id = UUID.randomUUID().toString(), name = name, kind = NetKind.GDRIVE, host = "", user = email)
                store.save(config)
                onOpenFolder(Net.folderOf(config))
            } catch (e: Exception) {
                pickProblem = e.message ?: "Couldn't reach Google Drive"
            } finally {
                signingIn = false
            }
        }
    }
    val driveConsent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { outcome ->
        try {
            driveReady(Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(outcome.data).accessToken)
        } catch (e: Exception) {
            signingIn = false
            pickProblem = GoogleDrive.explain(context, e)
        }
    }
    fun addDrive() {
        signingIn = true
        Identity.getAuthorizationClient(context).authorize(GoogleDrive.request())
            .addOnSuccessListener { result ->
                val ask = result.pendingIntent
                if (result.hasResolution() && ask != null) {
                    driveConsent.launch(IntentSenderRequest.Builder(ask.intentSender).build())
                } else {
                    driveReady(result.accessToken)
                }
            }
            .addOnFailureListener { e ->
                signingIn = false
                pickProblem = GoogleDrive.explain(context, e)
            }
    }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) {
            try {
                val config = SharedFolderFileSystem.connect(context, tree, data.connections.map { it.name }.toSet())
                store.save(config)
                onOpenFolder(Net.folderOf(config))
            } catch (e: Exception) {
                pickProblem = "Strata couldn't keep access to that folder: ${e.message ?: "the app said no"}"
            }
        }
    }
    var removing by remember { mutableStateOf<NetConfig?>(null) }
    // Dropbox and OneDrive: their own sign-in page opens in the browser, which comes back to Strata when done.
    var cloudSignIn by remember { mutableStateOf<Pair<NetKind, Job>?>(null) }
    fun addCloud(kind: NetKind) {
        cloudSignIn?.second?.cancel()
        val job = driveScope.launch {
            try {
                val config = Clouds.signIn(context, kind, data.connections.map { it.name }.toSet())
                store.save(config)
                onOpenFolder(Net.folderOf(config))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                pickProblem = e.message ?: "Couldn't sign in to ${kind.label}"
            } finally {
                if (cloudSignIn?.first == kind) cloudSignIn = null
            }
        }
        cloudSignIn = kind to job
    }

    // Tapped on Home: go straight to that service's sign-in, with the waiting line and Cancel shown here.
    val pending by Net.pendingSignIn.collectAsState()
    LaunchedEffect(pending) {
        val kind = pending ?: return@LaunchedEffect
        Net.pendingSignIn.value = null
        when {
            data.connections.any { it.kind == kind } -> Unit
            kind == NetKind.GDRIVE -> addDrive()
            kind == NetKind.MEGA -> megaSignIn = true
            Clouds.ready(kind) -> addCloud(kind)
            kind == NetKind.ONEDRIVE -> oneDriveSteps = true
        }
    }

    BackHandler { leave() }

    SkinBackdrop {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = colors.text,
            topBar = {
                val form = editing
                TopAppBar(
                    colors = skinTopBarColors(),
                    navigationIcon = {
                        IconButton(onClick = { leave() }) {
                            PackIcon(IconRole.BACK, Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                    title = {
                        Text(
                            barTitle(
                                when {
                                    form == null && sharing -> "Share this phone"
                                    form == null -> "Network"
                                    data.connections.any { it.id == form.id } -> "Edit connection"
                                    else -> "New connection"
                                },
                            ),
                        )
                    },
                )
            },
        ) { padding ->
            val form = editing
            if (form != null) {
                ConnectionForm(
                    initial = form,
                    modifier = Modifier.fillMaxSize().padding(padding),
                    onCancel = { editing = null },
                    onSave = { config ->
                        store.save(config)
                        Net.mounts.forget(config.id)
                        editing = null
                    },
                )
            } else if (sharing) {
                SharePage(data.share, onChange = store::setShare, modifier = Modifier.fillMaxSize().padding(padding))
            } else {
                Column(
                    Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // ---- Cloud ----
                    SectionTitle("Cloud")
                    val clouds = data.connections.filter { it.kind.signsIn }
                    val tiles = buildList<@Composable (Modifier) -> Unit> {
                        for (config in clouds) {
                            add { m ->
                                CloudTile(
                                    icon = iconFor(config.kind),
                                    title = config.name,
                                    detail = if (config.kind == NetKind.GDRIVE && config.share.isNotEmpty()) config.address else config.user.ifEmpty { config.kind.label },
                                    modifier = m,
                                    onClick = { onOpenFolder(Net.folderOf(config)) },
                                    onRemove = { removing = config },
                                    more = if (config.kind == NetKind.GDRIVE && config.share.isEmpty()) "Shared drives…" to { sharedDrives = config } else null,
                                )
                            }
                        }
                        if (clouds.none { it.kind == NetKind.GDRIVE }) {
                            add { m ->
                                CloudTile(iconFor(NetKind.GDRIVE), "Google Drive", if (signingIn) "Signing in…" else "Add", m, adding = true, enabled = !signingIn, onClick = { addDrive() })
                            }
                        }
                        if (Clouds.ready(NetKind.DROPBOX)) {
                            val waiting = cloudSignIn?.first == NetKind.DROPBOX
                            add { m ->
                                CloudTile(iconFor(NetKind.DROPBOX), "Dropbox", if (waiting) "Waiting…" else "Add", m, adding = true, enabled = !waiting, onClick = { addCloud(NetKind.DROPBOX) })
                            }
                        }
                        val waitingOneDrive = cloudSignIn?.first == NetKind.ONEDRIVE
                        add { m ->
                            // Without its own sign-in, OneDrive comes in through the OneDrive app's folders in Android's chooser.
                            CloudTile(
                                iconFor(NetKind.ONEDRIVE), "OneDrive", if (waitingOneDrive) "Waiting…" else "Add", m, adding = true, enabled = !waitingOneDrive,
                                onClick = { if (Clouds.ready(NetKind.ONEDRIVE)) addCloud(NetKind.ONEDRIVE) else oneDriveSteps = true },
                            )
                        }
                        add { m -> CloudTile(iconFor(NetKind.MEGA), "MEGA", "Add", m, adding = true, onClick = { megaSignIn = true }) }
                    }
                    val perRow = if (androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.5f) 2 else 3
                    for (row in tiles.chunked(perRow)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            for (tile in row) tile(Modifier.weight(1f))
                            repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    cloudSignIn?.let { (kind, job) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Waiting for ${kind.label} in the browser…", style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary, modifier = Modifier.weight(1f))
                            TextButton(onClick = { job.cancel(); cloudSignIn = null }) { Text("Cancel") }
                        }
                    }
                    // Once a Dropbox account is in, its side is set up: the help only shows before then, or
                    // while a sign-in is waiting (another account's error page).
                    if (Clouds.ready(NetKind.DROPBOX) && (cloudSignIn?.first == NetKind.DROPBOX || clouds.none { it.kind == NetKind.DROPBOX })) {
                        // Dropbox's page says "Invalid redirect_uri" until its App Console has Strata's return address.
                        TextButton(onClick = { dropboxSetup = true }) {
                            Text(if (cloudSignIn?.first == NetKind.DROPBOX) "Dropbox shows an error? How to fix it" else "Setting up Dropbox's side")
                        }
                    }

                    // ---- Computers and servers ----
                    SectionTitle("Computers and servers")
                    val servers = data.connections.filter { it.kind.typed }
                    if (servers.isEmpty()) {
                        Text(
                            "Add a computer, NAS or server to browse it like a folder: copy, move, rename and search work the same as on the phone.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary,
                        )
                    }
                    for (config in servers) {
                        ConnectionCard(
                            config = config,
                            onOpen = { onOpenFolder(Net.folderOf(config)) },
                            onEdit = { editing = config },
                            onRemove = { removing = config },
                            onShell = if (config.kind == NetKind.SFTP) ({ app.strata.shell.ShellNav.ssh(config.id) }) else null,
                            onWake = if (config.mac.isEmpty()) null else ({
                                driveScope.launch {
                                    val sent = withContext(Dispatchers.IO) { runCatching { WakeOnLan.send(config.mac) }.getOrDefault(0) }
                                    waking = if (sent > 0) "The wake-up signal for ${config.name} went out. A computer takes a minute or so to start; it has to have Wake on LAN switched on in its settings."
                                    else "Couldn't send the wake-up signal. Connect to the same network as the computer first."
                                }
                            }),
                        )
                    }
                    // Large text puts the second button on a line of its own.
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = { editing = NetConfig(id = UUID.randomUUID().toString(), name = "", kind = NetKind.SMB, host = "") },
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Add server")
                        }
                        OutlinedButton(onClick = { findingComputers = true }) {
                            Icon(Icons.Filled.Computer, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Find on this Wi-Fi")
                        }
                    }

                    // ---- This phone ----
                    SectionTitle("This phone")
                    val shareState by Shares.state.collectAsStateWithLifecycle()
                    PhoneRow(
                        icon = Icons.Filled.Share,
                        title = "Share this phone",
                        detail = if (shareState.any) {
                            "On: " + shareState.on.joinToString(", ") { it.label }
                        } else {
                            "Reach this phone's files from a computer: web, FTP, SFTP, Windows"
                        },
                        highlighted = shareState.any,
                        onClick = { sharing = true },
                    )
                    // Cloud apps (Nextcloud...), USB drives and SD cards share folders through Android's chooser.
                    PhoneRow(
                        icon = Icons.Filled.Usb,
                        title = "USB drives and other apps",
                        detail = "Add a folder that a USB drive, SD card or another app shares with Android",
                        onClick = { pickFolder.launch(null) },
                    )
                    // Cameras, other phones and drives that Strata talks to itself over the cable.
                    PhoneRow(
                        icon = Icons.Filled.Cable,
                        title = "On a cable",
                        detail = "A camera or another phone plugged into this one, or a USB drive Android doesn't show",
                        onClick = { onCable = true },
                    )
                    PhoneRow(
                        icon = Icons.Filled.Bluetooth,
                        title = "Bluetooth",
                        detail = "Browse the files of a paired device that offers them, such as an older phone or a computer",
                        onClick = { onBluetooth = true },
                    )
                    for (config in data.connections.filter { it.kind == NetKind.DOCUMENTS || it.kind.onCable || it.kind == NetKind.BLUETOOTH || it.kind == NetKind.LOCKED }) {
                        ConnectionCard(
                            config = config,
                            onOpen = { onOpenFolder(Net.folderOf(config)) },
                            onEdit = { editing = config },
                            onRemove = { removing = config },
                        )
                    }
                    OfflineList()

                    // ---- Options ----
                    if (data.connections.isNotEmpty()) {
                        SectionTitle("Options")
                        val context = androidx.compose.ui.platform.LocalContext.current
                        Toggle(
                            "Show previews",
                            "Small pictures of photos, videos and PDFs in cloud and network folders. They use some data; once fetched they are kept on the phone.",
                            app.strata.settings.AppSettings.cloudPreviews,
                        ) { app.strata.settings.AppSettings.setCloudPreviews(context, it) }
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }

    sharedDrives?.let { account ->
        SharedDrivesDialog(
            account = account,
            onDismiss = { sharedDrives = null },
            onPick = { id, title ->
                sharedDrives = null
                val config = data.connections.firstOrNull { it.kind == NetKind.GDRIVE && it.user == account.user && it.share == id } ?: run {
                    val taken = data.connections.map { it.name }.toSet()
                    val base = title.replace('/', ' ').trim().ifEmpty { "Shared drive" }
                    var name = base
                    var n = 2
                    while (name in taken) name = "$base (${n++})"
                    account.copy(id = UUID.randomUUID().toString(), name = name, share = id).also { store.save(it) }
                }
                onOpenFolder(Net.folderOf(config))
            },
        )
    }

    waking?.let { text ->
        MovingDialog(
            onDismissRequest = { waking = null },
            title = { Text("Wake up") },
            text = { Text(text) },
            confirmButton = { TextButton(onClick = { waking = null }) { Text("OK") } },
        )
    }

    if (megaSignIn) {
        MegaDialog(
            taken = data.connections.map { it.name }.toSet(),
            onDismiss = { megaSignIn = false },
            onSignedIn = { config ->
                megaSignIn = false
                store.save(config)
                onOpenFolder(Net.folderOf(config))
            },
        )
    }

    if (onBluetooth) {
        BluetoothDialog(
            onDismiss = { onBluetooth = false },
            onPick = { found ->
                onBluetooth = false
                val config = data.connections.firstOrNull { it.kind == NetKind.BLUETOOTH && it.host == found.address } ?: run {
                    val taken = data.connections.map { it.name }.toSet()
                    var name = found.name.replace('/', ' ')
                    var n = 2
                    while (name in taken) name = "${found.name.replace('/', ' ')} (${n++})"
                    NetConfig(id = UUID.randomUUID().toString(), name = name, kind = NetKind.BLUETOOTH, host = found.address).also { store.save(it) }
                }
                onOpenFolder(Net.folderOf(config))
            },
        )
    }

    if (onCable) {
        CableDialog(
            onDismiss = { onCable = false },
            onPick = { found ->
                onCable = false
                // One saved entry per device, however often it is plugged in.
                val config = data.connections.firstOrNull { it.kind == found.kind && it.host == found.key }
                    ?: Cable.config(found, data.connections.map { it.name }.toSet()).also { store.save(it) }
                onOpenFolder(Net.folderOf(config))
            },
        )
    }

    if (findingComputers) {
        // The picked shared folder opens in the connection form, to check and save.
        FindComputersDialog(
            onDismiss = { findingComputers = false },
            onPick = { config ->
                findingComputers = false
                // A media server has nothing to type: it is saved and opened straight away.
                if (config.kind == NetKind.DLNA) {
                    store.save(config)
                    onOpenFolder(Net.folderOf(config))
                } else {
                    editing = config
                }
            },
        )
    }

    if (dropboxSetup) {
        val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
        @Composable
        fun Copyable(label: String, value: String) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(label, style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                    Text(value, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace))
                }
                TextButton(onClick = { clipboard.setText(androidx.compose.ui.text.AnnotatedString(value)) }) { Text("Copy") }
            }
        }
        val redirect = "http://localhost:${LoopbackReceiver.PORT}/"
        MovingDialog(
            onDismissRequest = { dropboxSetup = false },
            title = { Text("Setting up Dropbox") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "If Dropbox's page says \"Error connecting app\" or \"Invalid redirect_uri\", its App Console is " +
                            "missing Strata's return address. Do this once, signed in to the Dropbox account that made the app:",
                    )
                    Text("1. Tap Open App Console below (or go to dropbox.com/developers/apps) and open Strata File Manager.")
                    Text("2. On the Settings tab, check that App key is exactly this; if not, you're in another app:")
                    Copyable("App key", Clouds.DROPBOX_KEY)
                    Text("3. Scroll to OAuth 2 → Redirect URIs. Paste this address in the box and tap Add:")
                    Copyable("Redirect URI", redirect)
                    Text(
                        "It must appear in the list under the box afterwards; if it is still sitting in the box, it wasn't saved. " +
                            "It has to match exactly: http (not https), localhost (not 127.0.0.1), the slash at the end, no spaces.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                    Text("4. In the same OAuth 2 part, set Allow public clients (Implicit Grant & PKCE) to Allow.")
                    Text(
                        "5. On the Permissions tab, tick account_info.read, files.metadata.read, files.metadata.write, " +
                            "files.content.read and files.content.write, then tap Submit at the bottom.",
                    )
                    Text("6. Come back and tap Try again. Development status is fine for your own account.")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    dropboxSetup = false
                    addCloud(NetKind.DROPBOX)
                }) { Text("Try again") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        runCatching {
                            context.startActivity(
                                android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://www.dropbox.com/developers/apps"))
                                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    }) { Text("Open App Console") }
                    TextButton(onClick = { dropboxSetup = false }) { Text("Close") }
                }
            },
        )
    }

    if (oneDriveSteps) {
        val installed = remember { OneDriveApp.installed(context) }
        MovingDialog(
            onDismissRequest = { oneDriveSteps = false },
            title = { Text("Add OneDrive") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Strata opens OneDrive through the OneDrive app, which shares your files with Android.")
                    Text(if (installed) "1. The OneDrive app is installed. Open it once and sign in, if you haven't yet." else "1. Install the OneDrive app from the Play Store and sign in to it.")
                    Text("2. Tap Pick OneDrive folder below.")
                    Text("3. In the chooser, open the menu (☰) and pick OneDrive. Open the folder you want, or stay at the top for all of it.")
                    Text("4. Tap Use this folder, then Allow. OneDrive then shows here like any other connection.")
                    Text(
                        "If OneDrive is missing or greyed out in the chooser, this version of the OneDrive app doesn't share whole folders. Then OneDrive needs Strata's own OneDrive sign-in, which isn't set up yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                    Text(
                        "Files are fetched by the OneDrive app as you open them, so the first look at a big folder can be slow.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                }
            },
            confirmButton = {
                if (installed) {
                    TextButton(onClick = {
                        oneDriveSteps = false
                        pickFolder.launch(null)
                    }) { Text("Pick OneDrive folder") }
                } else {
                    TextButton(onClick = { OneDriveApp.openStore(context) }) { Text("Get the OneDrive app") }
                }
            },
            dismissButton = { TextButton(onClick = { oneDriveSteps = false }) { Text("Close") } },
        )
    }

    pickProblem?.let { text ->
        MovingDialog(
            onDismissRequest = { pickProblem = null },
            title = { Text("Couldn't add it") },
            text = { Text(text) },
            confirmButton = { TextButton(onClick = { pickProblem = null }) { Text("OK") } },
        )
    }

    removing?.let { config ->
        MovingDialog(
            onDismissRequest = { removing = null },
            title = { Text("Remove ${config.name}?") },
            text = { Text(if (config.kind == NetKind.LOCKED) "Strata forgets the password and locks the folder. The encrypted files stay where they are." else "Strata forgets this connection and its password. Nothing on the server is deleted.") },
            confirmButton = {
                TextButton(onClick = {
                    store.remove(config.id)
                    Net.mounts.forget(config.id)
                    Clouds.forget(config.id)
                    // Not the screen's own scope: this should finish even if the screen is left.
                    if (config.kind == NetKind.MEGA) kotlin.concurrent.thread { Mega.signOut(config.password) }
                    SharedFolderFileSystem.disconnect(context, config)
                    if (config.kind == NetKind.LOCKED) Unlocked.sweep(context)
                    removing = null
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel") } },
        )
    }
}

/** The OneDrive app, through which Strata reaches OneDrive. */
private object OneDriveApp {
    const val PACKAGE = "com.microsoft.skydrive"

    fun installed(context: android.content.Context): Boolean =
        runCatching { context.packageManager.getPackageInfo(PACKAGE, 0) }.isSuccess

    fun openStore(context: android.content.Context) {
        val market = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=$PACKAGE"))
        val web = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://play.google.com/store/apps/details?id=$PACKAGE"))
        runCatching { context.startActivity(market) }.onFailure { runCatching { context.startActivity(web) } }
    }
}

private fun iconFor(kind: NetKind): ImageVector = when (kind) {
    NetKind.FTP -> Icons.Filled.Dns
    NetKind.SFTP -> Icons.Filled.VpnKey
    NetKind.SMB -> Icons.Filled.Computer
    NetKind.WEBDAV -> Icons.Filled.Cloud
    NetKind.S3 -> Icons.Filled.Storage
    NetKind.DLNA -> Icons.Filled.Tv
    NetKind.NFS -> Icons.Filled.Dns
    NetKind.MTP -> Icons.Filled.Usb
    NetKind.USBDRIVE -> Icons.Filled.Usb
    NetKind.BLUETOOTH -> Icons.Filled.Bluetooth
    NetKind.DOCUMENTS -> Icons.Filled.FolderShared
    NetKind.GDRIVE -> Icons.Filled.AddToDrive
    NetKind.DROPBOX -> Icons.Filled.CloudQueue
    NetKind.ONEDRIVE -> Icons.Filled.CloudCircle
    NetKind.MEGA, NetKind.LOCKED -> Icons.Filled.Lock
}

@Composable
private fun ConnectionCard(config: NetConfig, onOpen: () -> Unit, onEdit: () -> Unit, onRemove: () -> Unit, onWake: (() -> Unit)? = null, onShell: (() -> Unit)? = null) {
    val colors = LocalSkin.current.colors
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().skinCard().clickable(onClick = onOpen).padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(iconFor(config.kind), contentDescription = config.kind.label, tint = colors.accent, modifier = Modifier.size(28.dp))
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(config.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                config.address,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = { menu = true }) {
            PackIcon(IconRole.MORE, Icons.Filled.MoreVert, contentDescription = "More for ${config.name}")
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                // A folder from another app has nothing to type; it is picked again instead.
                onShell?.let { DropdownMenuItem(text = { Text("Command line") }, onClick = { menu = false; it() }) }
                onWake?.let { DropdownMenuItem(text = { Text("Wake up") }, onClick = { menu = false; it() }) }
                if (config.kind.typed) DropdownMenuItem(text = { Text("Edit") }, onClick = { menu = false; onEdit() })
                DropdownMenuItem(text = { Text("Remove") }, onClick = { menu = false; onRemove() })
            }
        }
    }
}

private class TestResult(val ok: Boolean, val text: String)

@Composable
private fun ConnectionForm(initial: NetConfig, modifier: Modifier, onCancel: () -> Unit, onSave: (NetConfig) -> Unit) {
    val colors = LocalSkin.current.colors
    val scope = rememberCoroutineScope()
    var draft by remember(initial.id) { mutableStateOf(initial) }
    var port by remember(initial.id) { mutableStateOf(if (initial.port > 0) initial.port.toString() else "") }
    var problem by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<TestResult?>(null) }
    // The step-by-step check: null until it has been asked for.
    var steps by remember { mutableStateOf<List<app.strata.net.ConnectionCheck.Step>?>(null) }
    var webDavHint by remember { mutableStateOf<String?>(null) }

    fun candidate(): NetConfig = draft.copy(
        name = draft.name.trim(),
        host = draft.host.trim(),
        port = port.trim().toIntOrNull() ?: if (port.isBlank()) 0 else -1,
        user = draft.user.trim(),
        share = draft.share.trim(),
        domain = draft.domain.trim(),
        path = draft.path.trim(),
        mac = WakeOnLan.tidy(draft.mac) ?: draft.mac.trim(),
    )

    Column(
        // Lifted above the keyboard, so Test and Save can be scrolled to while typing.
        modifier.imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (kind in NetKind.entries.filter { it.typed }) {
                ChoiceChip(
                    selected = draft.kind == kind,
                    onClick = {
                        draft = if (kind == NetKind.S3 && draft.kind != NetKind.S3) draft.copy(kind = kind, secure = true) else draft.copy(kind = kind)
                        result = null
                    },
                    label = { Text(kind.label) },
                )
            }
        }
        if (draft.kind == NetKind.WEBDAV) {
            // Cloud services that speak WebDAV, filled in with their usual address. Sign in with that service's
            // e-mail and password, or an app password where it offers one.
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (preset in WEBDAV_PRESETS) {
                    AssistChip(
                        onClick = {
                            draft = draft.copy(
                                name = draft.name.ifBlank { preset.name },
                                host = preset.host.ifEmpty { draft.host },
                                path = preset.path,
                                secure = true,
                            )
                            port = ""
                            result = null
                            webDavHint = preset.hint
                        },
                        label = { Text(preset.name) },
                    )
                }
            }
            webDavHint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary) }
        }
        var s3Hint by remember { mutableStateOf<String?>(null) }
        if (draft.kind == NetKind.S3) {
            // Services that speak S3, with their usual endpoint and region filled in.
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (preset in S3_PRESETS) {
                    AssistChip(
                        onClick = {
                            draft = draft.copy(
                                name = draft.name.ifBlank { preset.name },
                                host = preset.host,
                                domain = preset.region,
                                virtualHost = preset.virtualHost,
                                secure = preset.secure,
                            )
                            port = ""
                            s3Hint = preset.hint
                            result = null
                        },
                        label = { Text(preset.name) },
                    )
                }
            }
            s3Hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary) }
        }
        Field("Name", draft.name, placeholder = if (draft.kind == NetKind.S3) "Backups" else "Home NAS") { draft = draft.copy(name = it) }
        Field(
            if (draft.kind == NetKind.S3) "Endpoint" else "Server address", draft.host,
            placeholder = when (draft.kind) {
                NetKind.WEBDAV -> "cloud.example.org"
                NetKind.S3 -> "s3.eu-central-1.amazonaws.com"
                else -> "192.168.1.10"
            },
            keyboard = KeyboardType.Uri,
        ) { draft = draft.copy(host = it) }
        if (draft.kind == NetKind.S3) {
            Field("Region", draft.domain, placeholder = "us-east-1") { text ->
                // An AWS endpoint follows its region, so the two can't disagree.
                val aws = Regex("^s3[.-]([a-z0-9-]+)\\.amazonaws\\.com$")
                draft = draft.copy(
                    domain = text.trim(),
                    host = if (aws.matches(draft.host.trim()) && text.isNotBlank()) "s3.${text.trim()}.amazonaws.com" else draft.host,
                )
            }
            Field("Bucket (optional)", draft.share, placeholder = "Leave empty to see every bucket") { draft = draft.copy(share = it.trim()) }
        }
        Field(
            "Port", port,
            placeholder = if (draft.kind == NetKind.NFS) "Found by asking the server" else "${if (draft.secure) draft.kind.securePort else draft.kind.defaultPort} (usual)",
            keyboard = KeyboardType.Number,
        ) { text -> port = text.filter { it.isDigit() }.take(5) }

        if (draft.kind == NetKind.SMB) {
            Field("Shared folder", draft.share, placeholder = "Media") { draft = draft.copy(share = it) }
        }
        if (draft.kind == NetKind.NFS) {
            Field("Shared folder's path on the server", draft.share, placeholder = "/volume1/files") { draft = draft.copy(share = it) }
            Text(
                "NFS has no password: the server decides by the phone's address. On the server, allow this phone's address " +
                    "for the folder and switch on non-privileged (\"insecure\") ports, which every phone app needs.",
                style = MaterialTheme.typography.bodySmall, color = colors.textSecondary,
            )
        }
        Field(
            when (draft.kind) {
                NetKind.S3 -> "Access key ID"
                NetKind.NFS -> "User number (optional)"
                else -> "User name"
            },
            draft.user,
            placeholder = when (draft.kind) {
                NetKind.FTP -> "Leave empty for anonymous"
                NetKind.SMB -> "Leave empty for guest"
                NetKind.NFS -> "1000, or 1000:100 with a group"
                else -> ""
            },
        ) { draft = draft.copy(user = it) }
        if (draft.kind != NetKind.NFS) Field(
            when {
                draft.kind == NetKind.S3 -> "Secret access key"
                draft.kind == NetKind.SFTP && draft.privateKey.isNotBlank() -> "Passphrase of the key (if it has one)"
                else -> "Password"
            },
            draft.password,
            secret = true,
        ) { draft = draft.copy(password = it) }
        if (draft.kind == NetKind.SMB) {
            Field("Domain (rarely needed)", draft.domain) { draft = draft.copy(domain = it) }
        }
        Field(
            "Start folder (optional)", draft.path,
            placeholder = when (draft.kind) {
                NetKind.WEBDAV -> "/remote.php/dav/files/me"
                NetKind.SMB -> "Films/Family"
                NetKind.S3 -> "photos/2024"
                else -> "/home/me"
            },
        ) { draft = draft.copy(path = it) }

        if (draft.kind == NetKind.S3) {
            Toggle("Use https", "Leave on, except for a MinIO server at home without a certificate.", draft.secure) { draft = draft.copy(secure = it) }
            Toggle(
                "Bucket in the address",
                "bucket.endpoint rather than endpoint/bucket. AWS prefers it; MinIO and most others want it off.",
                draft.virtualHost,
            ) { draft = draft.copy(virtualHost = it) }
        }
        if (draft.kind == NetKind.FTP || draft.kind == NetKind.WEBDAV) {
            Toggle(
                if (draft.kind == NetKind.FTP) "Encrypt with TLS (FTPS)" else "Use https",
                if (draft.kind == NetKind.FTP) "Only if the server supports it." else "Needed for servers on the internet.",
                draft.secure,
            ) { draft = draft.copy(secure = it) }
            if (draft.secure) {
                Toggle(
                    "Trust the server's own certificate",
                    "For home servers with a self-made certificate. The first one seen is remembered; a different one later is refused.",
                    draft.trustAll,
                ) { draft = draft.copy(trustAll = it) }
                if (draft.trustAll && draft.hostKey.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Certificate remembered", style = MaterialTheme.typography.bodyMedium)
                            Text(draft.hostKey, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                        }
                        TextButton(onClick = { draft = draft.copy(hostKey = "") }) { Text("Forget server certificate") }
                    }
                }
            }
        }
        // What MiXplorer offers per connection, folded away until wanted.
        var more by remember { mutableStateOf(draft.readOnly || !draft.showOnHome || draft.implicitTls || draft.activeMode || draft.encoding.isNotEmpty() || draft.timeoutSeconds > 0 || draft.mac.isNotEmpty()) }
        TextButton(onClick = { more = !more }) { Text(if (more) "Fewer settings" else "More settings") }
        if (more) {
            Toggle("Read only", "Nothing can be changed here through Strata: no new files, renames or deletes.", draft.readOnly) {
                draft = draft.copy(readOnly = it)
            }
            Toggle("Show on Home", "As a card with how full it is, where the service says.", draft.showOnHome) {
                draft = draft.copy(showOnHome = it)
            }
            if (draft.kind != NetKind.S3) {
                Field("Network card's address, to wake it (optional)", draft.mac, placeholder = "3C:7C:3F:12:34:56") { draft = draft.copy(mac = it) }
                if (draft.mac.isNotEmpty()) Text(
                    "Also called its MAC address. The computer needs Wake on LAN switched on; then its card on this screen has Wake up in the menu.",
                    style = MaterialTheme.typography.bodySmall, color = colors.textSecondary,
                )
            }
            if (draft.kind == NetKind.FTP) {
                if (draft.secure) {
                    Toggle("Implicit TLS", "Encrypted from the start, usually on port 990. Most servers use the usual kind.", draft.implicitTls) {
                        draft = draft.copy(implicitTls = it)
                    }
                }
                Toggle("Active mode", "The server connects back to the phone. Only for old servers; passive mode works almost everywhere.", draft.activeMode) {
                    draft = draft.copy(activeMode = it)
                }
                Field("File name encoding", draft.encoding, placeholder = "UTF-8 (usual). Old servers: windows-1251, GBK, Shift_JIS…") {
                    draft = draft.copy(encoding = it.trim())
                }
            }
            Field(
                "Wait for the server (seconds)", if (draft.timeoutSeconds > 0) draft.timeoutSeconds.toString() else "",
                placeholder = "Strata's usual wait", keyboard = KeyboardType.Number,
            ) { text -> draft = draft.copy(timeoutSeconds = text.filter { it.isDigit() }.take(3).toIntOrNull() ?: 0) }
        }
        if (draft.kind == NetKind.SFTP) {
            OutlinedTextField(
                value = draft.privateKey,
                onValueChange = { draft = draft.copy(privateKey = it) },
                label = { Text("Private key (optional)") },
                placeholder = { Text("Paste the text of your key file to sign in with a key instead of a password") },
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                minLines = 3,
                maxLines = 6,
                modifier = Modifier.fillMaxWidth(),
            )
            if (draft.hostKey.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Server key remembered", style = MaterialTheme.typography.bodyMedium)
                        Text(draft.hostKey, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                    }
                    TextButton(onClick = { draft = draft.copy(hostKey = "") }) { Text("Forget server key") }
                }
            } else {
                Text(
                    "The server's key is remembered the first time you connect and checked every time after.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
            }
        }

        if (testing) {
            LinearProgressIndicator(Modifier.fillMaxWidth(), color = colors.progress, trackColor = colors.progressTrack)
        }
        result?.let {
            Text(it.text, style = MaterialTheme.typography.bodyMedium, color = if (it.ok) colors.accent else colors.error)
        }
        problem?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.error) }

        // Each step of connecting on a line of its own, so a failure says where it is.
        steps?.let { list ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                list.forEachIndexed { i, step ->
                    val state = step.state
                    Row(verticalAlignment = Alignment.Top) {
                        androidx.compose.foundation.layout.Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                            when (state) {
                                app.strata.net.ConnectionCheck.State.RUNNING -> androidx.compose.material3.CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                app.strata.net.ConnectionCheck.State.OK -> Icon(Icons.Filled.CheckCircle, contentDescription = "Passed", tint = colors.accent, modifier = Modifier.size(20.dp))
                                app.strata.net.ConnectionCheck.State.FAILED -> Icon(Icons.Filled.Cancel, contentDescription = "Failed", tint = colors.error, modifier = Modifier.size(20.dp))
                                app.strata.net.ConnectionCheck.State.SKIPPED -> Icon(Icons.Filled.RemoveCircleOutline, contentDescription = "Not needed, or not reached", tint = colors.textSecondary, modifier = Modifier.size(20.dp))
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text("${i + 1}. ${step.title}", style = MaterialTheme.typography.bodyMedium, color = colors.text)
                            if (step.detail.isNotEmpty()) {
                                Text(step.detail, style = MaterialTheme.typography.bodySmall, color = if (state == app.strata.net.ConnectionCheck.State.FAILED) colors.error else colors.textSecondary)
                            }
                            if (step.advice.isNotEmpty()) Text(step.advice, style = MaterialTheme.typography.bodySmall, color = colors.text)
                        }
                    }
                }
            }
        }
        TextButton(
            enabled = !testing,
            onClick = {
                val config = candidate()
                problem = config.copy(name = config.name.ifEmpty { "Test" }).problem()
                if (problem != null) return@TextButton
                testing = true
                result = null
                scope.launch {
                    var key = config.hostKey
                    try {
                        app.strata.net.ConnectionCheck.run(config, { c -> Remotes.open(c) { _, seen -> key = seen } }).collect { steps = it }
                        if (key != config.hostKey) draft = draft.copy(hostKey = key)
                    } catch (e: Exception) {
                        result = TestResult(false, e.message ?: "The check could not run")
                    }
                    testing = false
                }
            },
        ) { Text("Check each step") }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilledTonalButton(
                enabled = !testing,
                onClick = {
                    val config = candidate()
                    problem = config.copy(name = config.name.ifEmpty { "Test" }).problem()
                    if (problem != null) return@FilledTonalButton
                    testing = true
                    result = null
                    steps = null
                    scope.launch {
                        var key = config.hostKey
                        val fs = Remotes.open(config) { _, seen -> key = seen }
                        result = try {
                            val count = fs.list("/").size
                            if (key != config.hostKey) draft = draft.copy(hostKey = key)
                            TestResult(true, "Connected. The folder has ${if (count == 1) "1 item" else "$count items"}.")
                        } catch (e: Exception) {
                            TestResult(false, e.message ?: "Couldn't connect")
                        } finally {
                            withContext(Dispatchers.IO) { runCatching { fs.close() } }
                        }
                        testing = false
                    }
                },
            ) { Text("Test") }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onCancel) { Text("Cancel") }
            Button(
                onClick = {
                    val config = candidate()
                    problem = config.problem()
                    if (problem == null) onSave(config)
                },
            ) { Text("Save") }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
internal fun Field(
    label: String,
    value: String,
    placeholder: String = "",
    keyboard: KeyboardType = KeyboardType.Text,
    secret: Boolean = false,
    enabled: Boolean = true,
    onChange: (String) -> Unit,
) {
    var shown by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        enabled = enabled,
        label = { Text(label) },
        placeholder = if (placeholder.isEmpty()) null else ({ Text(placeholder) }),
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (secret) KeyboardType.Password else keyboard),
        visualTransformation = if (secret && !shown) PasswordVisualTransformation() else VisualTransformation.None,
        trailingIcon = if (!secret) null else ({
            IconButton(onClick = { shown = !shown }) {
                Icon(
                    if (shown) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                    contentDescription = if (shown) "Hide the password" else "Show the password",
                )
            }
        }),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun Toggle(title: String, detail: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.turns(checked, enabled, onChange = onChange), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (detail.isNotEmpty()) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = LocalSkin.current.colors.textSecondary)
            }
        }
        FeelSwitch(checked = checked, onCheckedChange = null, enabled = enabled, modifier = Modifier.padding(start = 12.dp))
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = LocalSkin.current.colors.textSecondary,
        modifier = Modifier.padding(top = 10.dp).semantics { heading() },
    )
}

/** One cloud account, or the way to add one. Hold an account to remove it. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun CloudTile(
    icon: ImageVector,
    title: String,
    detail: String,
    modifier: Modifier = Modifier,
    adding: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
    onRemove: (() -> Unit)? = null,
    more: Pair<String, () -> Unit>? = null,
) {
    val colors = LocalSkin.current.colors
    var menu by remember { mutableStateOf(false) }
    Column(
        modifier
            .skinCard()
            .combinedClickable(
                enabled = enabled,
                onClickLabel = if (adding) "Add $title" else "Open $title",
                onLongClickLabel = if (onRemove != null) "More for $title" else null,
                onLongClick = if (onRemove != null) ({ menu = true }) else null,
                onClick = onClick,
            )
            .padding(horizontal = 8.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, contentDescription = null, tint = if (adding) colors.textSecondary else colors.accent, modifier = Modifier.size(30.dp))
        Text(title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            detail,
            style = MaterialTheme.typography.bodySmall,
            color = if (adding) colors.accent else colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (onRemove != null) {
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Open") }, onClick = { menu = false; onClick() })
                more?.let { (label, run) -> DropdownMenuItem(text = { Text(label) }, onClick = { menu = false; run() }) }
                DropdownMenuItem(text = { Text("Remove") }, onClick = { menu = false; onRemove() })
            }
        }
    }
}

/** The shared (team) drives of a Google account, and what others shared with it; each opens as a place of its own. */
@Composable
private fun SharedDrivesDialog(account: NetConfig, onDismiss: () -> Unit, onPick: (id: String, title: String) -> Unit) {
    val context = LocalContext.current
    val colors = LocalSkin.current.colors
    var found by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(account.id) {
        val app = context.applicationContext
        val fs = DriveFileSystem(account, token = { GoogleDrive.token(app) }, onRejected = { GoogleDrive.rejected(app, it) })
        try {
            found = fs.sharedDrives()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            problem = e.message ?: "Couldn't reach Google Drive"
        } finally {
            fs.close()
        }
    }
    MovingDialog(
        onDismissRequest = onDismiss,
        title = { Text("Shared on Google Drive") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                @Composable
                fun row(title: String, detail: String, id: String) {
                    Column(Modifier.fillMaxWidth().clickable { onPick(id, title) }.padding(vertical = 10.dp)) {
                        Text(title, style = MaterialTheme.typography.bodyLarge)
                        Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                    }
                }
                row("Shared with me", "Files and folders other people shared with you", DriveFileSystem.WITH_ME)
                val drives = found
                when {
                    problem != null -> Text(problem!!, color = colors.error, style = MaterialTheme.typography.bodyMedium)
                    drives == null -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 12.dp))
                    drives.isEmpty() -> Text("This account is in no shared drives. Work and school accounts have them.", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                    else -> for ((id, name) in drives) row(name, "Shared drive", id)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

/** A row that leads somewhere, in the "This phone" group. */
@Composable
private fun PhoneRow(icon: ImageVector, title: String, detail: String, highlighted: Boolean = false, onClick: () -> Unit) {
    val colors = LocalSkin.current.colors
    Row(
        Modifier.fillMaxWidth().skinCard().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = colors.accent, modifier = Modifier.size(28.dp))
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = if (highlighted) colors.accent else colors.textSecondary)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = colors.textSecondary)
    }
}

private fun about(kind: ShareKind): String = when (kind) {
    ShareKind.WEB -> "Open the address in any browser to download and upload, or add it as a WebDAV drive."
    ShareKind.FTP -> "For file managers and FTP programs. Encrypted only if the program asks for it."
    ShareKind.SFTP -> "Encrypted from start to finish, and always asks for the user name and password. The safest choice."
    ShareKind.SMB -> "Windows, Mac and Linux computers can open this phone in their own file manager, like a shared folder. Always asks for the user name and password. Signed, but not encrypted."
    ShareKind.FTPS -> "FTP that only speaks encrypted. Programs ask once whether to trust this phone's certificate."
    ShareKind.DLNA -> "Smart TVs, consoles and players on this Wi-Fi can play the shared folder's videos, music and photos (DLNA). TVs can't type a password, so this one never asks for the login."
}

/** The servers that share this phone, with what other devices need to type to reach them. */
@Composable
private fun SharePage(setup: ShareSetup, onChange: (ShareSetup) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val colors = LocalSkin.current.colors
    val state by Shares.state.collectAsStateWithLifecycle()
    val locked = state.any || state.busy
    // The address whose QR code is showing.
    var qr by remember { mutableStateOf<ShareKind?>(ShareKind.WEB) }

    LaunchedEffect(Unit) { if (state.any) Shares.refreshAddresses() }

    Column(
        modifier.imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            "Lets a computer or another phone on the same Wi-Fi reach this phone's files. Sharing stays on, with a notification, until you turn it off.",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary,
        )

        if (setup.user.isEmpty()) {
            // Said before the switches, because this is how sharing starts out.
            val what = if (setup.folder.isEmpty() || setup.more.any { it.trimEnd('/') == android.os.Environment.getExternalStorageDirectory().absolutePath }) "all of this phone's storage" else if (setup.more.isEmpty()) "the shared folder" else "the shared folders"
            Text(
                if (setup.readOnly) {
                    "No user name is set: with web sharing or FTP on, anyone on this Wi-Fi can open and download $what. Set a user name and password below to ask for a login."
                } else {
                    "No user name is set: with web sharing or FTP on, anyone on this Wi-Fi can open, change and delete $what. Set a user name and password below to ask for a login."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = colors.error,
            )
        }

        Column(Modifier.fillMaxWidth().skinCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Servers", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            for (kind in ShareKind.entries) {
                Toggle(kind.label, about(kind), kind in state.on, enabled = !state.busy) { Shares.set(context, kind, it) }
                if (kind == ShareKind.DLNA && kind in state.on) {
                    Text("On the TV, open its media player or sources list and look for \"${Shares.mediaName(context)}\".", style = MaterialTheme.typography.bodyMedium, color = colors.accent)
                }
                state.address(kind)?.let { address ->
                    Address(address, showingQr = qr == kind, onQr = { qr = if (qr == kind) null else kind })
                    if (qr == kind) {
                        // Point another phone's camera at it to open or add the address without typing.
                        QrCode(address, Modifier.align(Alignment.CenterHorizontally).padding(vertical = 4.dp).size(184.dp))
                    }
                    if (kind == ShareKind.SMB) state.windows(setup.user)?.let { WindowsHelp(it, state.smbUsual) }
                    val print = when (kind) {
                        ShareKind.SFTP -> state.sshPrint?.let { "This phone's key, to compare when the program asks: $it" }
                        ShareKind.WEB -> state.tlsPrint?.takeIf { state.webSecure }?.let { "The browser will warn that it doesn't know this phone's certificate; choose to go on. To be sure it is this phone, compare the certificate's SHA-256: $it" }
                        ShareKind.FTPS -> state.tlsPrint?.let { "This phone's certificate (SHA-256), to compare when the program asks: $it" }
                        else -> null
                    }
                    print?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary) }
                }
            }
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = colors.progress, trackColor = colors.progressTrack)
            if (state.any && state.addresses.isEmpty()) {
                Text("This phone isn't on Wi-Fi, so nothing can reach it yet.", style = MaterialTheme.typography.bodyMedium, color = colors.error)
            }
            state.error?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.error) }
        }

        if (locked) {
            Text("Turn sharing off to change what follows.", style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
        }

        Column(Modifier.fillMaxWidth().skinCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Who may connect", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Field("User name", setup.user, placeholder = "Leave empty to let anyone on the Wi-Fi in", enabled = !locked) {
                onChange(setup.copy(user = it.trim()))
            }
            if (setup.user.isNotEmpty()) {
                Field("Password", setup.password, secret = true, enabled = !locked) { onChange(setup.copy(password = it)) }
            }
            Toggle("Read-only", "Others can look and download, not change anything.", setup.readOnly, enabled = !locked) {
                onChange(setup.copy(readOnly = it))
            }
            Toggle("Encrypt web sharing", "Others on the Wi-Fi can't read along (https). Browsers show a warning the first time, and Windows won't add it as a drive.", setup.webSecure, enabled = !locked) {
                onChange(setup.copy(webSecure = it))
            }
            Toggle(
                "Ask before each new device",
                "The first time a device connects, the phone asks whether to let it in.",
                setup.askFirst,
                enabled = !locked,
            ) { onChange(setup.copy(askFirst = it)) }
        }

        Column(Modifier.fillMaxWidth().skinCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("What is shared", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            SharedFolders(setup, enabled = !locked, onChange)
        }

        Column(Modifier.fillMaxWidth().skinCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("More", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Toggle(
                "Turn off by itself",
                "Stops sharing when nothing has connected for 30 minutes.",
                setup.autoOff,
                enabled = !locked,
            ) { onChange(setup.copy(autoOff = it)) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Quick Settings tile", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        if (app.strata.widget.ShareTile.canOffer) "One tap in the pull-down panel shares or stops." else "Pull the panel down twice, tap edit, and drag in \"Share this phone\".",
                        style = MaterialTheme.typography.bodySmall, color = colors.textSecondary,
                    )
                }
                if (android.os.Build.VERSION.SDK_INT >= 33) TextButton(onClick = { app.strata.widget.ShareTile.offer(context) }) { Text("Add") }
            }
            Text("Start when the phone starts", style = MaterialTheme.typography.bodyLarge)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (kind in ShareKind.entries) {
                    FilterChip(
                        selected = kind.key in setup.onBoot,
                        onClick = { onChange(setup.copy(onBoot = if (kind.key in setup.onBoot) setup.onBoot - kind.key else setup.onBoot + kind.key)) },
                        label = { Text(kind.label) },
                    )
                }
            }
            val access by app.strata.elevated.Elevated.state.collectAsStateWithLifecycle()
            if (access.rootAvailable == true || setup.smbUsual) {
                Toggle(
                    "Windows' usual port",
                    "Uses root to answer on port 445 too, so any version of Windows opens the phone without being told a port.",
                    setup.smbUsual,
                    enabled = !locked,
                ) { onChange(setup.copy(smbUsual = it)) }
            }
            Text("Ports", style = MaterialTheme.typography.bodyLarge)
            for (pair in ShareKind.entries.chunked(2)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (kind in pair) {
                        PortField(
                            label = when (kind) {
                                ShareKind.WEB -> "Web"
                                ShareKind.FTP -> "FTP"
                                ShareKind.SFTP -> "SFTP"
                                ShareKind.FTPS -> "Encrypted FTP"
                                ShareKind.SMB -> "Windows"
                                ShareKind.DLNA -> "TV"
                            },
                            value = kind.port(setup),
                            enabled = !locked,
                            modifier = Modifier.weight(1f),
                        ) { port ->
                            onChange(
                                when (kind) {
                                    ShareKind.WEB -> setup.copy(httpPort = port)
                                    ShareKind.FTP -> setup.copy(ftpPort = port)
                                    ShareKind.SFTP -> setup.copy(sftpPort = port)
                                    ShareKind.FTPS -> setup.copy(ftpsPort = port)
                                    ShareKind.SMB -> setup.copy(smbPort = port)
                                    ShareKind.DLNA -> setup.copy(dlnaPort = port)
                                },
                            )
                        }
                    }
                }
            }
            setup.problem()?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.error) }
            Text(
                "For a one-tap switch, add the \"Share this phone\" widget to your home screen.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

/** The folders to share: the first may stay empty for the whole storage, and any number can stand beside it. */
@Composable
private fun SharedFolders(setup: ShareSetup, enabled: Boolean, onChange: (ShareSetup) -> Unit) {
    val colors = LocalSkin.current.colors
    val storage = android.os.Environment.getExternalStorageDirectory().absolutePath
    val all = listOf(setup.folder) + setup.more
    var picking by remember { mutableStateOf<Int?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }

    fun put(list: List<String>) { problem = null; onChange(setup.copy(folder = list.firstOrNull().orEmpty(), more = list.drop(1))) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val at = picking
        picking = null
        if (uri == null || at == null) return@rememberLauncherForActivityResult
        val path = app.strata.ops.pathOfPicked(uri)
        when {
            path == null -> problem = "Only folders on this phone or its card can be shared"
            all.filterIndexed { i, _ -> i != at }.any { it.ifEmpty { storage } == path } -> problem = "That folder is shared already"
            at < all.size -> put(all.toMutableList().also { it[at] = path })
            else -> put(all + path)
        }
    }

    all.forEachIndexed { i, folder ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable(enabled = enabled) { picking = i; runCatching { pick.launch(null) } }.padding(vertical = 6.dp)) {
                Text(if (folder.isEmpty() || folder == storage) "Internal storage" else app.strata.vfs.Paths.name(folder), style = MaterialTheme.typography.bodyLarge)
                Text(folder.ifEmpty { storage }, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
            }
            if (all.size > 1 || folder.isNotEmpty()) {
                IconButton(enabled = enabled, onClick = { put(all.filterIndexed { n, _ -> n != i }) }) {
                    Icon(Icons.Filled.Close, contentDescription = "Stop sharing ${if (folder.isEmpty()) "internal storage" else app.strata.vfs.Paths.name(folder)}")
                }
            }
        }
    }
    problem?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.error) }
    TextButton(enabled = enabled && all.size < 20, onClick = { picking = all.size; runCatching { pick.launch(null) } }) { Text("Add a folder") }
    Text(
        if (all.size > 1) "Others see these side by side, each under its own name." else "Tap the folder to share a different one, or add more to show side by side.",
        style = MaterialTheme.typography.bodySmall, color = colors.textSecondary,
    )
}

/** What to type on a Windows computer, with a Copy button. */
@Composable
private fun WindowsHelp(text: String, usual: Boolean) {
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val colors = LocalSkin.current.colors
    Text(
        if (usual) "On Windows, type this in File Explorer's address bar:" else "On Windows 11 (24H2 or later), paste this into Terminal; the phone then shows as a drive. Older versions can't name a port.",
        style = MaterialTheme.typography.bodySmall, color = colors.textSecondary,
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        SelectionContainer(Modifier.weight(1f)) { Text(text, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, color = colors.accent) }
        IconButton(onClick = { clipboard.setText(androidx.compose.ui.text.AnnotatedString(text)) }) { Icon(Icons.Filled.ContentCopy, contentDescription = "Copy for Windows") }
    }
}

@Composable
private fun PortField(label: String, value: Int, enabled: Boolean, modifier: Modifier, onChange: (Int) -> Unit) {
    var text by remember { mutableStateOf(value.toString()) }
    OutlinedTextField(
        value = text,
        onValueChange = { typed ->
            text = typed.filter { it.isDigit() }.take(5)
            text.toIntOrNull()?.let(onChange)
        },
        enabled = enabled,
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier,
    )
}

/** An address to type on the other device, with Copy and its QR code a tap away. */
@Composable
private fun Address(text: String, showingQr: Boolean, onQr: () -> Unit) {
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val colors = LocalSkin.current.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        SelectionContainer(Modifier.weight(1f)) {
            Text(text, style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace, color = colors.accent)
        }
        IconButton(onClick = { clipboard.setText(androidx.compose.ui.text.AnnotatedString(text)) }) {
            Icon(Icons.Filled.ContentCopy, contentDescription = "Copy $text")
        }
        IconButton(onClick = onQr) {
            Icon(Icons.Filled.QrCode2, contentDescription = if (showingQr) "Hide the QR code" else "Show the QR code", tint = if (showingQr) colors.accent else colors.text)
        }
    }
}

/** Asks, over whatever screen is open, whether a device that just connected may come in. */
@Composable
fun ShareAskDialog() {
    val state by Shares.state.collectAsStateWithLifecycle()
    val address = state.waiting.firstOrNull() ?: return
    androidx.compose.material3.AlertDialog(
        onDismissRequest = {},
        title = { Text("Let this device in?") },
        text = { Text("$address is trying to reach this phone's files. Allow it only if it is a device you are setting up now.") },
        confirmButton = { TextButton(onClick = { Shares.answer(address, allow = true) }) { Text("Allow") } },
        dismissButton = { TextButton(onClick = { Shares.answer(address, allow = false) }) { Text("Refuse") } },
    )
}

/** A cloud service reached over WebDAV: its address and the folder its files start in. An empty host is typed by hand. */
private class S3Preset(val name: String, val host: String, val region: String, val virtualHost: Boolean = false, val secure: Boolean = true, val hint: String? = null)

private val S3_PRESETS = listOf(
    S3Preset("Amazon S3", "s3.us-east-1.amazonaws.com", "us-east-1", virtualHost = true, hint = "Change the region to your bucket's; the endpoint follows it."),
    S3Preset("Backblaze B2", "s3.us-west-004.backblazeb2.com", "us-west-004", hint = "Copy the endpoint from the bucket's page in Backblaze; the region is its middle part. Use an application key."),
    S3Preset("Cloudflare R2", "", "auto", hint = "Endpoint: <account id>.r2.cloudflarestorage.com, from R2's overview page. Make an R2 API token for the keys."),
    S3Preset("Wasabi", "s3.wasabisys.com", "us-east-1", hint = "For buckets outside us-east-1 use s3.<region>.wasabisys.com and that region."),
    S3Preset("DigitalOcean Spaces", "nyc3.digitaloceanspaces.com", "us-east-1", hint = "Put your Space's region first in the endpoint, e.g. fra1.digitaloceanspaces.com."),
    S3Preset("MinIO", "", "us-east-1", secure = false, hint = "The server's address and port, e.g. 192.168.1.10:9000."),
)

private class WebDavPreset(val name: String, val host: String, val path: String, val hint: String? = null)

private const val APP_PASSWORD = "Sign in with your e-mail and an app password made in the service's security settings, not your usual password."
private const val OWN_SERVER = "Type your server's address above."

/** Services that speak WebDAV, with their usual address. The well-known ones first, then by name. */
private val WEBDAV_PRESETS = listOf(
    WebDavPreset("pCloud", "webdav.pcloud.com", "/", "Your pCloud e-mail and password. Accounts with two-step sign-in can't use WebDAV."),
    WebDavPreset("pCloud (Europe)", "ewebdav.pcloud.com", "/", "For accounts kept in pCloud's European data centre."),
    WebDavPreset("Yandex Disk", "webdav.yandex.com", "/", APP_PASSWORD),
    WebDavPreset("Koofr", "app.koofr.net", "/dav/Koofr", APP_PASSWORD),
    WebDavPreset("Nextcloud", "", "/remote.php/dav/files/", "$OWN_SERVER Then add your user name to the end of the start folder."),
    WebDavPreset("ownCloud", "", "/remote.php/webdav", OWN_SERVER),
    WebDavPreset("Seafile", "", "/seafdav", OWN_SERVER),
    WebDavPreset("Synology", "", "/", "$OWN_SERVER Switch on WebDAV Server on the NAS; its secure port is usually 5006."),
    WebDavPreset("QNAP", "", "/", "$OWN_SERVER Switch on WebDAV under Web Server on the NAS."),
    WebDavPreset("HiDrive", "webdav.hidrive.strato.com", "/"),
    WebDavPreset("IONOS HiDrive", "webdav.hidrive.ionos.com", "/"),
    WebDavPreset("MagentaCLOUD", "magentacloud.de", "/remote.php/webdav", "Use the WebDAV password made in MagentaCLOUD's settings."),
    WebDavPreset("GMX", "webdav.mc.gmx.net", "/"),
    WebDavPreset("WEB.DE", "webdav.smartdrive.web.de", "/"),
    WebDavPreset("mail.com", "storage.mail.com", "/"),
    WebDavPreset("freenet", "webmail.freenet.de", "/webdav"),
    WebDavPreset("Fastmail", "myfiles.fastmail.com", "/", APP_PASSWORD),
    WebDavPreset("kDrive", "connect.drive.infomaniak.com", "/", "Your Infomaniak e-mail and an app password; paid plans only. Put your kDrive's number before the address if it asks."),
    WebDavPreset("Icedrive", "webdav.icedrive.io", "/", "Use the access key from Icedrive's WebDAV settings as the password; paid plans only."),
    WebDavPreset("InfiniCLOUD", "", "/dav", "Type the address shown on your My Page (such as yura.teracloud.jp) and use the Apps password."),
    WebDavPreset("Jianguoyun", "dav.jianguoyun.com", "/dav", APP_PASSWORD),
    WebDavPreset("Mail.ru Cloud", "webdav.cloud.mail.ru", "/", APP_PASSWORD),
    WebDavPreset("OpenDrive", "webdav.opendrive.com", "/"),
    WebDavPreset("DriveHQ", "webdav.drivehq.com", "/"),
    WebDavPreset("4shared", "webdav.4shared.com", "/"),
    WebDavPreset("CloudMe", "webdav.cloudme.com", "/", "Add your user name to the end of the start folder."),
    WebDavPreset("Storegate", "webdav1.storegate.com", "/"),
    WebDavPreset("Box", "dav.box.com", "/dav", "Box has switched WebDAV off for most accounts; this works only where your company still allows it."),
)

/** Cloud and server files kept on this phone: they open here even with no connection. */
@Composable
private fun OfflineList() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val colors = LocalSkin.current.colors
    val kept = OfflineFiles.kept.values.sortedBy { it.name.lowercase() }
    if (kept.isEmpty()) return
    val scope = rememberCoroutineScope()
    var note by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text("Kept on this phone", style = MaterialTheme.typography.titleMedium)
        Text(
            "${kept.size} ${if (kept.size == 1) "file" else "files"} · ${app.strata.settings.Sizes.short(context, OfflineFiles.bytes(context))}. They open without a connection.",
            style = MaterialTheme.typography.bodySmall, color = colors.textSecondary,
        )
        for (file in kept) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable {
                    val copy = OfflineFiles.localFor(context, file.path)
                    note = if (copy == null) "${file.name} is missing; keep it again" else
                        app.strata.browser.openWithOtherApp(context, app.strata.vfs.FileEntry(copy.path, file.name, isDirectory = false, size = copy.length(), lastModified = file.modified))
                }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.DownloadForOffline, contentDescription = null, tint = colors.accent)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(file.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                    Text(file.path.removePrefix(Net.ROOT + "/").substringBeforeLast('/'), style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 1)
                }
                IconButton(onClick = { OfflineFiles.forget(context, file.path) }) {
                    Icon(Icons.Filled.Close, contentDescription = "Don't keep ${file.name}")
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    val n = OfflineFiles.refreshAll(context)
                    note = if (n == 0) "All up to date" else "$n ${if (n == 1) "file" else "files"} fetched again"
                    busy = false
                }
            }) { Text(if (busy) "Checking…" else "Check for newer") }
            TextButton(onClick = { OfflineFiles.forgetAll(context); note = null }) { Text("Remove all") }
        }
        note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary) }
    }
}

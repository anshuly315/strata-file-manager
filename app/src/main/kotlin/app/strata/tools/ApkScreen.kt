package app.strata.tools

import androidx.compose.ui.semantics.Role
import app.strata.feel.turns
import app.strata.skin.IconRole
import app.strata.skin.PackIcon
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.format.Formatter
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.pm.PackageInfoCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.strata.apk.ApkAdvice
import app.strata.apk.ApkFacts
import app.strata.apk.Device
import app.strata.apk.SplitChoice
import app.strata.apk.SplitDevice
import app.strata.apk.SplitKind
import app.strata.apk.SplitPart
import app.strata.apk.Splits
import app.strata.ops.Operations
import app.strata.skin.LocalSkin
import app.strata.skin.SkinBackdrop
import app.strata.skin.barTitle
import app.strata.skin.skinCard
import app.strata.skin.skinTopBarColors
import app.strata.vfs.Paths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile

/** What an APK file says about the app inside it. */
private class ApkInfo(
    val label: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val minSdk: Int,
    val targetSdk: Int,
    val size: Long,
    val permissions: List<String>,
    /** SHA-256 of the signing certificate, when Android could read it. */
    val signer: String?,
    val icon: ImageBitmap?,
    /** Every APK file to hand to the installer: one, or all the parts of a bundle. */
    val files: List<File>,
    /** What was read from the main APK file itself: manifest, contents, signing schemes. Null if that failed. */
    val facts: ApkFacts? = null,
    /** Processor kinds across every part of the app. */
    val abis: List<String> = emptyList(),
    val signerFacts: SignerFacts? = null,
    /** For an app in parts: every part, sorted, and those this phone needs. */
    val parts: List<SplitPart> = emptyList(),
    val choice: SplitChoice? = null,
    /** Game data files (.obb) inside an .xapk, which the installer doesn't take. */
    val obbFiles: Int = 0,
)

/** This phone as the part chooser sees it: processors, screen density and the person's languages. */
private fun splitDevice(context: Context): SplitDevice {
    val locales = context.resources.configuration.locales
    return SplitDevice(
        abis = Build.SUPPORTED_ABIS.toList(),
        dpi = context.resources.displayMetrics.densityDpi,
        languages = (0 until locales.size()).map { locales[it].toLanguageTag() },
    )
}

private class Installed(
    val versionName: String,
    val versionCode: Long,
    val minSdk: Int = 0,
    val targetSdk: Int = 0,
    val permissions: List<String> = emptyList(),
)

private fun installedVersion(context: Context, packageName: String): Installed? = try {
    val info = context.packageManager.getPackageInfo(packageName, PackageManager.GET_PERMISSIONS)
    Installed(
        info.versionName.orEmpty(),
        PackageInfoCompat.getLongVersionCode(info),
        minSdk = info.applicationInfo?.minSdkVersion ?: 0,
        targetSdk = info.applicationInfo?.targetSdkVersion ?: 0,
        permissions = info.requestedPermissions?.toList().orEmpty(),
    )
} catch (_: PackageManager.NameNotFoundException) {
    null
}

/**
 * What installing [apk] would change from the [now] installed: the version, the Android versions it needs
 * and is made for, and the permissions it asks for that the installed one doesn't, or no longer asks for.
 * Shown only for a different version; the signature card already says whether the signer matches.
 */
@Composable
private fun ApkChangesCard(apk: ApkInfo, now: Installed) {
    if (now.versionCode == apk.versionCode) return
    val colors = LocalSkin.current.colors
    val gained = (apk.permissions - now.permissions.toSet()).sorted()
    val lost = (now.permissions - apk.permissions.toSet()).sorted()
    fun short(p: String) = app.strata.apk.Permissions.plain(p, apk.packageName)
    Column(Modifier.fillMaxWidth().skinCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            if (apk.versionCode > now.versionCode) "What the update changes" else "What going back changes",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Fact("Version", "${now.versionName.ifEmpty { now.versionCode.toString() }}  \u2192  ${apk.versionName.ifEmpty { apk.versionCode.toString() }}")
        if (now.minSdk > 0 && apk.minSdk > 0 && now.minSdk != apk.minSdk) {
            Fact("Needs", "${androidName(now.minSdk)}  \u2192  ${androidName(apk.minSdk)} or newer")
        }
        if (now.targetSdk > 0 && apk.targetSdk > 0 && now.targetSdk != apk.targetSdk) {
            Fact("Made for", "${androidName(now.targetSdk)}  \u2192  ${androidName(apk.targetSdk)}")
        }
        when {
            gained.isEmpty() && lost.isEmpty() -> Text("Asks for the same permissions.", style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
            else -> {
                if (gained.isNotEmpty()) Fact("Newly asks for", gained.joinToString("\n") { short(it) })
                if (lost.isNotEmpty()) Fact("No longer asks for", lost.joinToString("\n") { short(it) })
            }
        }
    }
}

/** Reads an APK, or a bundle of APKs (.apks, .xapk, .apkm), which is unpacked into the cache first. */
private fun readApk(context: Context, source: File): ApkInfo {
    val bundle = source.extension.lowercase() != "apk"
    val files = if (!bundle) {
        listOf(source)
    } else {
        val dir = File(context.cacheDir, "apk-parts").apply {
            deleteRecursively()
            mkdirs()
        }
        ZipFile(source).use { zip ->
            zip.entries().asSequence().filter { !it.isDirectory && it.name.endsWith(".apk", ignoreCase = true) }.map { entry ->
                File(dir, entry.name.substringAfterLast('/')).also { out ->
                    zip.getInputStream(entry).use { input -> out.outputStream().use { input.copyTo(it) } }
                }
            }.toList()
        }
    }
    if (files.isEmpty()) throw IllegalArgumentException("${source.name} has no APK files inside")
    val obbFiles = if (!bundle) 0 else runCatching {
        ZipFile(source).use { zip -> zip.entries().asSequence().count { it.name.endsWith(".obb", ignoreCase = true) } }
    }.getOrDefault(0)
    val parts = if (files.size > 1) files.map { Splits.read(it) } else emptyList()
    // The base APK carries the name, icon and version; the others are add-ons for screens, languages or processors.
    val base = files.firstOrNull { it.name.equals("base.apk", ignoreCase = true) }
        ?: files.filter { !it.name.startsWith("config.") && !it.name.startsWith("split_config.") }.maxByOrNull { it.length() }
        ?: files.maxBy { it.length() }
    val pm = context.packageManager
    @Suppress("DEPRECATION")
    val flags = PackageManager.GET_PERMISSIONS or
        (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES)
    @Suppress("DEPRECATION")
    val info = pm.getPackageArchiveInfo(base.path, flags)
        ?: pm.getPackageArchiveInfo(base.path, PackageManager.GET_PERMISSIONS)
        ?: throw IllegalArgumentException("Android can't read ${source.name}. The file may be damaged or not an app.")
    val app = info.applicationInfo
    // Point the app info at the file, so its name and icon can be loaded from it.
    app?.sourceDir = base.path
    app?.publicSourceDir = base.path
    val facts = runCatching { ApkFacts.read(base) }.getOrNull()
    val certificate = try {
        @Suppress("DEPRECATION")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.signingInfo?.apkContentsSigners?.firstOrNull() else info.signatures?.firstOrNull()
    } catch (_: Exception) {
        null
    }
    return ApkInfo(
        label = app?.loadLabel(pm)?.toString().orEmpty().ifEmpty { info.packageName },
        packageName = info.packageName,
        versionName = info.versionName.orEmpty(),
        versionCode = PackageInfoCompat.getLongVersionCode(info),
        minSdk = app?.minSdkVersion ?: 0,
        targetSdk = app?.targetSdkVersion ?: 0,
        size = files.sumOf { it.length() },
        permissions = info.requestedPermissions?.toList().orEmpty().sorted(),
        signer = certificate?.let { c ->
            MessageDigest.getInstance("SHA-256").digest(c.toByteArray()).joinToString(":") { "%02X".format(it) }
        },
        icon = try {
            app?.loadIcon(pm)?.toBitmap(192, 192)?.asImageBitmap()
        } catch (_: Exception) {
            null
        },
        files = files,
        facts = facts,
        // A bundle keeps each processor's code in a part of its own, so every part is looked at.
        abis = if (files.size == 1) facts?.abis.orEmpty() else files.flatMap { part ->
            runCatching { ZipFile(part).use { zip -> zip.entries().asSequence().map { it.name }.filter { it.startsWith("lib/") }.mapNotNull { it.split('/').getOrNull(1) }.toSet() } }.getOrDefault(emptySet())
        }.distinct().sorted(),
        signerFacts = certificate?.let { SignerFacts.from(it.toByteArray()) },
        parts = parts,
        choice = if (parts.isEmpty()) null else Splits.choose(parts, splitDevice(context)),
        obbFiles = obbFiles,
    )
}

/** Android's name for an API level, for the levels still in use. */
private fun androidName(api: Int): String = when (api) {
    in 0..20 -> "Android 4 or older"
    21, 22 -> "Android 5"
    23 -> "Android 6"
    24, 25 -> "Android 7"
    26, 27 -> "Android 8"
    28 -> "Android 9"
    29 -> "Android 10"
    30 -> "Android 11"
    31, 32 -> "Android 12"
    33 -> "Android 13"
    34 -> "Android 14"
    35 -> "Android 15"
    36 -> "Android 16"
    37 -> "Android 17"
    else -> "Android API $api"
}

/** What is inside an APK and a button to install it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ApkScreen(path: String, onBack: () -> Unit, onExplore: (() -> Unit)? = null, onViewFile: ((String) -> Unit)? = null, onViewTable: ((String) -> Unit)? = null, onManageKeys: () -> Unit = {}, onOpenFile: (String) -> Unit = {}) {
    val colors = LocalSkin.current.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val install by ApkInstaller.state.collectAsStateWithLifecycle()
    var info by remember(path) { mutableStateOf<ApkInfo?>(null) }
    var problem by remember(path) { mutableStateOf<String?>(null) }
    var installed by remember(path) { mutableStateOf<Installed?>(null) }
    var installedKey by remember(path) { mutableStateOf<String?>(null) }
    // The app's code, read after the rest so the screen shows at once: classes, trackers, native libraries.
    var code by remember(path) { mutableStateOf<app.strata.apk.ApkCode?>(null) }
    var codeFailed by remember(path) { mutableStateOf(false) }
    var browsing by remember { mutableStateOf(false) }
    // For an app in parts, the file names ticked to install. Null until the person changes the choice.
    var picked by remember(path) { mutableStateOf<Set<String>?>(null) }
    var signing by remember { mutableStateOf(false) }
    var signedTo by remember(path) { mutableStateOf<File?>(null) }
    var checked by remember(path) { mutableStateOf<List<Pair<String, app.strata.signing.SignatureCheck>>?>(null) }
    var checking by remember { mutableStateOf(false) }
    // The file read (a cache copy when the original is behind the helper or on a server).
    var localFile by remember(path) { mutableStateOf<File?>(null) }
    // Bumped to look again at what is installed: after an install, and when coming back from Settings.
    var checks by remember { mutableIntStateOf(0) }

    LaunchedEffect(path) {
        ApkInstaller.reset()
        try {
            info = withContext(Dispatchers.IO) {
                val entry = Operations.fs.stat(path) ?: throw IllegalArgumentException("${Paths.name(path)} isn't there any more")
                // A file behind the helper or on the network is copied to the cache first.
                val local = if (!Operations.fs.needsCopyToOpen(path)) {
                    File(path)
                } else {
                    File(File(context.cacheDir, "opened").apply { deleteRecursively(); mkdirs() }, entry.name).also { copy ->
                        Operations.fs.openInput(path).use { input -> copy.outputStream().use { input.copyTo(it) } }
                    }
                }
                localFile = local
                readApk(context, local)
            }
        } catch (e: Exception) {
            problem = e.message ?: "Couldn't read ${Paths.name(path)}"
        }
    }
    LaunchedEffect(info, checks, install) {
        info?.let {
            installed = withContext(Dispatchers.IO) { installedVersion(context, it.packageName) }
            installedKey = withContext(Dispatchers.IO) { installedSigner(context, it.packageName) }
        }
    }
    LaunchedEffect(info) {
        val given = info?.files ?: return@LaunchedEffect
        val read = withContext(Dispatchers.IO) {
            // An installed app's base.apk has its other parts (processor code, languages) beside it.
            val installedParts = if (given.size == 1 && path.startsWith("/data/app/")) runCatching {
                val app = context.packageManager.getApplicationInfo(info!!.packageName, 0)
                (listOf(app.sourceDir) + app.splitSourceDirs.orEmpty()).map(::File).filter { it.canRead() }
            }.getOrNull() else null
            val files = installedParts?.takeIf { it.isNotEmpty() } ?: given
            runCatching { readCode(files) }.getOrNull()
        }
        if (read == null) codeFailed = true else code = read
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { checks++ }
    DisposableEffect(Unit) { onDispose { ApkInstaller.reset() } }

    SkinBackdrop {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = colors.text,
            topBar = {
                TopAppBar(
                    colors = skinTopBarColors(),
                    navigationIcon = { IconButton(onClick = onBack) { PackIcon(IconRole.BACK, Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
                    title = { Text(barTitle(Paths.name(path)), maxLines = 1) },
                )
            },
        ) { padding ->
            val apk = info
            Column(
                Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (problem != null) {
                    Text(problem.orEmpty(), style = MaterialTheme.typography.bodyLarge)
                } else if (apk == null) {
                    Text("Reading the app…", color = colors.textSecondary)
                    LinearProgressIndicator(Modifier.fillMaxWidth(), color = colors.progress, trackColor = colors.progressTrack)
                } else {
                    val now = installed
                    val chosen = picked ?: apk.choice?.install?.map { it.fileName }?.toSet() ?: apk.files.map { it.name }.toSet()
                    val toInstall = apk.files.filter { it.name in chosen }
                    val hasBase = apk.parts.isEmpty() || apk.parts.any { it.kind == SplitKind.BASE && it.fileName in chosen }
                    Row(Modifier.fillMaxWidth().skinCard().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        apk.icon?.let { Image(it, contentDescription = null, modifier = Modifier.size(64.dp)) }
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(apk.label, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                            Text("Version ${apk.versionName.ifEmpty { apk.versionCode.toString() }}", style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                            Text(
                                when {
                                    now == null -> "Not installed"
                                    now.versionCode == apk.versionCode -> "This version is installed"
                                    now.versionCode < apk.versionCode -> "Version ${now.versionName} is installed: this is an update"
                                    else -> "A newer version (${now.versionName}) is installed"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.accent,
                            )
                        }
                    }

                    Column(Modifier.fillMaxWidth().skinCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        val working = install is InstallState.Working
                        val older = now != null && now.versionCode > apk.versionCode
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Button(
                                enabled = !working && hasBase,
                                onClick = {
                                    if (!context.packageManager.canRequestPackageInstalls()) {
                                        // Android asks once per app that installs others. Its switch is in Settings.
                                        try {
                                            context.startActivity(
                                                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                            )
                                        } catch (_: ActivityNotFoundException) {
                                        }
                                    } else {
                                        scope.launch { ApkInstaller.install(context.applicationContext, toInstall) }
                                    }
                                },
                            ) {
                                Text(
                                    when {
                                        now == null -> "Install"
                                        now.versionCode < apk.versionCode -> "Update"
                                        older -> "Install anyway"
                                        else -> "Install again"
                                    },
                                )
                            }
                            if (now != null) {
                                FilledTonalButton(onClick = {
                                    context.packageManager.getLaunchIntentForPackage(apk.packageName)?.let {
                                        runCatching { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                                    }
                                }) { Text("Open") }
                            }
                        }
                        // The lesser actions share a quieter row of their own, below the two that matter most.
                        if (onExplore != null || now != null) {
                            // Pulled left by a text button's own inset, so the words line up with the buttons above.
                            Row(Modifier.offset(x = (-12).dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (onExplore != null) {
                                    // An app package is a zip: its manifest, resources, code and libraries can be looked through.
                                    TextButton(onClick = onExplore) { Text("Explore contents") }
                                }
                                if (now != null) {
                                    TextButton(onClick = {
                                        runCatching {
                                            context.startActivity(
                                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${apk.packageName}"))
                                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                            )
                                        }
                                    }) { Text("App settings") }
                                }
                            }
                        }
                        if (!context.packageManager.canRequestPackageInstalls()) {
                            Text(
                                "Android will first ask you to allow Strata to install apps. Switch that on, come back, and tap the button again.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary,
                            )
                        }
                        if (older) {
                            Text("Android refuses to put an older version over a newer one, so this will most likely fail.", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                        }
                        when (val state = install) {
                            is InstallState.Working -> {
                                Text(state.text, style = MaterialTheme.typography.bodyMedium)
                                LinearProgressIndicator(Modifier.fillMaxWidth(), color = colors.progress, trackColor = colors.progressTrack)
                            }
                            is InstallState.Done -> Text("Installed.", style = MaterialTheme.typography.bodyMedium, color = colors.accent)
                            is InstallState.Failed -> Text(state.reason, style = MaterialTheme.typography.bodyMedium, color = colors.error)
                            InstallState.Idle -> Unit
                        }
                    }

                    if (apk.parts.isNotEmpty()) {
                        SplitPartsCard(apk.parts, apk.choice, chosen, apk.obbFiles) { name, on -> picked = if (on) chosen + name else chosen - name }
                    }

                    apk.facts?.let { facts ->
                        ApkNotesCard(
                            remember(facts, installedKey) {
                                ApkAdvice.notes(
                                    facts, apk.abis,
                                    Device(Build.VERSION.SDK_INT, Build.SUPPORTED_ABIS.toList()),
                                    apk.signer, installedKey,
                                )
                            },
                        )
                    }

                    Column(Modifier.fillMaxWidth().skinCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Fact("Package", apk.packageName)
                        Fact("Version code", apk.versionCode.toString())
                        Fact("Size", app.strata.settings.Sizes.short(context, apk.size) + if (apk.files.size > 1) " in ${apk.files.size} APK files" else "")
                        if (apk.minSdk > 0) Fact("Needs", "${androidName(apk.minSdk)} or newer")
                        if (apk.targetSdk > 0) Fact("Made for", androidName(apk.targetSdk))
                    }

                    installed?.let { ApkChangesCard(apk, it) }

                    ApkSignatureCard(apk.facts, apk.signer, apk.signerFacts, installedKey)

                    // Checking with Android's own rules, and signing a copy with one of Strata's keys.
                    Column(Modifier.fillMaxWidth().skinCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Check and sign", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(enabled = !checking, onClick = {
                                checking = true
                                scope.launch {
                                    checked = withContext(Dispatchers.IO) {
                                        toInstall.map { f -> f.name to runCatching { app.strata.signing.SigningKeys.check(f) }.getOrElse { e ->
                                            app.strata.signing.SignatureCheck(false, emptyList(), emptyList(), listOf(e.message ?: "Couldn't read it"), emptyList())
                                        } }
                                    }
                                    checking = false
                                }
                            }) { Text("Check signature") }
                            Button(enabled = toInstall.isNotEmpty() && localFile != null, onClick = { signing = true }) { Text("Sign with my key…") }
                        }
                        if (checking) LinearProgressIndicator(Modifier.fillMaxWidth(), color = colors.progress, trackColor = colors.progressTrack)
                        checked?.let { app.strata.signing.SignatureCheckResult(it) }
                        signedTo?.let { out ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Saved ${out.name}", style = MaterialTheme.typography.bodyMedium, color = colors.accent, modifier = Modifier.weight(1f))
                                TextButton(onClick = { onOpenFile(out.path) }) { Text("Open") }
                            }
                        }
                    }
                    if (signing) {
                        app.strata.signing.SignApkDialog(
                            source = File(path).takeIf { !Operations.fs.needsCopyToOpen(path) } ?: localFile!!,
                            files = toInstall,
                            minSdk = apk.minSdk,
                            onDismiss = { signing = false },
                            onManageKeys = { signing = false; onManageKeys() },
                            onSigned = { signing = false; signedTo = it },
                        )
                    }
                    apk.facts?.let { facts ->
                        ApkInsideCard(facts, apk.abis)
                        facts.manifest?.let { ApkComponentsCard(it.components) }
                        // The manifest as readable XML, opened from a copy in the cache.
                        val xml = facts.manifestXml
                        if (xml != null && onViewFile != null) {
                            Row(
                                Modifier.fillMaxWidth().skinCard().clickable {
                                    scope.launch {
                                        val file = withContext(Dispatchers.IO) {
                                            File(context.cacheDir, "apk-view/${apk.packageName}").apply { mkdirs() }.resolve("AndroidManifest.xml").also { it.writeText(xml) }
                                        }
                                        onViewFile(file.path)
                                    }
                                }.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text("Manifest", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text("The app's own description of itself, decoded to readable XML", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                                }
                                Text("Open", color = colors.accent, style = MaterialTheme.typography.labelLarge)
                            }
                        }
                        // Every resource with its number, kind, name and value, as a table that can be searched.
                        val resources = facts.resources
                        if (resources != null && onViewTable != null) {
                            Row(
                                Modifier.fillMaxWidth().skinCard().clickable {
                                    scope.launch {
                                        val file = withContext(Dispatchers.IO) {
                                            fun cell(text: String) = "\"" + text.replace("\"", "\"\"") + "\""
                                            File(context.cacheDir, "apk-view/${apk.packageName}").apply { mkdirs() }.resolve("resources.csv").also { out ->
                                                out.bufferedWriter().use { w ->
                                                    w.write("Number,Kind,Name,Value\n")
                                                    for (r in resources.all) {
                                                        w.write("0x%08x,%s,%s,%s\n".format(r.id, cell(r.type), cell(r.name), cell(r.value ?: "")))
                                                    }
                                                }
                                            }
                                        }
                                        onViewTable(file.path)
                                    }
                                }.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text("Resources  ·  %,d".format(remember(resources) { resources.all.size }), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text("Its texts, colours, sizes and the rest, as a table", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                                }
                                Text("Open", color = colors.accent, style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }

                    ApkPrivacyCard(code, codeFailed, apk.permissions, apk.packageName)
                    code?.let { c ->
                        ApkCodeCard(c, onBrowse = { browsing = true })
                        ApkLibrariesCard(c)
                        if (browsing) ApkCodeBrowser(c, apk.packageName, onDismiss = { browsing = false })
                    }
                }
            }
        }
    }
}

@Composable
private fun Fact(label: String, value: String, mono: Boolean = false) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = LocalSkin.current.colors.textSecondary)
        Text(value, style = if (mono) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyLarge, fontFamily = if (mono) FontFamily.Monospace else null)
    }
}

/**
 * The parts of an app that comes in several APK files. Those this phone needs are ticked, as the Play
 * Store would choose them; the rest say why they were left out. The person can tick others.
 */
@Composable
private fun SplitPartsCard(parts: List<SplitPart>, choice: SplitChoice?, chosen: Set<String>, obbFiles: Int, onToggle: (String, Boolean) -> Unit) {
    val colors = LocalSkin.current.colors
    val context = LocalContext.current
    val why = choice?.leftOut.orEmpty().associate { it.first.fileName to it.second }
    val ticked = parts.filter { it.fileName in chosen }
    Column(Modifier.fillMaxWidth().skinCard().padding(vertical = 12.dp)) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 4.dp)) {
            Text("Parts", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text("Those this phone needs are ticked. Only ticked parts are installed.", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
            Text(
                "${ticked.size} of ${parts.size} parts ticked, ${app.strata.settings.Sizes.short(context, ticked.sumOf { it.bytes })} " +
                    "of ${app.strata.settings.Sizes.short(context, parts.sumOf { it.bytes })}",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
            choice?.problem?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.error) }
            if (parts.none { it.kind == SplitKind.BASE && it.fileName in chosen }) {
                Text("Tick the main app: Android can't install the other parts without it.", style = MaterialTheme.typography.bodyMedium, color = colors.error)
            }
            if (obbFiles > 0) {
                Text(
                    "This bundle also holds ${if (obbFiles == 1) "a game data file" else "$obbFiles game data files"} (.obb). " +
                        "Android doesn't install those: open the bundle with Explore contents and copy them to Android/obb.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
            }
        }
        // Unticked languages are often a dozen or more: they stay folded until asked for.
        var allLanguages by remember { mutableStateOf(false) }
        for (kind in SplitKind.entries) {
            val group = parts.filter { it.kind == kind }.sortedBy { it.fileName }
            if (group.isEmpty()) continue
            Text(kind.label, style = MaterialTheme.typography.labelLarge, color = colors.textSecondary, modifier = Modifier.padding(start = 16.dp, top = 8.dp))
            val folded = if (kind == SplitKind.LANGUAGE && !allLanguages) group.filter { it.fileName !in chosen } else emptyList()
            for (part in group) {
                if (part in folded) continue
                val on = part.fileName in chosen
                Row(
                    Modifier.fillMaxWidth().turns(on, role = Role.Checkbox) { onToggle(part.fileName, it) }.padding(start = 4.dp, end = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    androidx.compose.material3.Checkbox(checked = on, onCheckedChange = null, modifier = Modifier.padding(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(partName(part), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        Text(
                            app.strata.settings.Sizes.short(context, part.bytes) + (why[part.fileName]?.takeIf { it.isNotEmpty() }?.let { " · $it" } ?: ""),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                        )
                    }
                }
            }
            if (folded.size > 1 || (folded.size == 1 && !allLanguages)) {
                androidx.compose.material3.TextButton(onClick = { allLanguages = true }, modifier = Modifier.padding(start = 8.dp)) {
                    Text(if (folded.size == 1) "Show 1 other language" else "Show ${folded.size} other languages")
                }
            }
        }
    }
}

/** A part's name in words: "ARM 64-bit", "Extra high density (xxhdpi)", "Hindi". */
private fun partName(part: SplitPart): String {
    val v = part.value.substringAfterLast("config.")
    val owner = part.split.substringBefore("config.", "").trimEnd('.').takeIf { it.isNotEmpty() && part.kind != SplitKind.FEATURE }
    val name = when (part.kind) {
        SplitKind.BASE -> part.fileName
        SplitKind.FEATURE -> part.split
        SplitKind.ABI -> when (v) {
            "arm64_v8a" -> "ARM 64-bit (arm64-v8a)"
            "armeabi_v7a" -> "ARM 32-bit (armeabi-v7a)"
            "armeabi" -> "Old ARM (armeabi)"
            "x86_64" -> "Intel 64-bit (x86_64)"
            "x86" -> "Intel 32-bit (x86)"
            else -> v
        }
        SplitKind.DENSITY -> when (v) {
            "ldpi" -> "Low density (ldpi)"
            "mdpi" -> "Medium density (mdpi)"
            "tvdpi" -> "TV density (tvdpi)"
            "hdpi" -> "High density (hdpi)"
            "xhdpi" -> "Extra high density (xhdpi)"
            "xxhdpi" -> "Extra-extra high density (xxhdpi)"
            "xxxhdpi" -> "Highest density (xxxhdpi)"
            else -> v
        }
        SplitKind.LANGUAGE -> java.util.Locale.forLanguageTag(v.replace('_', '-')).let { l ->
            l.getDisplayName(java.util.Locale.getDefault()).takeIf { it.isNotBlank() && it != v }?.let { "$it ($v)" } ?: v
        }
    }
    return if (owner != null) "$name, for $owner" else name
}

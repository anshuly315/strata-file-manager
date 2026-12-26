package app.strata.tools

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.strata.apk.ApkCode
import app.strata.apk.DexClass
import app.strata.apk.Permissions
import app.strata.apk.Tracker
import app.strata.skin.LocalSkin
import app.strata.skin.skinCard
import java.io.File

/** Reads the code of every part that carries some: the main APK, and feature parts in a bundle. */
internal fun readCode(files: List<File>): ApkCode {
    val parts = files.filter { !it.name.startsWith("config.") && !it.name.startsWith("split_config.") }.ifEmpty { files }
    val read = parts.map { ApkCode.read(it) }
    // Native libraries usually sit in a part of their own (split_config.arm64_v8a.apk), so every part is looked in.
    val libraries = files.flatMap { f -> runCatching { ApkCode.libraries(f) }.getOrDefault(emptyList()) }.distinctBy { it.abi + "/" + it.name }
    if (read.size == 1 && files.size == 1) return read[0]
    val classes = read.flatMap { it.classes }
    return ApkCode(classes, read.flatMap { it.unreadable }, app.strata.apk.Trackers.find(classes.map { it.name }), libraries)
}

private val KIND_COLOURS = mapOf(
    Tracker.Kind.ADS to Color(0xFFE5484D), Tracker.Kind.ANALYTICS to Color(0xFFF2994A), Tracker.Kind.ATTRIBUTION to Color(0xFFD9A400),
    Tracker.Kind.CRASH to Color(0xFF4F8DFF), Tracker.Kind.PROFILING to Color(0xFF9B7BF2),
)

/**
 * What the app does that touches privacy: tracking and advertising libraries found in its code, and the
 * sensitive permissions it asks for, grouped as the phone's settings group them.
 */
@Composable
internal fun ApkPrivacyCard(code: ApkCode?, codeFailed: Boolean, permissions: List<String>, ownPackage: String? = null) {
    val colors = LocalSkin.current.colors
    var showAll by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().skinCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Privacy", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        when {
            code == null && !codeFailed -> {
                Text("Looking through the code for trackers…", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                LinearProgressIndicator(Modifier.fillMaxWidth(), color = colors.progress, trackColor = colors.progressTrack)
            }
            code == null || (code.classes.isEmpty() && code.unreadable.isNotEmpty()) ->
                Text("Its code couldn't be read, so trackers weren't checked.", style = MaterialTheme.typography.bodyMedium)
            code.trackers.isEmpty() ->
                Text("None of the ${app.strata.apk.Trackers.known.size} well-known trackers and ad libraries Strata looks for.", style = MaterialTheme.typography.bodyMedium)
            else -> {
                Text(
                    if (code.trackers.size == 1) "1 tracker or ad library" else "${code.trackers.size} trackers and ad libraries",
                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                )
                for (hit in code.trackers) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(KIND_COLOURS[hit.tracker.kind] ?: colors.accent))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(hit.tracker.name, style = MaterialTheme.typography.bodyMedium)
                            Text(hit.tracker.kind.label, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                        }
                        Text("%,d classes".format(hit.classes), style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                    }
                }
            }
        }
        if (code != null && code.unreadable.isNotEmpty() && code.classes.isNotEmpty()) {
            Text("${code.unreadable.size} code file(s) couldn't be read, so this may be incomplete.", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
        }
        val groups = remember(permissions) { Permissions.grouped(permissions) }
        val sensitive = groups.filter { it.first != "Other" }
        val ordinary = groups.firstOrNull { it.first == "Other" }?.second.orEmpty()
        Spacer(Modifier.size(2.dp))
        Text(
            when {
                permissions.isEmpty() -> "Asks for no permissions"
                sensitive.isEmpty() -> "Asks for ${permissions.size} permissions, none of them sensitive"
                else -> "Asks for ${permissions.size} permissions, ${sensitive.sumOf { it.second.size }} of them sensitive"
            },
            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
        )
        for ((group, names) in sensitive) {
            Column {
                Text(group, style = MaterialTheme.typography.bodyMedium)
                Text(names.map { Permissions.plain(it, ownPackage) }.distinct().joinToString(", "), style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
            }
        }
        if (ordinary.isNotEmpty()) {
            Text(
                if (showAll) "Hide the ${ordinary.size} ordinary ones" else "Show the ${ordinary.size} ordinary ones",
                style = MaterialTheme.typography.labelLarge, color = colors.accent,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { showAll = !showAll }.padding(vertical = 4.dp),
            )
            if (showAll) {
                for (p in ordinary.map { Permissions.plain(it, ownPackage) }.distinct().sorted()) Text(p, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** How much code the app has, with a way into its packages and classes. */
@Composable
internal fun ApkCodeCard(code: ApkCode, onBrowse: () -> Unit) {
    val colors = LocalSkin.current.colors
    if (code.classes.isEmpty()) return
    Row(Modifier.fillMaxWidth().skinCard().clickable(onClick = onBrowse).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Code  ·  %,d classes".format(code.classes.size), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text("In %,d packages. Browse them by name.".format(code.packages.size), style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
        }
        Text("Open", color = colors.accent, style = MaterialTheme.typography.labelLarge)
    }
}

/** The native libraries, by processor, with their sizes. */
@Composable
internal fun ApkLibrariesCard(code: ApkCode) {
    val colors = LocalSkin.current.colors
    val context = LocalContext.current
    if (code.libraries.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    val byAbi = remember(code) { code.libraries.groupBy { it.abi } }
    Column(Modifier.fillMaxWidth().skinCard().clickable { open = !open }.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Native libraries  ·  ${byAbi.values.first().size}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Text(
            byAbi.keys.joinToString(", ") + if (open) "" else ". Tap to list them.",
            style = MaterialTheme.typography.bodySmall, color = colors.textSecondary,
        )
        if (open) {
            for ((abi, libs) in byAbi) {
                Text(abi, style = MaterialTheme.typography.labelLarge, color = colors.accent, modifier = Modifier.padding(top = 4.dp))
                for (lib in libs) {
                    Row {
                        Text(lib.name, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(app.strata.settings.Sizes.short(context, lib.bytes), style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                    }
                }
            }
        }
    }
}

/**
 * The app's packages, its own first, and the classes in each: what each is (class, interface, enum)
 * and what it extends. Searchable by any part of a name.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ApkCodeBrowser(code: ApkCode, ownPackage: String, onDismiss: () -> Unit) {
    val colors = LocalSkin.current.colors
    var query by rememberSaveable { mutableStateOf("") }
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    Dialog(onDismissRequest = { if (opened != null) opened = null else onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            containerColor = colors.background.copy(alpha = 1f),
            contentColor = colors.text,
            topBar = {
                TopAppBar(
                    navigationIcon = { IconButton(onClick = { if (opened != null) opened = null else onDismiss() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
                    title = { Text(opened?.ifEmpty { "(no package)" } ?: "Packages", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    placeholder = { Text(if (opened == null) "Find a package or class" else "Find a class") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                )
                val q = query.trim()
                val pkg = opened
                if (pkg == null) {
                    // Packages, the app's own first. A search also lists the classes whose names match.
                    val packages = remember(code, ownPackage) {
                        code.packages.keys.sortedWith(compareBy({ !(it == ownPackage || it.startsWith("$ownPackage.")) }, { it }))
                    }
                    val shown = remember(packages, q) { if (q.isEmpty()) packages else packages.filter { it.contains(q, ignoreCase = true) } }
                    val classHits = remember(code, q) { if (q.length < 3) emptyList() else code.classes.filter { it.simpleName.contains(q, ignoreCase = true) }.take(200) }
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(shown, key = { "p:$it" }) { name ->
                            val mine = name == ownPackage || name.startsWith("$ownPackage.")
                            Row(Modifier.fillMaxWidth().clickable { opened = name; query = "" }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(name.ifEmpty { "(no package)" }, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace, color = if (mine) colors.accent else colors.text, modifier = Modifier.weight(1f))
                                Text("%,d".format(code.packages[name]?.size ?: 0), style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                            }
                        }
                        if (classHits.isNotEmpty()) {
                            item(key = "classes") { Text("Classes", style = MaterialTheme.typography.labelLarge, color = colors.textSecondary, modifier = Modifier.padding(16.dp)) }
                            items(classHits, key = { "c:${it.name}" }) { ClassRow(it, showPackage = true) }
                        }
                    }
                } else {
                    val classes = remember(code, pkg, q) { code.packages[pkg].orEmpty().filter { q.isEmpty() || it.simpleName.contains(q, ignoreCase = true) } }
                    LazyColumn(Modifier.fillMaxSize()) { items(classes, key = { it.name }) { ClassRow(it, showPackage = false) } }
                }
            }
        }
    }
}

@Composable
private fun ClassRow(c: DexClass, showPackage: Boolean) {
    val colors = LocalSkin.current.colors
    val what = when {
        c.isInterface -> "interface"
        c.isEnum -> "enum"
        c.isAbstract -> "abstract class"
        else -> "class"
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(if (showPackage) c.name else c.simpleName, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
        Text(
            what + (c.superName?.takeIf { it != "java.lang.Object" && !c.isInterface }?.let { "  ·  extends $it" } ?: ""),
            style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

package app.strata.tools

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import app.strata.apk.ApkFacts
import app.strata.apk.ApkNote
import app.strata.apk.Component
import app.strata.skin.LocalSkin
import app.strata.skin.skinCard
import java.io.ByteArrayInputStream
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.interfaces.ECPublicKey
import java.security.interfaces.RSAPublicKey
import java.text.DateFormat

/** What a signing certificate says about itself. */
class SignerFacts(val owner: String, val validUntil: String, val expired: Boolean, val key: String, val debugKey: Boolean) {
    companion object {
        fun from(certificate: ByteArray): SignerFacts? = runCatching {
            val cert = CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(certificate)) as X509Certificate
            // "CN=Jane, O=Example, C=IN": the name, then the organisation, are what a person recognises.
            val parts = cert.subjectX500Principal.name.split(Regex("(?<!\\\\),")).associate {
                it.substringBefore('=').trim().uppercase() to it.substringAfter('=', "").trim()
            }
            val owner = listOfNotNull(parts["CN"], parts["O"]).filter { it.isNotEmpty() }.distinct().joinToString(", ")
            val key = when (val k = cert.publicKey) {
                is RSAPublicKey -> "RSA ${k.modulus.bitLength()}"
                is ECPublicKey -> "EC ${k.params.order.bitLength()}"
                else -> k.algorithm
            }
            SignerFacts(
                // Some keys are made with every field left empty.
                owner = owner.ifEmpty { parts.values.firstOrNull { it.isNotEmpty() } ?: "No name given in the certificate" },
                validUntil = DateFormat.getDateInstance(DateFormat.MEDIUM).format(cert.notAfter),
                expired = cert.notAfter.time < System.currentTimeMillis(),
                key = "$key, ${cert.sigAlgName}",
                debugKey = parts["CN"] == "Android Debug",
            )
        }.getOrNull()
    }
}

/** The SHA-256 fingerprint of the certificate the installed app [packageName] is signed with, or null. */
fun installedSigner(context: Context, packageName: String): String? = runCatching {
    val pm = context.packageManager
    @Suppress("DEPRECATION")
    val certificate = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo?.apkContentsSigners?.firstOrNull()
    } else {
        pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES).signatures?.firstOrNull()
    }
    certificate?.let { c -> MessageDigest.getInstance("SHA-256").digest(c.toByteArray()).joinToString(":") { "%02X".format(it) } }
}.getOrNull()

/** The colours of the "what's inside" bar: one each for code, native libraries, resources, assets, signature and the rest. */
private val INSIDE = listOf(Color(0xFF4F8DFF), Color(0xFF9B7BF2), Color(0xFF2CC5B5), Color(0xFFFFB83D), Color(0xFFFF6FA5), Color(0xFF9AA3AD))

@Composable
private fun CardTitle(text: String) = Text(text, modifier = Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)

/** What will stop the install, and what to be aware of, each in a sentence. */
@Composable
fun ApkNotesCard(notes: List<ApkNote>) {
    if (notes.isEmpty()) return
    val colors = LocalSkin.current.colors
    Column(Modifier.fillMaxWidth().skinCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CardTitle(if (notes.any { it.stops }) "This won't install as it is" else "Worth knowing")
        for (note in notes.sortedByDescending { it.stops }) {
            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    if (note.stops) Icons.Filled.Warning else Icons.Filled.Info,
                    contentDescription = if (note.stops) "Stops the install" else "For your information",
                    tint = if (note.stops) colors.error else colors.textSecondary,
                    modifier = Modifier.padding(top = 2.dp).size(18.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(note.text, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** Who signed the APK, how, and whether that matches the app already on the phone. */
@Composable
fun ApkSignatureCard(facts: ApkFacts?, fingerprint: String?, signer: SignerFacts?, installedSigner: String?) {
    val colors = LocalSkin.current.colors
    Column(Modifier.fillMaxWidth().skinCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CardTitle("Signature")
        if (fingerprint == null && facts?.signing?.any != true) {
            Text("Not signed.", style = MaterialTheme.typography.bodyMedium, color = colors.error)
            return@Column
        }
        if (installedSigner != null && fingerprint != null) {
            val same = installedSigner == fingerprint
            Text(
                if (same) "Signed by the same key as the app already installed, so it can update it." else "Signed by a different key than the app already installed.",
                style = MaterialTheme.typography.bodyMedium,
                color = if (same) colors.accent else colors.error,
            )
        }
        signer?.let {
            ApkFact("Signed by", it.owner + if (it.debugKey) " (a debug key, made by the build tools)" else "")
            ApkFact("Certificate valid until", it.validUntil + if (it.expired) " (passed; Android does not mind for installing)" else "")
            ApkFact("Key", it.key)
        }
        facts?.signing?.names?.takeIf { it.isNotEmpty() }?.let { ApkFact("Schemes in the file", it.joinToString(", ")) }
        fingerprint?.let { ApkFact("Certificate SHA-256", it, mono = true) }
    }
}

/** A bar of what takes the room in the APK, with the code and processor facts under it. */
@Composable
fun ApkInsideCard(facts: ApkFacts, abis: List<String>) {
    val colors = LocalSkin.current.colors
    val context = LocalContext.current
    val total = facts.groups.sumOf { it.bytes }.coerceAtLeast(1)
    val labels = listOf("Code", "Native libraries", "Resources", "Assets", "Signature", "Other")
    Column(Modifier.fillMaxWidth().skinCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CardTitle("What's inside")
        Row(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(50)).background(colors.progressTrack)) {
            for (group in facts.groups) {
                val share = group.bytes.toFloat() / total
                if (share > 0.004f) Box(Modifier.weight(share).fillMaxHeight().background(INSIDE[labels.indexOf(group.label).coerceAtLeast(0)]))
            }
        }
        for (group in facts.groups) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(INSIDE[labels.indexOf(group.label).coerceAtLeast(0)]))
                Spacer(Modifier.width(8.dp))
                Text(group.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Text(
                    "${app.strata.settings.Sizes.short(context, group.bytes)}  ·  ${if (group.files == 1) "1 file" else "%,d files".format(group.files)}",
                    style = MaterialTheme.typography.bodySmall, color = colors.textSecondary,
                )
            }
        }
        if (facts.unpackedBytes > facts.packedBytes) {
            ApkFact("Unpacked", app.strata.settings.Sizes.short(context, facts.unpackedBytes))
        }
        if (facts.dexFiles > 0) {
            ApkFact("Code", "${if (facts.dexFiles == 1) "1 code file" else "${facts.dexFiles} code files"}, %,d methods".format(facts.methods))
        }
        val phone = Build.SUPPORTED_ABIS.toList()
        ApkFact(
            "Processors",
            when {
                abis.isEmpty() -> "Any (no native code)"
                abis.any { it in phone } -> abis.joinToString(", ") + ". Fits this phone."
                else -> abis.joinToString(", ") + ". Not for this phone (${phone.firstOrNull().orEmpty()})."
            },
        )
        if (facts.madeWith.isNotEmpty()) ApkFact("Made with", facts.madeWith.joinToString(", "))
        if (facts.protection.isNotEmpty()) ApkFact("Protection", facts.protection.joinToString(", "))
    }
}

/** The app's screens, services, receivers and providers: a count each, opening to the list. */
@Composable
fun ApkComponentsCard(components: List<Component>) {
    if (components.isEmpty()) return
    val colors = LocalSkin.current.colors
    var open by remember { mutableStateOf<Component.Kind?>(null) }
    Column(Modifier.fillMaxWidth().skinCard().padding(vertical = 12.dp)) {
        Box(Modifier.padding(horizontal = 16.dp)) { CardTitle("Parts of the app") }
        for (kind in Component.Kind.entries) {
            val of = components.filter { it.kind == kind }
            if (of.isEmpty()) continue
            Row(
                Modifier.fillMaxWidth().clickable { open = if (open == kind) null else kind }.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("${kind.label}  ·  ${of.size}", style = MaterialTheme.typography.bodyLarge)
                    val reachable = of.count { it.exported }
                    if (reachable > 0) {
                        Text(
                            if (reachable == 1) "1 can be reached by other apps" else "$reachable can be reached by other apps",
                            style = MaterialTheme.typography.bodySmall, color = colors.textSecondary,
                        )
                    }
                }
                Icon(if (open == kind) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = if (open == kind) "Hide" else "Show", tint = colors.textSecondary)
            }
            if (open == kind) {
                for (part in of) {
                    Column(Modifier.fillMaxWidth().padding(start = 28.dp, end = 16.dp, top = 2.dp, bottom = 8.dp)) {
                        Text(part.name, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, maxLines = 2, overflow = TextOverflow.StartEllipsis)
                        val tags = listOfNotNull(
                            "opens from the launcher".takeIf { part.launcher },
                            "open to other apps".takeIf { part.exported && !part.launcher },
                            part.permission?.let { "needs ${it.substringAfterLast('.')}" },
                        )
                        if (tags.isNotEmpty()) {
                            Text(tags.joinToString("  ·  "), style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ApkFact(label: String, value: String, mono: Boolean = false) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = LocalSkin.current.colors.textSecondary)
        Text(value, style = if (mono) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium, fontFamily = if (mono) FontFamily.Monospace else null)
    }
}

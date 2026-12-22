package app.strata.shell

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.strata.skin.LocalSkin
import app.strata.skin.skinCard
import app.strata.tools.ToolScaffold

/** One piece of other people's work that Strata is built with, and the terms it comes under. */
private class Credit(val name: String, val what: String, val licence: String, val url: String)

private val STRATA = listOf(
    Credit("Strata", "This app", "GPL-3.0", "https://www.gnu.org/licenses/gpl-3.0.html"),
)

// Each licence was read from the library's published POM, or from its own README where the POM says nothing.
private val LIBRARIES = listOf(
    Credit("Android Jetpack and Jetpack Compose", "Google: the app's screens, Material 3, icons", "Apache-2.0", "https://developer.android.com/jetpack"),
    Credit("Kotlin, kotlinx.coroutines, kotlinx.serialization", "JetBrains", "Apache-2.0", "https://kotlinlang.org"),
    Credit("libsu", "John Wu: running Strata's helper as root", "Apache-2.0", "https://github.com/topjohnwu/libsu"),
    Credit("Shizuku API", "Rikka: running Strata's helper through Shizuku", "MIT", "https://github.com/RikkaApps/Shizuku-API"),
    Credit("libadb-android", "Muntashir Al-Islam: wireless debugging", "Apache-2.0 (dual-licensed with GPL-3.0-or-later)", "https://github.com/MuntashirAkon/libadb-android"),
    Credit("sun-security-android", "Muntashir Al-Islam, from OpenJDK", "GPL-2.0 with the Classpath Exception", "https://github.com/MuntashirAkon/sun-security-android"),
    Credit("Conscrypt", "Google: TLS for wireless debugging", "Apache-2.0", "https://github.com/google/conscrypt"),
    Credit("Backdrop", "Kyant: the glass look", "Apache-2.0", "https://github.com/Kyant0/AndroidLiquidGlass"),
    Credit("ZXing", "QR codes", "Apache-2.0", "https://github.com/zxing/zxing"),
    Credit("Zip4j", "Srikanth Reddy Lingala: zip files and passwords", "Apache-2.0", "https://github.com/srikanth-lingala/zip4j"),
    Credit("Apache Commons Compress", "tar, 7z and other archives", "Apache-2.0", "https://commons.apache.org/proper/commons-compress/"),
    Credit("zstd-jni", "Luben Karavelov: Zstandard", "BSD-2-Clause", "https://github.com/luben/zstd-jni"),
    Credit("XZ for Java", "Tukaani: xz and lzma", "Public domain (0BSD)", "https://tukaani.org/xz/java.html"),
    Credit("unrar5j", "RAR archives", "Apache-2.0", "https://github.com/realburst/unrar5j"),
    Credit("Apache Commons Net", "FTP", "Apache-2.0", "https://commons.apache.org/proper/commons-net/"),
    Credit("SSHJ", "Hierynomus: SFTP", "Apache-2.0", "https://github.com/hierynomus/sshj"),
    Credit("SMBJ", "Hierynomus: Windows shares", "Apache-2.0", "https://github.com/hierynomus/smbj"),
    Credit("libaums", "Magnus Jahnen: USB drives read by Strata itself", "Apache-2.0", "https://github.com/magnusja/libaums"),
    Credit("go-mega", "Sarath Lakshman: how MEGA is spoken to", "MIT", "https://github.com/t3rm1n4l/go-mega"),
    Credit("dcerpc", "Rapid7: listing Windows shares", "BSD-3-Clause", "https://github.com/rapid7/smbj-rpc"),
    Credit("OkHttp", "Square: WebDAV and cloud storage", "Apache-2.0", "https://square.github.io/okhttp/"),
    Credit("Apache FtpServer", "Sharing files over FTP", "Apache-2.0", "https://mina.apache.org/ftpserver-project/"),
    Credit("Apache MINA SSHD", "Sharing files over SFTP", "Apache-2.0", "https://mina.apache.org/sshd-project/"),
    Credit("Bouncy Castle", "Keys and signatures", "Bouncy Castle Licence (MIT)", "https://www.bouncycastle.org/licence.html"),
    Credit("PdfBox-Android", "Tom Roush: joining PDFs and their text", "Apache-2.0", "https://github.com/TomRoush/PdfBox-Android"),
    Credit("apksig", "Google: checking and signing APKs", "Apache-2.0", "https://android.googlesource.com/platform/tools/apksig"),
    Credit("SLF4J", "Logging stub", "MIT", "https://www.slf4j.org"),
    Credit("Google Play services sign-in", "Google: Google Drive sign-in", "Android SDK licence", "https://developer.android.com/studio/terms"),
)

// From assets/iconpacks/CREDITS.md, where the licence texts sit beside the pictures.
private val ICONS = listOf(
    Credit("WhiteSur icon theme", "Vince Liuice: the Big Sur pack", "GPL-3.0", "https://github.com/vinceliuice/WhiteSur-icon-theme"),
    Credit("Fluent icon theme", "Vince Liuice: Eleven's file types", "GPL-3.0", "https://github.com/vinceliuice/Fluent-icon-theme"),
    Credit("Fluent Emoji", "Microsoft: Eleven's 3D folders", "MIT", "https://github.com/microsoft/fluentui-emoji"),
    Credit("Fluent UI System Icons", "Microsoft: Eleven's buttons", "MIT", "https://github.com/microsoft/fluentui-system-icons"),
    Credit("Yaru", "The Ubuntu community", "CC BY-SA 4.0", "https://github.com/ubuntu/yaru"),
    Credit("Papirus icon theme", "Papirus Development Team", "GPL-3.0", "https://github.com/PapirusDevelopmentTeam/papirus-icon-theme"),
    Credit("Material Icon Theme", "Philipp Kief and Material Extensions", "MIT", "https://github.com/material-extensions/vscode-material-icon-theme"),
    Credit("Material Symbols", "Google", "Apache-2.0", "https://github.com/google/material-design-icons"),
)

private val FONTS = listOf(
    Credit(
        "Atkinson Hyperlegible, Google Sans Flex, Inter, Jost, Lexend, Literata, Lora, Manrope, Newsreader, Nunito Sans, Poppins, Vollkorn",
        "Their designers, through Google Fonts",
        "SIL Open Font License 1.1",
        "https://openfontlicense.org",
    ),
)

/** Settings › Open-source licences: everything Strata is built with, and under what terms. */
@Composable
fun LicencesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val colors = LocalSkin.current.colors
    ToolScaffold(title = "Open-source licences", onBack = onBack) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for ((heading, credits) in listOf("Strata" to STRATA, "Libraries" to LIBRARIES, "Icon sets" to ICONS, "Fonts" to FONTS)) {
                item(key = heading) {
                    Text(
                        heading,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.accent,
                        modifier = Modifier.padding(top = 12.dp, bottom = 2.dp),
                    )
                }
                items(credits, key = { heading + it.name }) { c ->
                    Column(
                        Modifier.fillMaxWidth().skinCard()
                            .clickable { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(c.url))) } }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        Text(c.name, style = MaterialTheme.typography.bodyLarge, color = colors.text)
                        Text(c.what, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                        Text(c.licence, style = MaterialTheme.typography.labelMedium, color = colors.accent, modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }
            item { Text("Tap one to open its page.", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, modifier = Modifier.padding(vertical = 16.dp)) }
        }
    }
}

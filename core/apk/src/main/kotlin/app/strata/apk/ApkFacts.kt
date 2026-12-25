package app.strata.apk

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipFile

/** An activity, service, receiver or provider an app declares. */
class Component(
    val kind: Kind,
    /** The full class name. */
    val name: String,
    /** Other apps can start or reach it. */
    val exported: Boolean,
    /** The permission another app must hold to use it, if any. */
    val permission: String?,
    /** What it answers to: the actions of its intent filters. */
    val actions: List<String>,
) {
    enum class Kind(val label: String, val tag: String) {
        ACTIVITY("Screens", "activity"), SERVICE("Services", "service"),
        RECEIVER("Receivers", "receiver"), PROVIDER("Providers", "provider"),
    }

    /** It is the screen the launcher opens. */
    val launcher get() = "android.intent.action.MAIN" in actions
}

/** What the manifest says, in the terms the app's screens use. */
class ManifestFacts(
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val minSdk: Int,
    val targetSdk: Int,
    /** The label as written: text, or a reference like "@string/app_name". */
    val label: String,
    val permissions: List<String>,
    val components: List<Component>,
    val debuggable: Boolean,
    /** False only when the app says no; Android's default is yes. */
    val allowBackup: Boolean,
    val cleartextTraffic: Boolean,
    val testOnly: Boolean,
    /** Hardware and software the app says it must have. */
    val requiredFeatures: List<String>,
    /** Set when this APK is one part of an app delivered in pieces. */
    val split: String?,
) {
    companion object {
        fun from(root: XmlElement): ManifestFacts {
            val pack = root.attr("package").orEmpty()
            val app = root.all("application").firstOrNull()
            val sdk = root.all("uses-sdk").firstOrNull()
            fun full(name: String) = when {
                name.startsWith(".") -> pack + name
                '.' !in name && name.isNotEmpty() -> "$pack.$name"
                else -> name
            }
            val components = app?.children.orEmpty().mapNotNull { element ->
                val kind = Component.Kind.entries.firstOrNull { it.tag == element.name || (it == Component.Kind.ACTIVITY && element.name == "activity-alias") }
                    ?: return@mapNotNull null
                val filters = element.all("intent-filter")
                Component(
                    kind = kind,
                    name = full(element.attr("name").orEmpty()),
                    // With no word either way, an old app's component is open exactly when it has a filter.
                    exported = element.attr("exported")?.let { it == "true" } ?: filters.isNotEmpty(),
                    permission = element.attr("permission") ?: element.attr("readPermission"),
                    actions = filters.flatMap { f -> f.all("action").mapNotNull { it.attr("name") } }.distinct(),
                )
            }
            return ManifestFacts(
                packageName = pack,
                versionName = root.attr("versionName").orEmpty(),
                versionCode = (root.attr("versionCode")?.toLongOrNull() ?: 0L) or ((root.attr("versionCodeMajor")?.toLongOrNull() ?: 0L) shl 32),
                minSdk = sdk?.attr("minSdkVersion")?.toIntOrNull() ?: 1,
                targetSdk = sdk?.attr("targetSdkVersion")?.toIntOrNull() ?: sdk?.attr("minSdkVersion")?.toIntOrNull() ?: 1,
                label = app?.attr("label").orEmpty(),
                permissions = (root.all("uses-permission") + root.all("uses-permission-sdk-23")).mapNotNull { it.attr("name") }.distinct(),
                components = components,
                debuggable = app?.attr("debuggable") == "true",
                allowBackup = app?.attr("allowBackup") != "false",
                cleartextTraffic = app?.attr("usesCleartextTraffic") == "true",
                testOnly = app?.attr("testOnly") == "true",
                requiredFeatures = root.all("uses-feature").filter { it.attr("required") != "false" }.mapNotNull { it.attr("name") },
                split = root.attr("split"),
            )
        }
    }
}

/** A share of an APK's size: what kind of thing it is, how many files, and their packed size. */
class ContentGroup(val label: String, val files: Int, val bytes: Long)

/** How the APK is signed, as far as its structure shows. This reads which schemes are present; it does not check them. */
class SigningSchemes(val v1: Boolean, val v2: Boolean, val v3: Boolean, val v31: Boolean) {
    val any get() = v1 || v2 || v3 || v31
    val names: List<String> get() = listOfNotNull("v1 (JAR)".takeIf { v1 }, "v2".takeIf { v2 }, "v3".takeIf { v3 }, "v3.1".takeIf { v31 })
}

/** Everything read from the APK file itself, without installing or running anything. */
class ApkFacts(
    val manifest: ManifestFacts?,
    /** The decoded manifest as XML text, or null when there is none or it could not be read. */
    val manifestXml: String?,
    val resources: ResourceTable?,
    /** Processor kinds it carries native code for ("arm64-v8a"); empty means it runs on any. */
    val abis: List<String>,
    val dexFiles: Int,
    /** Methods referenced across its code files. One file holds at most 65,536. */
    val methods: Int,
    val groups: List<ContentGroup>,
    val packedBytes: Long,
    val unpackedBytes: Long,
    val signing: SigningSchemes,
    /** Toolkits the app is built with, recognised by the files they bring. */
    val madeWith: List<String>,
    /** Protection or packing wrapped around the app's code, recognised the same way. */
    val protection: List<String>,
) {
    /** The app's name: the manifest's label, looked up in the resources when it is a reference. */
    val label: String get() = manifest?.label?.let { resources?.resolve(it) ?: it }.orEmpty()

    companion object {
        fun read(file: File): ApkFacts = ZipFile(file).use { zip ->
            val entries = zip.entries().asSequence().filter { !it.isDirectory }.toList()
            fun bytes(name: String, most: Int): ByteArray? = zip.getEntry(name)?.takeIf { it.size in 0..most }?.let { e ->
                runCatching { zip.getInputStream(e).use { it.readBytes() } }.getOrNull()
            }
            val table = bytes("resources.arsc", 64 shl 20)?.let { runCatching { ResourceTable.parse(it) }.getOrNull() }
            val root = bytes("AndroidManifest.xml", 8 shl 20)?.let { data -> runCatching { Axml.parse(data) { table?.name(it) } }.getOrNull() }
            val names = entries.map { it.name }
            var methods = 0
            var dex = 0
            for (entry in entries) {
                if (!entry.name.matches(Regex("classes\\d*\\.dex"))) continue
                dex++
                // A code file's header says how many methods it refers to, at byte 88.
                runCatching {
                    zip.getInputStream(entry).use { stream ->
                        // readNBytes(96) is only there from Android 13.
                        val head = ByteArray(92)
                        var got = 0
                        while (got < head.size) got += stream.read(head, got, head.size - got).also { if (it < 0) return@use }
                        methods += ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN).getInt(88)
                    }
                }
            }
            val grouped = entries.groupBy { groupOf(it.name) }
            ApkFacts(
                manifest = root?.let { runCatching { ManifestFacts.from(it) }.getOrNull() },
                manifestXml = root?.let { Axml.text(it) },
                resources = table,
                abis = names.filter { it.startsWith("lib/") }.mapNotNull { it.split('/').getOrNull(1) }.distinct().sorted(),
                dexFiles = dex,
                methods = methods,
                groups = GROUPS.mapNotNull { label -> grouped[label]?.let { ContentGroup(label, it.size, it.sumOf { e -> e.compressedSize.coerceAtLeast(0) }) } },
                packedBytes = file.length(),
                unpackedBytes = entries.sumOf { it.size.coerceAtLeast(0) },
                signing = signing(file, names),
                madeWith = Recognise.madeWith(names),
                protection = Recognise.protection(names),
            )
        }

        private val GROUPS = listOf("Code", "Native libraries", "Resources", "Assets", "Signature", "Other")

        internal fun groupOf(name: String): String = when {
            name.endsWith(".dex") && '/' !in name -> "Code"
            name.startsWith("lib/") -> "Native libraries"
            name.startsWith("res/") || name == "resources.arsc" || name == "AndroidManifest.xml" -> "Resources"
            name.startsWith("assets/") -> "Assets"
            name.startsWith("META-INF/") && (name.endsWith(".SF") || name.endsWith(".RSA") || name.endsWith(".DSA") || name.endsWith(".EC") || name.endsWith("MANIFEST.MF")) -> "Signature"
            else -> "Other"
        }

        /** Which signing schemes the file carries: v1 by its META-INF files, the rest by the block before the zip's index. */
        internal fun signing(file: File, names: List<String>): SigningSchemes {
            val v1 = names.any { it.startsWith("META-INF/") && it.endsWith(".SF") } &&
                names.any { it.startsWith("META-INF/") && (it.endsWith(".RSA") || it.endsWith(".DSA") || it.endsWith(".EC")) }
            val ids = runCatching { signingBlockIds(file) }.getOrDefault(emptySet())
            return SigningSchemes(v1, 0x7109871a in ids, 0xf05368c0.toInt() in ids, 0x1b93ad61 in ids)
        }

        private fun signingBlockIds(file: File): Set<Int> = RandomAccessFile(file, "r").use { raf ->
            val length = raf.length()
            // The zip's closing record is in the last 64 kB; it says where the index starts.
            val tail = ByteArray(minOf(length, 65_557L).toInt())
            raf.seek(length - tail.size)
            raf.readFully(tail)
            val t = ByteBuffer.wrap(tail).order(ByteOrder.LITTLE_ENDIAN)
            var eocd = -1
            for (i in tail.size - 22 downTo 0) if (t.getInt(i) == 0x06054b50) { eocd = i; break }
            if (eocd < 0) return emptySet()
            val index = t.getInt(eocd + 16).toLong() and 0xFFFFFFFFL
            if (index < 32) return emptySet()
            // Just before the index: the block's size, then the words that mark it.
            val foot = ByteArray(24)
            raf.seek(index - 24)
            raf.readFully(foot)
            if (String(foot, 8, 16, Charsets.US_ASCII) != "APK Sig Block 42") return emptySet()
            val size = ByteBuffer.wrap(foot).order(ByteOrder.LITTLE_ENDIAN).getLong(0)
            if (size < 24 || size > 64L shl 20 || index - size - 8 < 0) return emptySet()
            val block = ByteArray((size - 24).toInt())
            raf.seek(index - size)
            raf.readFully(block)
            val b = ByteBuffer.wrap(block).order(ByteOrder.LITTLE_ENDIAN)
            val ids = HashSet<Int>()
            var at = 0
            while (at + 12 <= block.size) {
                val pair = b.getLong(at)
                if (pair < 4 || at + 8 + pair > block.size) break
                ids.add(b.getInt(at + 8))
                at += 8 + pair.toInt()
            }
            ids
        }
    }
}

/** Recognising what an app is built with, and what is wrapped around it, from the files it carries. */
internal object Recognise {
    private fun libs(names: List<String>) = names.filter { it.startsWith("lib/") }.map { it.substringAfterLast('/') }.toSet()

    fun madeWith(names: List<String>): List<String> {
        val libs = libs(names)
        return listOfNotNull(
            "Flutter".takeIf { "libflutter.so" in libs },
            "React Native".takeIf { "libreactnativejni.so" in libs || "libreactnative.so" in libs || names.any { it == "assets/index.android.bundle" } },
            "Unity".takeIf { "libunity.so" in libs },
            "Unreal Engine".takeIf { libs.any { it.startsWith("libUE4") || it == "libUnreal.so" } },
            "Xamarin or .NET".takeIf { "libmonodroid.so" in libs || "libmonosgen-2.0.so" in libs },
            "Cordova or a web wrapper".takeIf { names.any { it == "assets/www/index.html" || it == "assets/public/index.html" } },
            "Godot".takeIf { "libgodot_android.so" in libs },
            "Kotlin".takeIf { names.any { it.startsWith("kotlin/") || it == "META-INF/kotlin-stdlib.kotlin_module" } },
            "Jetpack Compose".takeIf { names.any { it.startsWith("META-INF/androidx.compose.") } },
        )
    }

    /** Each packer leaves its own library or folder behind; the names are the vendors' own and well known. */
    private val packers = listOf(
        "360 Jiagu" to setOf("libjiagu.so", "libjiagu_art.so", "libjiagu_x86.so", "libprotectClass.so"),
        "Tencent Legu" to setOf("libshella-2.8.so", "libshellx-2.8.so", "libtup.so", "liblegudb.so", "libshell-super.2019.so"),
        "Bangcle" to setOf("libsecexe.so", "libsecmain.so", "libSecShell.so", "libDexHelper.so", "libDexHelper-x86.so"),
        "Baidu" to setOf("libbaiduprotect.so", "libbaiduprotect_x86.so"),
        "Ijiami" to setOf("libexec.so", "libexecmain.so", "ijiami.dat"),
        "NetEase" to setOf("libnesec.so"),
        "Alibaba" to setOf("libmobisec.so", "libsgmain.so", "libaliutils.so"),
        "Play Integrity protection (pairip)" to setOf("libpairipcore.so"),
        "AppSealing" to setOf("libcovault-appsec.so"),
        "DexProtector" to setOf("libdexprotector.so", "libdpboot.so"),
        "Promon Shield" to setOf("libshield.so"),
        "APKProtect" to setOf("libAPKProtect.so"),
    )

    fun protection(names: List<String>): List<String> {
        val libs = libs(names) + names.filter { it.startsWith("assets/") }.map { it.substringAfterLast('/') }
        return packers.filter { (_, marks) -> marks.any { it in libs } }.map { it.first }
    }
}

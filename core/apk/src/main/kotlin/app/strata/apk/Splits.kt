package app.strata.apk

import java.io.File
import java.util.zip.ZipFile

/** What a part of a split app is for. */
enum class SplitKind(val label: String) {
    BASE("Main app"),
    ABI("Processor"),
    DENSITY("Screen size"),
    LANGUAGE("Language"),
    FEATURE("Feature"),
}

/**
 * One APK file of an app that comes in parts. [split] is the part's own name from its manifest
 * (`config.arm64_v8a`, `config.xxhdpi`, `config.de`, `feature_camera`), or empty for the main part.
 */
class SplitPart(val fileName: String, val split: String, val bytes: Long) {
    /** The part's name without `config.`, such as `arm64_v8a`, `xxhdpi` or `de`. */
    val value: String = split.substringAfter("config.", split)
    val kind: SplitKind = Splits.kindOf(split)
    /** A part for features is often itself configured (`feature.config.xxhdpi`): what it adds to. */
    override fun toString() = "$fileName ($kind $value)"
}

/** The phone a split app is chosen for. */
class SplitDevice(
    /** Processor kinds, the phone's preferred first (Build.SUPPORTED_ABIS). */
    val abis: List<String>,
    /** Screen density in dots per inch. */
    val dpi: Int,
    /** Language codes the person has chosen, first first, such as `en`, `hi`. */
    val languages: List<String>,
)

/** Which parts to install, and why each one left out was left out. */
class SplitChoice(val install: List<SplitPart>, val leftOut: List<Pair<SplitPart, String>>, val problem: String?)

/**
 * Sorts the parts of a split app (from .apks, .xapk or .apkm bundles) and picks those this phone
 * needs, as the Play Store would: the main part, every feature part, the best processor part,
 * the screen-size part nearest the screen, and the parts for the person's languages.
 */
object Splits {
    private val ABIS = setOf("armeabi", "armeabi_v7a", "arm64_v8a", "x86", "x86_64", "mips", "mips64", "riscv64")
    private val DENSITIES = mapOf(
        "ldpi" to 120, "mdpi" to 160, "tvdpi" to 213, "hdpi" to 240, "xhdpi" to 320, "xxhdpi" to 480, "xxxhdpi" to 640,
    )

    internal fun kindOf(split: String): SplitKind {
        if (split.isEmpty()) return SplitKind.BASE
        // A feature's own config parts (`camera.config.xxhdpi`) are sorted by their config.
        val config = split.substringAfterLast("config.", "")
        if (config.isEmpty()) return SplitKind.FEATURE
        return when {
            config in ABIS -> SplitKind.ABI
            config in DENSITIES -> SplitKind.DENSITY
            Regex("[a-z]{2,3}(_[A-Za-z0-9]+)?").matches(config) -> SplitKind.LANGUAGE
            else -> SplitKind.FEATURE
        }
    }

    /** The part's name read from its manifest, or guessed from the file name when that fails. */
    fun read(file: File): SplitPart {
        val fromManifest = runCatching {
            ZipFile(file).use { zip ->
                val entry = zip.getEntry("AndroidManifest.xml") ?: return@use null
                val root = zip.getInputStream(entry).use { Axml.parse(it.readBytes()) } ?: return@use null
                root.attributes.firstOrNull { it.first == "split" }?.second.orEmpty()
            }
        }.getOrNull()
        return SplitPart(file.name, fromManifest ?: fromName(file.name), file.length())
    }

    internal fun fromName(name: String): String {
        val stem = name.removeSuffix(".apk").removeSuffix(".APK")
        return when {
            stem.equals("base", true) || stem.endsWith("base-master") -> ""
            stem.startsWith("split_config.") -> stem.removePrefix("split_")
            stem.startsWith("config.") -> stem
            stem.startsWith("split_") -> stem.removePrefix("split_")
            else -> ""
        }
    }

    fun choose(parts: List<SplitPart>, device: SplitDevice): SplitChoice {
        val install = ArrayList<SplitPart>()
        val out = ArrayList<Pair<SplitPart, String>>()
        val bases = parts.filter { it.kind == SplitKind.BASE }
        if (bases.isEmpty()) return SplitChoice(emptyList(), parts.map { it to "" }, "The main part of the app (base.apk) is missing")
        // More than one part without a split name: the largest is the app, the rest are probably other things.
        val base = bases.maxBy { it.bytes }
        install += base
        bases.filter { it !== base }.forEach { out += it to "A second main part; the larger one is used" }

        // Every feature part, and a feature's own config parts follow the same rules as the app's.
        parts.filter { it.kind == SplitKind.FEATURE }.forEach { install += it }

        // Config parts are chosen per owner: the app itself, or each feature.
        val configs = parts.filter { it.kind == SplitKind.ABI || it.kind == SplitKind.DENSITY || it.kind == SplitKind.LANGUAGE }
        for ((_, group) in configs.groupBy { it.split.substringBefore("config.") }) {
            val abis = group.filter { it.kind == SplitKind.ABI }
            if (abis.isNotEmpty()) {
                val pick = device.abis.map { it.replace('-', '_') }.firstNotNullOfOrNull { abi -> abis.firstOrNull { it.value == abi } }
                if (pick == null) {
                    abis.forEach { out += it to "Not for this phone's processor" }
                    return SplitChoice(install, out, "None of the processor parts (${abis.joinToString { it.value.replace('_', '-') }}) fits this phone")
                }
                install += pick
                abis.filter { it !== pick }.forEach { out += it to "For another processor" }
            }
            val screens = group.filter { it.kind == SplitKind.DENSITY }
            if (screens.isNotEmpty()) {
                // The nearest size at or above the screen, else the largest below it.
                val ranked = screens.sortedBy { DENSITIES.getValue(it.value) }
                val pick = ranked.firstOrNull { DENSITIES.getValue(it.value) >= device.dpi } ?: ranked.last()
                install += pick
                screens.filter { it !== pick }.forEach { out += it to "For another screen size" }
            }
            val languages = group.filter { it.kind == SplitKind.LANGUAGE }
            if (languages.isNotEmpty()) {
                val wanted = device.languages.map { it.substringBefore('-').substringBefore('_').lowercase() }.toSet()
                val chosen = languages.filter { it.value.substringBefore('_').lowercase() in wanted }
                // With none of the person's languages there, English keeps the app readable.
                val keep = chosen.ifEmpty { languages.filter { it.value.substringBefore('_') == "en" } }
                install += keep
                languages.filter { it !in keep }.forEach { out += it to "Another language" }
            }
        }
        return SplitChoice(install, out, null)
    }
}

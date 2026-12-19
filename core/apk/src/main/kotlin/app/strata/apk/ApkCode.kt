package app.strata.apk

import java.io.File
import java.util.zip.ZipFile

/** A native library an APK carries, for one processor type. */
class NativeLib(val abi: String, val name: String, val bytes: Long)

/** What is in an app's code: its classes, the trackers among them and its native libraries. */
class ApkCode(
    val classes: List<DexClass>,
    /** Code files that could not be read, such as ones a packer has scrambled. */
    val unreadable: List<String>,
    val trackers: List<TrackerHit>,
    val libraries: List<NativeLib>,
) {
    /** The classes by package, packages in name order. The app's own code has no package only when obfuscated. */
    val packages: Map<String, List<DexClass>> by lazy {
        classes.groupBy { it.packageName }.toSortedMap().mapValues { (_, list) -> list.sortedBy { it.simpleName } }
    }

    companion object {
        /** Reads every classesN.dex in [file], each up to [mostBytes] (a bigger one is counted unreadable). */
        fun read(file: File, mostBytes: Long = 96L shl 20): ApkCode = ZipFile(file).use { zip ->
            val entries = zip.entries().asSequence().filter { !it.isDirectory }.toList()
            val classes = ArrayList<DexClass>()
            val unreadable = ArrayList<String>()
            for (entry in entries.filter { it.name.matches(Regex("classes\\d*\\.dex")) }.sortedWith(compareBy({ it.name.length }, { it.name }))) {
                val read = runCatching {
                    require(entry.size in 0..mostBytes) { "too big" }
                    Dex.classes(zip.getInputStream(entry).use { it.readBytes() })
                }
                read.onSuccess { classes += it }.onFailure { unreadable += entry.name }
            }
            ApkCode(classes, unreadable, Trackers.find(classes.map { it.name }), librariesIn(entries))
        }

        /** Only the native libraries in [file], without reading its code. */
        fun libraries(file: File): List<NativeLib> = ZipFile(file).use { zip -> librariesIn(zip.entries().asSequence().filter { !it.isDirectory }.toList()) }

        private fun librariesIn(entries: List<java.util.zip.ZipEntry>): List<NativeLib> =
            entries.filter { it.name.startsWith("lib/") && it.name.count { c -> c == '/' } == 2 }.map {
                NativeLib(it.name.split('/')[1], it.name.substringAfterLast('/'), it.size.coerceAtLeast(0))
            }.sortedWith(compareBy({ it.abi }, { it.name }))
    }
}

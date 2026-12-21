package app.strata.vfs

/** One line of the mount table: where a drive is attached, what it is, and whether it can be written. */
data class Mount(val point: String, val device: String, val type: String, val readOnly: Boolean) {
    /** "/system · ext4 · read-only", for Properties. */
    val summary: String get() = "$point · $type · ${if (readOnly) "read-only" else "writable"}"
}

/** Reads the phone's mount table (/proc/mounts) and finds which mount a path lives on. */
object MountTable {
    /** Parses lines of /proc/mounts: "device point type options …". Octal escapes such as \040 are spaces. */
    fun parse(text: String): List<Mount> = text.lineSequence().mapNotNull { line ->
        val parts = line.trim().split(Regex("\\s+"))
        if (parts.size < 4) return@mapNotNull null
        fun unescape(s: String) = s.replace(Regex("\\\\([0-7]{3})")) { it.groupValues[1].toInt(8).toChar().toString() }
        Mount(unescape(parts[1]), parts[0], parts[2], parts[3].split(',').contains("ro"))
    }.toList()

    /** The mount [path] lives on: the longest mount point it sits under. Later lines cover earlier ones. */
    fun of(path: String, mounts: List<Mount>): Mount? {
        val clean = path.trimEnd('/').ifEmpty { "/" }
        return mounts.withIndex()
            .filter { (_, m) -> m.point == "/" || clean == m.point || clean.startsWith(m.point.trimEnd('/') + "/") }
            .maxWithOrNull(compareBy<IndexedValue<Mount>> { it.value.point.length }.thenBy { it.index })
            ?.value
    }

}

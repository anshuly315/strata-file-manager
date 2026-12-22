package app.strata.vfs

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.security.MessageDigest
import java.util.zip.CRC32

/** Writes and checks the small text files that carry the checksums of other files (.sha256, .md5, .sfv and the like). */
object ChecksumFiles {
    class Line(val name: String, val hash: String)

    /** How a check went. [wrong] and [missing] are names as the checksum file gives them. */
    class Report(val good: Int, val wrong: List<String>, val missing: List<String>) {
        val total get() = good + wrong.size + missing.size
        val allGood get() = wrong.isEmpty() && missing.isEmpty()
    }

    private val ENDINGS = setOf("md5", "sha1", "sha256", "sha512", "sfv")

    fun isOne(name: String): Boolean = name.substringAfterLast('.', "").lowercase() in ENDINGS || name.uppercase() in setOf("SHA256SUMS", "SHA1SUMS", "SHA512SUMS", "MD5SUMS")

    private fun kind(hash: String): String? = when (hash.length) { 8 -> "CRC32"; 32 -> "MD5"; 40 -> "SHA-1"; 64 -> "SHA-256"; 128 -> "SHA-512"; else -> null }

    private val PLAIN = Regex("^\\\\?([0-9a-fA-F]{32,128})[ \\t]+\\*?(.+)$")
    private val TAGGED = Regex("^[A-Za-z0-9-]+ ?\\((.+)\\) ?= ?([0-9a-fA-F]+)$")
    private val SFV = Regex("^(.+?)[ \\t]+([0-9a-fA-F]{8})$")
    private val ALONE = Regex("^[0-9a-fA-F]{32,128}$")

    /** Reads the lines of a checksum file called [file]. A file holding only a hash is about the file it is named after. */
    fun parse(text: String, file: String): List<Line> {
        val sfv = file.lowercase().endsWith(".sfv")
        return text.removePrefix("\uFEFF").lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith(";") && !it.startsWith("#") }.mapNotNull { line ->
            val found = when {
                sfv -> SFV.find(line)?.let { Line(it.groupValues[1], it.groupValues[2]) }
                ALONE.matches(line) -> Line(file.substringBeforeLast('.'), line)
                else -> TAGGED.find(line)?.let { Line(it.groupValues[1], it.groupValues[2]) } ?: PLAIN.find(line)?.let { Line(it.groupValues[2], it.groupValues[1]) }
            }
            found?.takeIf { kind(it.hash) != null }?.let { Line(it.name.replace('\\', '/').removePrefix("./"), it.hash.lowercase()) }
        }
    }

    private suspend fun hash(fs: FileSystem, path: String, kind: String, onRead: (Int) -> Unit): String {
        val job = currentCoroutineContext()
        val buffer = ByteArray(256 * 1024)
        val crc = CRC32()
        val digest = if (kind == "CRC32") null else MessageDigest.getInstance(kind)
        fs.openInput(path).use { input ->
            while (true) {
                job.ensureActive()
                val n = input.read(buffer)
                if (n < 0) break
                if (digest != null) digest.update(buffer, 0, n) else crc.update(buffer, 0, n)
                onRead(n)
            }
        }
        return digest?.digest()?.joinToString("") { "%02x".format(it) } ?: "%08x".format(crc.value)
    }

    private suspend fun walk(fs: FileSystem, path: String, name: String, out: MutableList<Pair<String, FileEntry>>) {
        val entry = fs.stat(path) ?: return
        if (entry.isDirectory) fs.list(path).sortedBy { it.name }.forEach { walk(fs, it.path, "$name/${it.name}", out) } else out += name to entry
    }

    /** The SHA-256 of [sources] and everything in them, as `sha256sum` writes them, with names as seen from their folder. */
    suspend fun make(fs: FileSystem, sources: List<String>, onProgress: (Progress) -> Unit = {}): String {
        val files = ArrayList<Pair<String, FileEntry>>()
        sources.forEach { walk(fs, it, Paths.name(it), files) }
        if (files.isEmpty()) throw FileSystemException("There are no files to work out checksums for")
        val total = files.sumOf { it.second.size }
        var read = 0L
        val out = StringBuilder()
        files.forEachIndexed { i, (name, entry) ->
            val hash = hash(fs, entry.path, "SHA-256") { read += it; onProgress(Progress(i, files.size, read, total, entry.name)) }
            out.append(hash).append("  ").append(name).append('\n')
        }
        return out.toString()
    }

    /** Checks the files that the checksum file at [path] is about, which are looked for beside it. */
    suspend fun check(fs: FileSystem, path: String, onProgress: (Progress) -> Unit = {}): Report {
        val text = fs.openInput(path).use { TextFiles.readAll(it, 8 shl 20) }.decodeToString()
        val lines = parse(text, Paths.name(path))
        if (lines.isEmpty()) throw FileSystemException("There are no checksums in ${Paths.name(path)}")
        val folder = Paths.parent(path) ?: "/"
        val wrong = ArrayList<String>()
        val missing = ArrayList<String>()
        var good = 0
        val entries = lines.map { line ->
            // Only files at or under the checksum file's own folder are looked at.
            val at = Paths.normalize("$folder/${line.name}")
            line to if (line.name.startsWith("/") || !Paths.isInside(at, folder)) null else fs.stat(at)?.takeIf { !it.isDirectory }
        }
        val total = entries.sumOf { it.second?.size ?: 0 }
        var read = 0L
        entries.forEachIndexed { i, (line, entry) ->
            if (entry == null) missing += line.name
            else if (hash(fs, entry.path, kind(line.hash)!!) { read += it; onProgress(Progress(i, entries.size, read, total, entry.name)) } == line.hash) good++
            else wrong += line.name
        }
        return Report(good, wrong, missing)
    }
}

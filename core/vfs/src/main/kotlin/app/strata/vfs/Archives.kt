package app.strata.vfs

import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.zip.ZipFile
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import java.io.ByteArrayInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ArchiveException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** The archive, or the file wanted from it, is protected and no password was given. */
class PasswordNeededException(name: String) : Exception("$name is protected by a password")

/** What an archive holds, as folder listings. Paths start at "/" for the top of the archive. */
class ArchiveListing(
    val children: Map<String, List<FileEntry>>,
    val fileCount: Int,
    val totalBytes: Long,
    /** True if files in it are protected by a password. Their names can be listed without it. */
    val locked: Boolean = false,
) {
    fun list(path: String): List<FileEntry> = children[Paths.normalize(path)].orEmpty()
}

/**
 * Reads zip, 7z, rar, tar, ar (.deb), cpio and ISO 9660 disc images, and files packed with gzip, bzip2, xz, zstd or lz4;
 * zip, 7z and tar archives split into numbered parts or WinZip sets open without joining them first.
 * Writes zip (plain zips on every core), 7z, tar.gz, tar.xz and tar.zst, and converts between them.
 * Password-protected zips (AES and the old zip encryption) and 7z archives open with their password,
 * and zips can be written protected with AES-256.
 */
object Archives {
    enum class Format { ZIP, SEVEN_Z, TAR, TAR_GZ, TAR_BZ2, TAR_XZ, TAR_ZST, TAR_LZ4, GZ, BZ2, XZ, ZST, LZ4, RAR, AR, CPIO, ISO }

    /** Formats that pack a single file, with no names or folders inside. */
    private val SINGLE = setOf(Format.GZ, Format.BZ2, Format.XZ, Format.ZST, Format.LZ4)

    /**
     * The files an archive is spread over, in order: its numbered parts (".001", ".002", ...) or a WinZip
     * set (".z01", ".z02", ..., then the ".zip" itself). Null when the archive is one file.
     */
    fun partsOf(file: File): List<File>? {
        val name = file.name
        val dir = file.absoluteFile.parentFile ?: return null
        if (name.endsWith(".001")) {
            val stem = name.dropLast(3)
            return generateSequence(1) { it + 1 }.map { File(dir, stem + it.toString().padStart(3, '0')) }.takeWhile { it.isFile }.toList()
        }
        if (name.lowercase().endsWith(".zip")) {
            val stem = name.dropLast(4)
            val first = File(dir, "$stem.z01")
            if (!first.isFile) return null
            val pieces = generateSequence(1) { it + 1 }.map { File(dir, "$stem.z" + it.toString().padStart(2, '0')) }.takeWhile { it.isFile }.toList()
            return pieces + file
        }
        return null
    }

    /** The archive as one channel, its parts joined end to end when it has them. */
    private fun channel(file: File): java.nio.channels.SeekableByteChannel {
        val parts = partsOf(file)
        return when {
            parts == null -> java.nio.file.Files.newByteChannel(file.toPath())
            file.name.endsWith(".001") -> org.apache.commons.compress.utils.MultiReadOnlySeekableByteChannel.forFiles(*parts.toTypedArray())
            else -> org.apache.commons.compress.archivers.zip.ZipSplitReadOnlySeekableByteChannel.buildFromLastSplitSegment(file)
        }
    }

    /** The archive's bytes from the start, across its parts when it has them. */
    private fun input(file: File): InputStream =
        if (partsOf(file) == null) file.inputStream() else java.nio.channels.Channels.newInputStream(channel(file))

    /** The kinds of archive Strata can make. Only zip can be protected with a password. */
    enum class PackFormat(val ending: String) {
        ZIP("zip"), SEVEN_Z("7z"), TAR_GZ("tar.gz"), TAR_XZ("tar.xz"),
        /** Zstandard: about as small as tar.xz for many files, and much faster, as it packs on every core. */
        TAR_ZST("tar.zst");

        val takesPassword: Boolean get() = this == ZIP
    }

    /** The archive format a file name stands for, or null if Strata can't open it. */
    fun format(name: String): Format? {
        val n = name.lowercase()
        // The first of an archive's numbered parts (7-Zip's "name.zip.001") opens as the whole archive.
        // RAR keeps its own kind of parts, which its library can't follow from here.
        if (n.endsWith(".001")) return format(name.dropLast(4))?.takeIf { it != Format.RAR }
        return when {
            n.endsWith(".tar.gz") || n.endsWith(".tgz") -> Format.TAR_GZ
            n.endsWith(".tar.bz2") || n.endsWith(".tbz2") -> Format.TAR_BZ2
            n.endsWith(".tar.xz") || n.endsWith(".txz") -> Format.TAR_XZ
            n.endsWith(".tar.zst") || n.endsWith(".tzst") -> Format.TAR_ZST
            n.endsWith(".tar.lz4") -> Format.TAR_LZ4
            // An app package is a zip too, so its insides can be browsed and unpacked.
            n.endsWith(".zip") || n.endsWith(".jar") || n.endsWith(".apk") || n.endsWith(".apks") || n.endsWith(".xapk") ||
                n.endsWith(".apkm") -> Format.ZIP
            n.endsWith(".7z") -> Format.SEVEN_Z
            n.endsWith(".rar") -> Format.RAR
            n.endsWith(".tar") -> Format.TAR
            n.endsWith(".gz") -> Format.GZ
            n.endsWith(".bz2") -> Format.BZ2
            n.endsWith(".xz") -> Format.XZ
            n.endsWith(".zst") -> Format.ZST
            n.endsWith(".lz4") -> Format.LZ4
            // A Debian package is an ar archive of a control and a data tarball.
            n.endsWith(".deb") || n.endsWith(".ar") -> Format.AR
            n.endsWith(".cpio") -> Format.CPIO
            n.endsWith(".iso") -> Format.ISO
            else -> null
        }
    }

    fun canOpen(name: String): Boolean = format(name) != null

    /**
     * Comic books and e-books are archives under another name. They open in their own readers, so they
     * are not offered as archives ([format] leaves them out), but their pages are read the same way.
     */
    private fun bookFormat(name: String): Format? = when (name.substringAfterLast('.', "").lowercase()) {
        "cbz", "epub" -> Format.ZIP
        "cbr" -> Format.RAR
        "cb7" -> Format.SEVEN_Z
        "cbt" -> Format.TAR
        else -> null
    }

    private fun readable(name: String): Format? = format(name) ?: bookFormat(name)

    /** Joins an archive's path and a path inside it, as search results inside archives carry them. */
    fun insidePath(archive: String, inner: String): String = archive + INSIDE + inner.removePrefix("/")

    /** The archive and the path inside it ("/" based), for a path made by [insidePath]; null for any other path. */
    fun splitInside(path: String): Pair<String, String>? {
        var at = path.indexOf(INSIDE)
        while (at > 0) {
            val archive = path.substring(0, at)
            if (canOpen(archive.substringAfterLast('/'))) return archive to "/" + path.substring(at + INSIDE.length)
            at = path.indexOf(INSIDE, at + 1)
        }
        return null
    }

    /** What marks the start of the path inside an archive. */
    const val INSIDE = "!/"

    /**
     * Everything inside [entry], an archive on the phone, as entries whose paths are made by [insidePath].
     * Only formats whose names can be read without unpacking it all are looked into, except small tars.
     * Anything unreadable gives nothing.
     */
    fun searchable(entry: FileEntry): List<FileEntry> {
        val format = format(entry.name) ?: return emptyList()
        val file = File(entry.path)
        if (!file.isFile) return emptyList()
        val cheap = format == Format.ZIP || format == Format.SEVEN_Z || format == Format.RAR || format == Format.TAR || format == Format.AR || format == Format.CPIO || format == Format.ISO
        if (format in SINGLE) return emptyList()
        if (!cheap && entry.size > 64L shl 20) return emptyList()
        val listing = runCatching { list(file) }.getOrNull() ?: return emptyList()
        return listing.children.values.flatten().map { inner ->
            inner.copy(path = insidePath(entry.path, inner.path), isHidden = false)
        }
    }

    /** The archive's name without its archive extension, used for the folder it unpacks into. */
    fun baseName(name: String): String {
        val n = name.lowercase()
        if (name.endsWith(".001")) return baseName(name.dropLast(4))
        val ending = listOf(".iso", ".tar.gz", ".tar.bz2", ".tar.xz", ".tar.zst", ".tar.lz4", ".tgz", ".tbz2", ".txz", ".tzst", ".zip", ".jar", ".apk", ".apks", ".xapk", ".apkm", ".7z", ".rar", ".tar", ".gz", ".bz2", ".xz", ".zst", ".lz4", ".deb", ".ar", ".cpio")
            .firstOrNull { n.endsWith(it) } ?: return name
        return name.dropLast(ending.length).ifEmpty { name }
    }

    /** One thing in an archive while it is being read. [open] is only valid until the next item. */
    private class Item(
        val path: String,
        val isDirectory: Boolean,
        val size: Long,
        val time: Long,
        /** True when [open] gives a stream of its own that the reader should close. */
        val ownStream: Boolean = false,
        val locked: Boolean = false,
        /** The CRC-32 the archive stores for this file, or -1 when it keeps none (tar) or checks it itself (7z). */
        val crc: Long = -1,
        val open: () -> InputStream,
    )

    /** What testing an archive found: how much was read, and each file that failed with why. */
    class TestResult(val files: Int, val bytes: Long, val problems: List<Pair<String, String>>) {
        val ok: Boolean get() = problems.isEmpty()
    }

    /**
     * Reads every file in [file] to its end without writing anything, and checks each against the
     * checksum the archive keeps. A ZIP is checked file by file, so one damaged file doesn't hide the
     * rest; in 7z, tar and single-file formats damage ends the reading, as later files can't be reached.
     */
    fun test(
        file: File,
        password: String? = null,
        isCancelled: () -> Boolean = { false },
        onProgress: (Progress) -> Unit = {},
    ): TestResult {
        val total = runCatching { list(file, isCancelled, password).totalBytes }.getOrDefault(0L)
        var files = 0
        var bytes = 0L
        val problems = ArrayList<Pair<String, String>>()
        val buffer = ByteArray(64 * 1024)
        val crc = java.util.zip.CRC32()
        try {
            walk(file, isCancelled, password = password) { item ->
                if (item.isDirectory) return@walk
                onProgress(Progress(files, 0, bytes, total, Paths.name(item.path)))
                crc.reset()
                val perFile = format(file.name) == Format.ZIP
                try {
                    val input = item.open()
                    try {
                        while (true) {
                            if (isCancelled()) throw ArchiveException("Cancelled")
                            val n = input.read(buffer)
                            if (n < 0) break
                            if (item.crc >= 0) crc.update(buffer, 0, n)
                            bytes += n
                        }
                    } finally {
                        if (item.ownStream) input.close()
                    }
                    if (item.crc >= 0 && crc.value != item.crc) problems += item.path to "Its checksum doesn't match: the file is damaged"
                } catch (e: PasswordNeededException) {
                    throw e
                } catch (e: WrongPasswordException) {
                    throw e
                } catch (e: ArchiveException) {
                    if (e.message == "Cancelled") throw e
                    if (!perFile) throw e
                    problems += item.path to e.message.orEmpty()
                } catch (e: Exception) {
                    if (!perFile) throw e
                    problems += item.path to (e.message ?: "It couldn't be unpacked")
                }
                files++
            }
        } catch (e: ArchiveException) {
            if (e.message == "Cancelled") throw e
            problems += "" to (e.cause?.message ?: e.message.orEmpty())
        }
        return TestResult(files, bytes, problems)
    }

    /** Lists an archive. A 7z whose list of names is protected too needs its [password] already here. */
    fun list(file: File, isCancelled: () -> Boolean = { false }, password: String? = null): ArchiveListing {
        val files = LinkedHashMap<String, FileEntry>()
        var locked = false
        val rarNames = if (readable(file.name) == Format.RAR) Rar.list(file, password) else null
        if (rarNames != null) {
            for (item in rarNames) {
                if (item.locked) locked = true
                files[item.path] = FileEntry(item.path, Paths.name(item.path), item.isDirectory, if (item.isDirectory) 0 else item.size, item.time)
            }
        } else walk(file, isCancelled, password = password) { item ->
            if (item.locked) locked = true
            files[item.path] = FileEntry(
                path = item.path,
                name = Paths.name(item.path),
                isDirectory = item.isDirectory,
                size = if (item.isDirectory) 0 else item.size.coerceAtLeast(0),
                lastModified = item.time,
            )
        }
        // Archives often leave out the folders their files sit in, so add the missing ones.
        for (path in files.keys.toList()) {
            var parent = Paths.parent(path)
            while (parent != null && parent != "/" && parent !in files) {
                files[parent] = FileEntry(parent, Paths.name(parent), isDirectory = true, size = 0, lastModified = 0)
                parent = Paths.parent(parent)
            }
        }
        val children = files.values.groupBy { Paths.parent(it.path) ?: "/" }
        val plain = files.values.filter { !it.isDirectory }
        return ArchiveListing(children, plain.size, plain.sumOf { it.size }, locked)
    }

    /**
     * Unpacks [file] into [target], which is created if needed. With [only], unpacks just those
     * paths and what lies inside them. Returns the number of files written.
     */
    fun extract(
        file: File,
        target: File,
        only: Set<String>? = null,
        /** The unpacked size, when known from [list], for the progress bar. */
        totalBytes: Long = 0,
        isCancelled: () -> Boolean = { false },
        password: String? = null,
        onProgress: (Progress) -> Unit = {},
    ): Int {
        val wanted = only?.map { Paths.normalize(it) }
        val total = totalBytes
        var done = 0
        var bytes = 0L
        target.mkdirs()
        if (!target.isDirectory) throw ArchiveException("Couldn't create ${target.name}")
        val root = target.canonicalFile
        // A whole RAR goes straight into the target folder: no copy in between.
        if (readable(file.name) == Format.RAR && wanted == null) return Rar.extract(file, root, password, null)
        val buffer = ByteArray(64 * 1024)
        walk(file, isCancelled, password = password) { item ->
            if (wanted != null && wanted.none { Paths.isInside(item.path, it) }) return@walk
            // Paths are normalised, so nothing can land outside the target folder; check anyway.
            val out = File(root, item.path.removePrefix("/"))
            if (!out.canonicalPath.startsWith(root.path)) throw ArchiveException("${item.path} points outside the archive")
            if (item.isDirectory) {
                out.mkdirs()
            } else {
                out.parentFile?.mkdirs()
                onProgress(Progress(done, 0, bytes, total, Paths.name(item.path)))
                try {
                    val input = item.open()
                    try {
                        out.outputStream().use { output ->
                            while (true) {
                                if (isCancelled()) throw ArchiveException("Cancelled")
                                val n = input.read(buffer)
                                if (n < 0) break
                                output.write(buffer, 0, n)
                                bytes += n
                            }
                        }
                    } finally {
                        if (item.ownStream) input.close()
                    }
                } catch (e: Exception) {
                    // Not half a file, and never the nonsense a wrong password unpacks to.
                    out.delete()
                    throw e
                }
                done++
            }
            if (item.time > 0) out.setLastModified(item.time)
        }
        return done
    }

    /** Reads one file out of the archive, up to [limit] bytes, or null if it isn't there. */
    fun read(file: File, path: String, limit: Int, password: String? = null): ByteArray? {
        val wanted = Paths.normalize(path)
        var result: ByteArray? = null
        walk(file, stop = { result != null }, password = password) { item ->
            if (item.path == wanted && !item.isDirectory) {
                val input = item.open()
                try {
                    val bytes = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(16 * 1024)
                    while (bytes.size() < limit) {
                        val n = input.read(buffer, 0, minOf(buffer.size, limit - bytes.size()))
                        if (n < 0) break
                        bytes.write(buffer, 0, n)
                    }
                    result = bytes.toByteArray()
                } finally {
                    if (item.ownStream) input.close()
                }
            }
        }
        return result
    }

    private fun walk(
        file: File,
        isCancelled: () -> Boolean = { false },
        stop: () -> Boolean = { false },
        password: String? = null,
        visit: (Item) -> Unit,
    ) {
        val format = readable(file.name) ?: throw ArchiveException("Strata can't open ${file.name}")
        val secret = password?.takeIf { it.isNotEmpty() }
        try {
            when (format) {
                Format.ZIP -> (if (partsOf(file) == null) ZipFile.builder().setFile(file) else ZipFile.builder().setSeekableByteChannel(channel(file))).get().use { zip ->
                    // Protected entries are read through zip4j, opened only when one is met.
                    var protectedZip: net.lingala.zip4j.ZipFile? = null
                    try {
                        for (entry in zip.entries) {
                            if (isCancelled()) throw ArchiveException("Cancelled")
                            if (stop()) break
                            if (entry.isUnixSymlink) continue
                            val locked = entry.generalPurposeBit.usesEncryption()
                            visit(
                                Item(clean(entry.name), entry.isDirectory, entry.size, entry.time.coerceAtLeast(0), ownStream = true, locked = locked, crc = if (locked) -1 else entry.crc) {
                                    if (!locked) {
                                        zip.getInputStream(entry)
                                    } else {
                                        if (secret == null) throw PasswordNeededException(file.name)
                                        if (file.name.endsWith(".001")) throw ArchiveException("Protected files in an archive split into parts can't be read here. Join the parts first (Join parts on the .001 file).")
                                        val opened = protectedZip ?: net.lingala.zip4j.ZipFile(file, secret.toCharArray()).also { protectedZip = it }
                                        val header = opened.getFileHeader(entry.name) ?: throw ArchiveException("${entry.name} can't be found in ${file.name}")
                                        opened.getInputStream(header)
                                    }
                                },
                            )
                        }
                    } finally {
                        protectedZip?.close()
                    }
                }
                Format.SEVEN_Z -> (if (partsOf(file) == null) SevenZFile.builder().setFile(file) else SevenZFile.builder().setSeekableByteChannel(channel(file)))
                    .setPassword(secret?.toCharArray()).get().use { archive ->
                    // Reads the entry the archive is standing on, which is the fast way through a 7z.
                    val current = object : InputStream() {
                        override fun read(): Int = archive.read()
                        override fun read(b: ByteArray, off: Int, len: Int): Int = archive.read(b, off, len)
                    }
                    while (true) {
                        if (isCancelled()) throw ArchiveException("Cancelled")
                        if (stop()) break
                        val entry = archive.nextEntry ?: break
                        if (entry.name.isNullOrEmpty()) continue
                        val time = if (entry.hasLastModifiedDate) entry.lastModifiedDate.time else 0L
                        visit(Item(clean(entry.name), entry.isDirectory, entry.size, time) { current })
                    }
                }
                Format.TAR, Format.TAR_GZ, Format.TAR_BZ2, Format.TAR_XZ, Format.TAR_ZST, Format.TAR_LZ4 -> {
                    val raw = BufferedInputStream(input(file), 64 * 1024)
                    val unpacked = when (format) {
                        Format.TAR_GZ -> GZIPInputStream(raw, 64 * 1024)
                        Format.TAR_BZ2 -> BZip2CompressorInputStream(raw, true)
                        Format.TAR_XZ -> XZCompressorInputStream(raw, true)
                        Format.TAR_ZST -> com.github.luben.zstd.ZstdInputStream(raw)
                        Format.TAR_LZ4 -> org.apache.commons.compress.compressors.lz4.FramedLZ4CompressorInputStream(raw, true)
                        else -> raw
                    }
                    TarArchiveInputStream(unpacked).use { tar ->
                        while (true) {
                            if (isCancelled()) throw ArchiveException("Cancelled")
                            if (stop()) break
                            val entry = tar.nextEntry ?: break
                            if (entry.isSymbolicLink || entry.isLink || !(entry.isDirectory || entry.isFile)) continue
                            visit(Item(clean(entry.name), entry.isDirectory, entry.size, entry.lastModifiedDate?.time ?: 0L) { tar })
                        }
                    }
                }
                Format.RAR -> {
                    // RAR is read by unpacking into a scratch folder first, as its library only unpacks to folders.
                    val scratch = java.nio.file.Files.createTempDirectory("strata-rar").toFile()
                    try {
                        Rar.extract(file, scratch, secret, null)
                        val base = scratch.canonicalFile
                        val pending = ArrayDeque<File>().apply { add(base) }
                        while (pending.isNotEmpty()) {
                            val dir = pending.removeFirst()
                            for (child in dir.listFiles().orEmpty().sortedBy { it.name }) {
                                if (isCancelled()) throw ArchiveException("Cancelled")
                                if (stop()) return
                                val path = "/" + child.canonicalPath.removePrefix(base.path).trimStart('/')
                                if (child.isDirectory) {
                                    visit(Item(path, true, 0, child.lastModified()) { ByteArrayInputStream(ByteArray(0)) })
                                    pending.add(child)
                                } else {
                                    visit(Item(path, false, child.length(), child.lastModified(), ownStream = true) { child.inputStream() })
                                }
                            }
                        }
                    } finally {
                        scratch.deleteRecursively()
                    }
                }
                Format.ISO -> channel(file).use { ch ->
                    for (entry in Iso9660.list(ch, isCancelled)) {
                        if (isCancelled()) throw ArchiveException("Cancelled")
                        if (stop()) break
                        visit(Item(entry.path, entry.isDirectory, entry.size, entry.time, ownStream = true) { Iso9660.open(ch, entry) })
                    }
                }
                Format.AR, Format.CPIO -> {
                    val raw = BufferedInputStream(input(file), 64 * 1024)
                    val stream: org.apache.commons.compress.archivers.ArchiveInputStream<*> =
                        if (format == Format.AR) org.apache.commons.compress.archivers.ar.ArArchiveInputStream(raw)
                        else org.apache.commons.compress.archivers.cpio.CpioArchiveInputStream(raw)
                    stream.use { archive ->
                        while (true) {
                            if (isCancelled()) throw ArchiveException("Cancelled")
                            if (stop()) break
                            val entry = archive.nextEntry ?: break
                            if (entry.name.isNullOrEmpty() || entry.name == "." || entry.name == "TRAILER!!!") continue
                            visit(Item(clean(entry.name), entry.isDirectory, entry.size, entry.lastModifiedDate?.time ?: 0L) { archive })
                        }
                    }
                }
                Format.GZ, Format.BZ2, Format.XZ, Format.ZST, Format.LZ4 -> {
                    val raw = BufferedInputStream(input(file), 64 * 1024)
                    val unpacked = when (format) {
                        Format.GZ -> GZIPInputStream(raw, 64 * 1024)
                        Format.BZ2 -> BZip2CompressorInputStream(raw, true)
                        Format.ZST -> com.github.luben.zstd.ZstdInputStream(raw)
                        Format.LZ4 -> org.apache.commons.compress.compressors.lz4.FramedLZ4CompressorInputStream(raw, true)
                        else -> XZCompressorInputStream(raw, true)
                    }
                    // One packed file: its size isn't known until it has been unpacked.
                    unpacked.use { visit(Item("/" + baseName(file.name), false, -1, file.lastModified()) { unpacked }) }
                }
            }
        } catch (e: ArchiveException) {
            throw e
        } catch (e: PasswordNeededException) {
            throw e
        } catch (e: WrongPasswordException) {
            throw e
        } catch (e: org.apache.commons.compress.PasswordRequiredException) {
            throw PasswordNeededException(file.name)
        } catch (e: net.lingala.zip4j.exception.ZipException) {
            // With the old zip encryption a wrong password only shows as a failed checksum at the end.
            val wrong = e.type == net.lingala.zip4j.exception.ZipException.Type.WRONG_PASSWORD ||
                e.type == net.lingala.zip4j.exception.ZipException.Type.CHECKSUM_MISMATCH
            if (wrong) throw WrongPasswordException()
            throw ArchiveException("Couldn't read ${file.name}: ${e.message.orEmpty().ifEmpty { "it may be damaged" }}", e)
        } catch (e: Exception) {
            val text = e.message.orEmpty()
            // A 7z read with the wrong password fails as damaged data, since nothing in it says "wrong password".
            if (format == Format.SEVEN_Z && secret != null) throw WrongPasswordException()
            if ("password" in text.lowercase() || "encrypt" in text.lowercase()) throw PasswordNeededException(file.name)
            throw ArchiveException("Couldn't read ${file.name}: ${text.ifEmpty { e.javaClass.simpleName }}", e)
        }
    }

    /** Entry names use either slash and may try to climb out with ".."; normalising removes both. */
    private fun clean(name: String): String = Paths.normalize(name.replace('\\', '/'))

    /** What the two zip writers have in common, so one loop can feed either. */
    private interface ZipSink {
        fun folder(name: String, time: Long)
        fun file(name: String, time: Long, size: Long)
        fun write(buffer: ByteArray, count: Int)
        fun endFile()
        fun close()
    }

    private class PlainSink(out: OutputStream) : ZipSink {
        private val zip = ZipOutputStream(out.buffered(64 * 1024))
        override fun folder(name: String, time: Long) {
            zip.putNextEntry(ZipEntry("$name/").apply { if (time > 0) this.time = time })
            zip.closeEntry()
        }
        override fun file(name: String, time: Long, size: Long) = zip.putNextEntry(ZipEntry(name).apply { if (time > 0) this.time = time })
        override fun write(buffer: ByteArray, count: Int) = zip.write(buffer, 0, count)
        override fun endFile() = zip.closeEntry()
        override fun close() = zip.close()
    }

    /** Writes a zip whose files are protected with AES-256, the kind 7-Zip, WinZip and others open. */
    private class LockedSink(out: OutputStream, password: String) : ZipSink {
        private val zip = net.lingala.zip4j.io.outputstream.ZipOutputStream(out.buffered(64 * 1024), password.toCharArray())
        override fun folder(name: String, time: Long) {
            zip.putNextEntry(net.lingala.zip4j.model.ZipParameters().apply {
                fileNameInZip = "$name/"
                if (time > 0) lastModifiedFileTime = time
            })
            zip.closeEntry()
        }
        override fun file(name: String, time: Long, size: Long) {
            zip.putNextEntry(net.lingala.zip4j.model.ZipParameters().apply {
                fileNameInZip = name
                isEncryptFiles = true
                encryptionMethod = net.lingala.zip4j.model.enums.EncryptionMethod.AES
                aesKeyStrength = net.lingala.zip4j.model.enums.AesKeyStrength.KEY_STRENGTH_256
                if (time > 0) lastModifiedFileTime = time
            })
        }
        override fun write(buffer: ByteArray, count: Int) = zip.write(buffer, 0, count)
        override fun endFile() {
            zip.closeEntry()
        }
        override fun close() = zip.close()
    }

    /** Writes a tar, packed with gzip or xz. A tar needs each file's size before its bytes. */
    private class TarSink(out: OutputStream, kind: PackFormat) : ZipSink {
        private val packed = out.buffered(64 * 1024).let {
            when (kind) {
                PackFormat.TAR_XZ -> org.apache.commons.compress.compressors.xz.XZCompressorOutputStream(it)
                // Zstandard at its default level, with a worker for each core.
                PackFormat.TAR_ZST -> com.github.luben.zstd.ZstdOutputStream(it, 3).apply {
                    setWorkers(Runtime.getRuntime().availableProcessors().coerceIn(1, 8))
                }
                else -> org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream(it)
            }
        }
        private val tar = org.apache.commons.compress.archivers.tar.TarArchiveOutputStream(packed).apply {
            setLongFileMode(org.apache.commons.compress.archivers.tar.TarArchiveOutputStream.LONGFILE_POSIX)
            setBigNumberMode(org.apache.commons.compress.archivers.tar.TarArchiveOutputStream.BIGNUMBER_POSIX)
        }
        private fun entry(name: String, time: Long) = org.apache.commons.compress.archivers.tar.TarArchiveEntry(name).apply {
            if (time > 0) setModTime(time)
        }
        override fun folder(name: String, time: Long) {
            tar.putArchiveEntry(entry("$name/", time))
            tar.closeArchiveEntry()
        }
        override fun file(name: String, time: Long, size: Long) = tar.putArchiveEntry(entry(name, time).apply { this.size = size })
        override fun write(buffer: ByteArray, count: Int) = tar.write(buffer, 0, count)
        override fun endFile() = tar.closeArchiveEntry()
        override fun close() = tar.close()
    }

    /** Writes a 7z (LZMA2). 7z goes back to the start to write its index, so it is made in a file of its own. */
    private class SevenZSink(file: File) : ZipSink {
        private val sz = org.apache.commons.compress.archivers.sevenz.SevenZOutputFile(file)
        private fun entry(name: String, time: Long, folder: Boolean) = org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry().apply {
            this.name = name
            isDirectory = folder
            if (time > 0) {
                setHasLastModifiedDate(true)
                lastModifiedDate = java.util.Date(time)
            }
        }
        override fun folder(name: String, time: Long) {
            sz.putArchiveEntry(entry(name, time, true))
            sz.closeArchiveEntry()
        }
        override fun file(name: String, time: Long, size: Long) = sz.putArchiveEntry(entry(name, time, false))
        override fun write(buffer: ByteArray, count: Int) = sz.write(buffer, 0, count)
        override fun endFile() = sz.closeArchiveEntry()
        override fun close() = sz.close()
    }

    /**
     * Packs [sources] (files or folders in [fs]) into an archive of [format] written to [out]. A 7z is first
     * made in [scratch], a folder for a temporary file, then copied to [out].
     * With a [password] (zip only) the files are protected with AES-256; their names stay readable.
     * Returns the number of files packed.
     */
    suspend fun pack(
        fs: FileSystem,
        sources: List<String>,
        format: PackFormat,
        out: OutputStream,
        scratch: File? = null,
        isCancelled: () -> Boolean = { false },
        password: String? = null,
        onProgress: (Progress) -> Unit = {},
    ): Int = when (format) {
        PackFormat.ZIP -> zip(fs, sources, out, isCancelled, password, onProgress)
        PackFormat.TAR_GZ, PackFormat.TAR_XZ, PackFormat.TAR_ZST -> fill(fs, sources, TarSink(out, format), isCancelled, onProgress)
        PackFormat.SEVEN_Z -> {
            val temp = File.createTempFile("pack", ".7z", scratch)
            try {
                val done = fill(fs, sources, SevenZSink(temp), isCancelled, onProgress)
                temp.inputStream().use { it.copyTo(out, 64 * 1024) }
                done
            } finally {
                temp.delete()
            }
        }
    }

    /**
     * Packs [sources] (files or folders in [fs]) into a zip written to [out].
     * With a [password] the files in it are protected with AES-256; their names stay readable.
     * Returns the number of files packed.
     */
    suspend fun zip(
        fs: FileSystem,
        sources: List<String>,
        out: OutputStream,
        isCancelled: () -> Boolean = { false },
        password: String? = null,
        onProgress: (Progress) -> Unit = {},
    ): Int {
        val zip: ZipSink = if (password.isNullOrEmpty()) PlainSink(out) else LockedSink(out, password)
        return fill(fs, sources, zip, isCancelled, onProgress)
    }

    /**
     * Writes everything in [file] into a new archive of [format] on [out], without unpacking it to storage.
     * [password] opens a protected source; [newPassword] protects the new zip with AES-256. Files whose
     * size isn't known ahead (single-file formats) pass through a temporary file in [scratch].
     * Returns the number of files written.
     */
    fun convert(
        file: File,
        format: PackFormat,
        out: OutputStream,
        scratch: File? = null,
        password: String? = null,
        newPassword: String? = null,
        isCancelled: () -> Boolean = { false },
        onProgress: (Progress) -> Unit = {},
    ): Int {
        val temp7z = if (format == PackFormat.SEVEN_Z) File.createTempFile("convert", ".7z", scratch) else null
        try {
            val sink: ZipSink = when (format) {
                PackFormat.ZIP -> if (newPassword.isNullOrEmpty()) PlainSink(out) else LockedSink(out, newPassword)
                PackFormat.TAR_GZ, PackFormat.TAR_XZ, PackFormat.TAR_ZST -> TarSink(out, format)
                PackFormat.SEVEN_Z -> SevenZSink(temp7z!!)
            }
            val done = try {
                copyEntries(file, sink, scratch, password, isCancelled, onProgress) { false }
            } finally {
                sink.close()
            }
            temp7z?.inputStream()?.use { it.copyTo(out, 64 * 1024) }
            return done
        } finally {
            temp7z?.delete()
        }
    }

    /**
     * Writes every entry of [file] into [sink], leaving out those [skip] names (paths inside, without a
     * leading slash). Doesn't close [sink]. Returns the number of files written.
     */
    private fun copyEntries(
        file: File,
        sink: ZipSink,
        scratch: File?,
        password: String?,
        isCancelled: () -> Boolean,
        onProgress: (Progress) -> Unit,
        skip: (String) -> Boolean,
    ): Int {
        var done = 0
        var bytes = 0L
        val buffer = ByteArray(64 * 1024)
        fun pour(input: InputStream) {
            while (true) {
                if (isCancelled()) throw ArchiveException("Cancelled")
                val n = input.read(buffer)
                if (n < 0) break
                sink.write(buffer, n)
                bytes += n
            }
        }
        walk(file, isCancelled, password = password) { item ->
            val name = item.path.removePrefix("/")
            if (name.isEmpty() || skip(name)) return@walk
            if (item.isDirectory) {
                sink.folder(name, item.time)
                return@walk
            }
            onProgress(Progress(done, 0, bytes, 0, Paths.name(item.path)))
            val input = item.open()
            try {
                if (item.size >= 0) {
                    sink.file(name, item.time, item.size)
                    pour(input)
                } else {
                    val held = File.createTempFile("convert", null, scratch)
                    try {
                        held.outputStream().use { input.copyTo(it, 64 * 1024) }
                        sink.file(name, item.time, held.length())
                        held.inputStream().use { pour(it) }
                    } finally {
                        held.delete()
                    }
                }
            } finally {
                if (item.ownStream) input.close()
            }
            sink.endFile()
            done++
        }
        return done
    }

    /** The format files can be added to an archive of this name in, or null when Strata can't write it. */
    fun addableFormat(name: String): PackFormat? {
        val n = name.lowercase()
        return when {
            n.endsWith(".zip") -> PackFormat.ZIP
            n.endsWith(".7z") -> PackFormat.SEVEN_Z
            n.endsWith(".tar.gz") || n.endsWith(".tgz") -> PackFormat.TAR_GZ
            n.endsWith(".tar.xz") || n.endsWith(".txz") -> PackFormat.TAR_XZ
            n.endsWith(".tar.zst") -> PackFormat.TAR_ZST
            else -> null
        }
    }

    /**
     * Writes a new copy of the archive [file] to [out] with [sources] (files or folders in [fs]) added to the
     * folder [inside] it ("" for the top). Anything already in the archive under the same name is replaced.
     * Archives can't be added to in place reliably, so the caller writes [out] beside the original and swaps
     * them once it is complete. A zip opened with [password] keeps it for the new files too.
     * Returns the number of files written, old and new.
     */
    suspend fun add(
        file: File,
        fs: FileSystem,
        sources: List<String>,
        inside: String,
        out: OutputStream,
        scratch: File? = null,
        password: String? = null,
        isCancelled: () -> Boolean = { false },
        onProgress: (Progress) -> Unit = {},
    ): Int {
        val format = addableFormat(file.name)
            ?: throw ArchiveException("Files can be added to ZIP, 7z and compressed TAR archives, not to ${file.name}")
        val prefix = inside.trim('/')
        // Named as the file system names them, as fill() will write them.
        val added = sources.map { s -> (fs.stat(s)?.name ?: Paths.name(s)).let { if (prefix.isEmpty()) it else "$prefix/$it" } }
        val temp7z = if (format == PackFormat.SEVEN_Z) File.createTempFile("add", ".7z", scratch) else null
        try {
            val sink: ZipSink = when (format) {
                PackFormat.ZIP -> if (password.isNullOrEmpty()) PlainSink(out) else LockedSink(out, password)
                PackFormat.TAR_GZ, PackFormat.TAR_XZ, PackFormat.TAR_ZST -> TarSink(out, format)
                PackFormat.SEVEN_Z -> SevenZSink(temp7z!!)
            }
            val done = try {
                val kept = copyEntries(file, sink, scratch, password, isCancelled, onProgress) { name ->
                    added.any { name == it || name.startsWith("$it/") }
                }
                kept + fill(fs, sources, sink, isCancelled, onProgress, prefix = prefix, closeAtEnd = false)
            } finally {
                sink.close()
            }
            temp7z?.inputStream()?.use { it.copyTo(out, 64 * 1024) }
            return done
        } finally {
            temp7z?.delete()
        }
    }

    /**
     * Packs [sources], files and folders on the phone, into a zip on [out] using every core: each file is
     * compressed on its own thread into [scratch], then the pieces are written out in order (XFiles'
     * approach, through commons-compress). Only for plain zips; a protected zip is packed by [zip].
     * Returns the number of files packed.
     */
    fun zipOnAllCores(
        sources: List<File>,
        out: OutputStream,
        scratch: File? = null,
        isCancelled: () -> Boolean = { false },
        onProgress: (Progress) -> Unit = {},
    ): Int {
        val items = ArrayList<Pair<File, String>>()
        fun collect(f: File, name: String) {
            if (java.nio.file.Files.isSymbolicLink(f.toPath())) return
            items += f to name
            if (f.isDirectory) f.listFiles().orEmpty().sortedBy { it.name }.forEach { collect(it, "$name/${it.name}") }
        }
        for (source in sources) {
            if (!source.exists()) throw ArchiveException("${source.name} isn't there any more")
            collect(source, source.name)
        }
        val files = items.count { it.first.isFile }
        val total = items.sumOf { if (it.first.isFile) it.first.length() else 0L }
        val bytes = java.util.concurrent.atomic.AtomicLong()
        val done = java.util.concurrent.atomic.AtomicInteger()
        val threads = Runtime.getRuntime().availableProcessors().coerceIn(1, 8)
        val pool = java.util.concurrent.Executors.newFixedThreadPool(threads)
        val store = org.apache.commons.compress.parallel.ScatterGatherBackingStoreSupplier {
            org.apache.commons.compress.parallel.FileBasedScatterGatherBackingStore(File.createTempFile("zip-part", null, scratch).toPath())
        }
        val creator = org.apache.commons.compress.archivers.zip.ParallelScatterZipCreator(pool, store)
        for ((f, name) in items) {
            if (f.isDirectory) {
                val entry = org.apache.commons.compress.archivers.zip.ZipArchiveEntry("$name/").apply {
                    method = ZipEntry.STORED
                    size = 0
                    crc = 0
                    time = f.lastModified()
                }
                creator.addArchiveEntry(entry) { ByteArrayInputStream(ByteArray(0)) }
            } else {
                val entry = org.apache.commons.compress.archivers.zip.ZipArchiveEntry(name).apply {
                    method = ZipEntry.DEFLATED
                    time = f.lastModified()
                }
                creator.addArchiveEntry(entry) {
                    object : java.io.FilterInputStream(f.inputStream().buffered(64 * 1024)) {
                        override fun read(b: ByteArray, off: Int, len: Int): Int {
                            if (isCancelled()) throw java.io.IOException("Cancelled")
                            val n = super.read(b, off, len)
                            if (n > 0) onProgress(Progress(done.get(), files, bytes.addAndGet(n.toLong()), total, f.name))
                            return n
                        }
                        override fun close() {
                            super.close()
                            done.incrementAndGet()
                        }
                    }
                }
            }
        }
        try {
            org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream(out.buffered(256 * 1024)).use { zip ->
                zip.setUseZip64(org.apache.commons.compress.archivers.zip.Zip64Mode.AsNeeded)
                creator.writeTo(zip)
            }
        } catch (e: java.util.concurrent.ExecutionException) {
            if (isCancelled()) throw ArchiveException("Cancelled")
            throw ArchiveException("Couldn't pack: ${e.cause?.message ?: e.message}", e.cause ?: e)
        } catch (e: InterruptedException) {
            throw ArchiveException("Cancelled")
        } finally {
            pool.shutdownNow()
        }
        return files
    }

    /** The loop every archive writer shares: folders first as entries, then each file's bytes. Closes [zip]. */
    private suspend fun fill(
        fs: FileSystem,
        sources: List<String>,
        zip: ZipSink,
        isCancelled: () -> Boolean,
        onProgress: (Progress) -> Unit,
        /** A folder inside the archive to put the sources in, such as "photos/2026"; empty for the top. */
        prefix: String = "",
        closeAtEnd: Boolean = true,
    ): Int {
        var done = 0
        var bytes = 0L
        val buffer = ByteArray(64 * 1024)
        try {
            suspend fun add(entry: FileEntry, name: String) {
                if (isCancelled()) throw ArchiveException("Cancelled")
                if (entry.isSymlink) return
                if (entry.isDirectory) {
                    zip.folder(name, entry.lastModified)
                    for (child in fs.list(entry.path).sortedBy { it.name }) add(child, "$name/${child.name}")
                } else {
                    onProgress(Progress(done, 0, bytes, 0, entry.name))
                    zip.file(name, entry.lastModified, entry.size)
                    fs.openInput(entry.path).use { input ->
                        while (true) {
                            if (isCancelled()) throw ArchiveException("Cancelled")
                            val n = input.read(buffer)
                            if (n < 0) break
                            zip.write(buffer, n)
                            bytes += n
                        }
                    }
                    zip.endFile()
                    done++
                }
            }
            for (source in sources) {
                val entry = fs.stat(source) ?: throw ArchiveException("${Paths.name(source)} isn't there any more")
                add(entry, if (prefix.isEmpty()) entry.name else "$prefix/${entry.name}")
            }
        } finally {
            if (closeAtEnd) zip.close()
        }
        return done
    }
}

/** RAR 4 and RAR 5 through unrar5j (Apache 2.0, a Java implementation of its own, not derived from RARLAB's code). */
private object Rar {
    class Named(val path: String, val isDirectory: Boolean, val size: Long, val time: Long, val locked: Boolean)

    /** Names, sizes and times from the archive's headers, without unpacking. Null when the names are locked too. */
    fun list(file: File, password: String?): List<Named>? {
        val out = ArrayList<Named>()
        when (be.stef.rar.Unrar5j.detectFormat(file.path)) {
            be.stef.rar.Unrar5j.FORMAT_RAR5 -> {
                val reader = be.stef.rar5.Rar5Reader(password)
                if (!reader.read(file)) {
                    if (reader.hasEncryptedHeaders()) throw PasswordNeededException(file.name)
                    throw ArchiveException("Couldn't read ${file.name}: it may be damaged")
                }
                if (reader.hasEncryptedHeaders()) {
                    if (password.isNullOrEmpty()) throw PasswordNeededException(file.name)
                    // Locked names are read by unpacking, which the caller does when given no list.
                    return null
                }
                for (b in reader.fileBlocks) {
                    val name = b.fileName ?: continue
                    val time = if (b.hasUnixTime()) b.unixMTime * 1000 else 0L
                    out += Named(clean(name), b.isDirectory, b.unpackedSize, time, b.isEncrypted)
                }
            }
            be.stef.rar.Unrar5j.FORMAT_RAR4 -> {
                val parser = be.stef.rar4.Rar4HeaderParser()
                if (!parser.parse(file, password)) {
                    if (parser.hasEncryptedHeaders()) throw PasswordNeededException(file.name)
                    throw ArchiveException("Couldn't read ${file.name}: it may be damaged")
                }
                if (parser.hasEncryptedHeaders()) {
                    if (password.isNullOrEmpty()) throw PasswordNeededException(file.name)
                    return null
                }
                for (b in parser.fileBlocks) {
                    if (b.isContinuedFromPrev) continue
                    val name = b.fileName ?: continue
                    out += Named(clean(name), b.isDirectory, b.unpackedSize, dosTime(b.fileTime), b.isEncrypted)
                }
            }
            else -> throw ArchiveException("${file.name} isn't a RAR archive")
        }
        return out
    }

    /** Unpacks [file] into [target]; with [only], just that one file. Returns how many files came out. */
    fun extract(file: File, target: File, password: String?, only: String?): Int {
        val locked = runCatching { be.stef.rar.Unrar5j.isEncrypted(file.path) }.getOrDefault(false)
        val anyLocked = locked || runCatching { list(file, password)?.any { it.locked } == true }.getOrDefault(false)
        if (anyLocked && password.isNullOrEmpty()) throw PasswordNeededException(file.name)
        target.mkdirs()
        val filesBefore = target.walkTopDown().count { it.isFile }
        val result = quietly { be.stef.rar.Unrar5j.extract(file.path, target.path, password?.ifEmpty { null }, only) }
        if (result.passwordStatus == 2) throw WrongPasswordException()
        if (result.errorCount > 0 || (result.successCount == 0 && result.totalFiles > 0)) {
            val why = result.errors.firstOrNull()?.errorMessage.orEmpty()
            if (anyLocked && result.successCount == 0) throw WrongPasswordException()
            throw ArchiveException("Couldn't unpack ${file.name}${if (why.isNotEmpty()) ": $why" else ""}")
        }
        // The library counts folders too; this counts the files that came out.
        return target.walkTopDown().count { it.isFile } - filesBefore
    }

    /** The library reports to the console; that output is dropped. */
    private fun <T> quietly(block: () -> T): T = synchronized(this) {
        be.stef.rar5.Rar5Extractor.showProgress = false
        be.stef.rar4.Rar4Extractor.showProgress = false
        block()
    }

    private fun clean(name: String): String = Paths.normalize("/" + name.replace('\\', '/'))

    /** MS-DOS date and time, as RAR 4 stores them, in epoch milliseconds (local time). */
    private fun dosTime(dos: Long): Long {
        if (dos == 0L) return 0L
        val d = (dos shr 16).toInt()
        val t = (dos and 0xFFFF).toInt()
        return runCatching {
            java.time.LocalDateTime.of((d shr 9) + 1980, (d shr 5) and 15, d and 31, t shr 11, (t shr 5) and 63, (t and 31) * 2)
                .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        }.getOrDefault(0L)
    }
}

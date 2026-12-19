package app.strata.vfs

import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel

/**
 * Reads disc images in the ISO 9660 format (.iso), our own small reader. Long names come from the
 * Joliet extension (Windows discs) or Rock Ridge (Linux discs) when the image has them. Images that
 * hold only UDF, such as some recent Windows installers, are not read.
 */
internal object Iso9660 {
    private const val SECTOR = 2048L

    class Entry(val path: String, val isDirectory: Boolean, val size: Long, val time: Long, val extents: List<Pair<Long, Long>>)

    /** Everything in the image, folders before what is inside them. */
    fun list(channel: SeekableByteChannel, isCancelled: () -> Boolean = { false }): List<Entry> {
        var primary: ByteArray? = null
        var joliet: ByteArray? = null
        var sector = 16L
        while (sector < 64) {
            val d = read(channel, sector * SECTOR, SECTOR.toInt())
            if (String(d, 1, 5, Charsets.US_ASCII) != "CD001") break
            when (d[0].toInt() and 0xFF) {
                1 -> if (primary == null) primary = d
                2 -> {
                    val esc = String(d, 88, 3, Charsets.US_ASCII)
                    if (esc == "%/@" || esc == "%/C" || esc == "%/E") joliet = d
                }
                255 -> break
            }
            sector++
        }
        val volume = joliet ?: primary ?: throw ArchiveException("This disc image has no ISO 9660 part (it may be UDF only)")
        val wide = volume === joliet
        val out = ArrayList<Entry>()
        val root = volume.copyOfRange(156, 156 + 34)
        val seen = HashSet<Long>()
        fun walk(lba: Long, length: Long, folder: String, depth: Int) {
            if (depth > 64 || !seen.add(lba)) return
            val data = read(channel, lba * SECTOR, length.coerceAtMost(64L shl 20).toInt())
            var at = 0
            // A file over 4 GB is stored as several records of the same name, one after another.
            var pending: Entry? = null
            fun flush() {
                pending?.let { out += it }
                pending = null
            }
            while (at < data.size) {
                if (isCancelled()) throw ArchiveException("Cancelled")
                val len = data[at].toInt() and 0xFF
                if (len == 0) {
                    // Records never cross a sector; the rest of this one is padding.
                    at = ((at / SECTOR.toInt()) + 1) * SECTOR.toInt()
                    continue
                }
                if (at + len > data.size || len < 34) break
                val r = data.copyOfRange(at, at + len)
                at += len
                val nameLen = r[32].toInt() and 0xFF
                if (nameLen == 1 && (r[33].toInt() == 0 || r[33].toInt() == 1)) continue
                val flags = r[25].toInt() and 0xFF
                val dir = flags and 2 != 0
                val extent = le32(r, 2)
                val size = le32(r, 10)
                val name = if (wide) {
                    String(r, 33, nameLen and 0xFE, Charsets.UTF_16BE)
                } else {
                    rockRidgeName(r, nameLen) ?: String(r, 33, nameLen, Charsets.ISO_8859_1)
                }.substringBefore(';').removeSuffix(".")
                if (name.isEmpty() || name == "." || name == ".." || '/' in name) continue
                val path = "$folder/$name"
                val last = pending
                if (last != null && last.path == path && !dir) {
                    pending = Entry(path, false, last.size + size, last.time, last.extents + (extent to size))
                } else {
                    flush()
                    val entry = Entry(path, dir, if (dir) 0 else size, time(r), listOf(extent to size))
                    if (dir) {
                        out += entry
                        walk(extent, size, path, depth + 1)
                    } else {
                        pending = entry
                    }
                }
                if (!dir && flags and 0x80 == 0) flush()
            }
            flush()
        }
        walk(le32(root, 2), le32(root, 10), "", 0)
        return out
    }

    /** The bytes of [entry], read from its extents in turn. */
    fun open(channel: SeekableByteChannel, entry: Entry): InputStream = object : InputStream() {
        private var index = 0
        private var offset = 0L
        override fun read(): Int {
            val one = ByteArray(1)
            return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xFF
        }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            while (index < entry.extents.size && offset >= entry.extents[index].second) {
                index++
                offset = 0
            }
            if (index >= entry.extents.size) return -1
            val (lba, size) = entry.extents[index]
            val n = minOf(len.toLong(), size - offset).toInt()
            val buffer = ByteBuffer.wrap(b, off, n)
            channel.position(lba * SECTOR + offset)
            var got = 0
            while (buffer.hasRemaining()) {
                val r = channel.read(buffer)
                if (r < 0) break
                got += r
            }
            if (got == 0) throw ArchiveException("The disc image ends early")
            offset += got
            return got
        }
    }

    /** True if [channel] holds an ISO 9660 image. */
    fun looksLikeIso(channel: SeekableByteChannel): Boolean = runCatching {
        String(read(channel, 16 * SECTOR + 1, 5), Charsets.US_ASCII) == "CD001"
    }.getOrDefault(false)

    private fun rockRidgeName(r: ByteArray, nameLen: Int): String? {
        var at = 33 + nameLen + (if (nameLen % 2 == 0) 1 else 0)
        val name = StringBuilder()
        var found = false
        while (at + 4 <= r.size) {
            val len = r[at + 2].toInt() and 0xFF
            if (len < 4 || at + len > r.size) break
            if (r[at] == 'N'.code.toByte() && r[at + 1] == 'M'.code.toByte() && len >= 5) {
                val flags = r[at + 4].toInt() and 0xFF
                if (flags and 6 == 0) {
                    name.append(String(r, at + 5, len - 5, Charsets.UTF_8))
                    found = true
                }
            }
            at += len
        }
        return if (found) name.toString() else null
    }

    private fun time(r: ByteArray): Long {
        val year = (r[18].toInt() and 0xFF) + 1900
        if (year == 1900) return 0L
        return runCatching {
            java.time.ZonedDateTime.of(
                year, r[19].toInt().coerceIn(1, 12), r[20].toInt().coerceIn(1, 31),
                r[21].toInt().coerceIn(0, 23), r[22].toInt().coerceIn(0, 59), r[23].toInt().coerceIn(0, 59), 0,
                java.time.ZoneOffset.ofTotalSeconds((r[24].toInt() * 15 * 60).coerceIn(-12 * 3600, 14 * 3600)),
            ).toInstant().toEpochMilli()
        }.getOrDefault(0L)
    }

    private fun le32(b: ByteArray, at: Int): Long =
        (b[at].toLong() and 0xFF) or ((b[at + 1].toLong() and 0xFF) shl 8) or ((b[at + 2].toLong() and 0xFF) shl 16) or ((b[at + 3].toLong() and 0xFF) shl 24)

    private fun read(channel: SeekableByteChannel, position: Long, length: Int): ByteArray {
        val buffer = ByteBuffer.allocate(length)
        channel.position(position)
        while (buffer.hasRemaining()) if (channel.read(buffer) < 0) break
        return buffer.array().copyOf(buffer.position())
    }
}

package app.strata.vfs

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.io.RandomAccessFile

/** What a song file says about itself. Empty text means the file says nothing there. */
data class SongTags(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val albumArtist: String = "",
    /** "3" or "3/12". */
    val track: String = "",
    val year: String = "",
    val genre: String = "",
    val comment: String = "",
    val lyrics: String = "",
    /** The cover picture as it is in the file, JPEG or PNG. */
    val cover: ByteArray? = null,
) {
    override fun equals(other: Any?) = other is SongTags && texts() == other.texts() && cover.contentEquals(other.cover)
    override fun hashCode() = texts().hashCode()
    private fun texts() = listOf(title, artist, album, albumArtist, track, year, genre, comment, lyrics)
}

/**
 * Reads and changes the tags of MP3 (ID3v2), FLAC and M4A files. The sound itself is copied byte for byte, and
 * everything in the tags that Strata doesn't know is kept. Changes go to a new file beside the old one, which
 * is read back and checked before it takes the old one's place, so a failure leaves the song as it was.
 */
object SongTagFiles {
    val types = setOf("mp3", "flac", "m4a", "m4b")

    fun canEdit(name: String): Boolean = name.substringAfterLast('.', "").lowercase() in types

    fun read(file: File): SongTags = RandomAccessFile(file, "r").use { open(it).tags }

    /** Puts [tags] into [file] in place of the ones it has. */
    fun write(file: File, tags: SongTags) {
        val made = File(file.parentFile, ".strata-tags-${System.nanoTime().toString(36)}")
        try {
            RandomAccessFile(file, "r").use { from ->
                val song = open(from)
                made.outputStream().buffered(1 shl 16).use { song.write(from, tags, it) }
                RandomAccessFile(made, "r").use { back ->
                    val again = open(back)
                    if (again.tags.tidied() != tags.tidied()) throw FileSystemException("The new tags didn't read back as they were typed, so the song was left as it was")
                    if (!sameSound(from, song.sound, back, again.sound)) throw FileSystemException("The sound didn't copy whole, so the song was left as it was")
                }
            }
            if (!made.renameTo(file)) {
                // Some storage won't rename over a file: copy over it instead.
                made.inputStream().use { i -> file.outputStream().use { i.copyTo(it) } }
            }
        } finally {
            made.delete()
        }
    }

    private fun SongTags.tidied() = copy(
        title = title.trim(), artist = artist.trim(), album = album.trim(), albumArtist = albumArtist.trim(),
        // "03/12" and "3/12" are the same track; an M4A keeps only the number.
        track = track.split('/').map { it.trim().trimStart('0') }.joinToString("/").trimEnd('/'),
        year = year.trim().take(4), genre = genre.trim(), comment = comment.trim(), lyrics = lyrics.replace("\r\n", "\n").trim(),
    )

    private fun sameSound(a: RandomAccessFile, ra: LongRange, b: RandomAccessFile, rb: LongRange): Boolean {
        val length = ra.last - ra.first
        if (length != rb.last - rb.first) return false
        val x = ByteArray(1 shl 16)
        val y = ByteArray(1 shl 16)
        var at = 0L
        while (at <= length) {
            val n = minOf(x.size.toLong(), length - at + 1).toInt()
            a.seek(ra.first + at); a.readFully(x, 0, n)
            b.seek(rb.first + at); b.readFully(y, 0, n)
            for (i in 0 until n) if (x[i] != y[i]) return false
            at += n
        }
        return true
    }

    /** One kind of song file: what its tags say, where its sound is, and how to write it with other tags. */
    private abstract class Song(val tags: SongTags, val sound: LongRange) {
        abstract fun write(from: RandomAccessFile, tags: SongTags, out: OutputStream)
    }

    private fun open(f: RandomAccessFile): Song {
        val head = ByteArray(12)
        f.seek(0)
        if (f.length() < 12) throw FileSystemException("That isn't a whole song file")
        f.readFully(head)
        val start = if (head.latin(0, 3) == "ID3") Id3.end(head) else 0L
        if (start + 4 <= f.length()) {
            f.seek(start)
            val mark = ByteArray(4).also(f::readFully)
            if (mark.latin(0, 4) == "fLaC") return Flac.open(f, start)
        }
        if (head.latin(4, 4) == "ftyp") return M4a.open(f)
        if (start > 0 || (head[0].toInt() and 0xFF) == 0xFF && (head[1].toInt() and 0xE0) == 0xE0) return Id3.open(f, start)
        throw FileSystemException("Strata can change the tags of MP3, M4A and FLAC songs. This file is something else.")
    }

    private fun ByteArray.latin(at: Int, n: Int) = String(this, at, n, Charsets.ISO_8859_1)
    private fun ByteArray.int(at: Int) = ((this[at].toInt() and 0xFF) shl 24) or ((this[at + 1].toInt() and 0xFF) shl 16) or
        ((this[at + 2].toInt() and 0xFF) shl 8) or (this[at + 3].toInt() and 0xFF)
    private fun ByteArray.long(at: Int) = (int(at).toLong() shl 32) or (int(at + 4).toLong() and 0xFFFFFFFFL)
    private fun ByteArray.littleInt(at: Int) = Integer.reverseBytes(int(at))
    private fun int4(n: Int) = byteArrayOf((n ushr 24).toByte(), (n ushr 16).toByte(), (n ushr 8).toByte(), n.toByte())
    private fun long8(n: Long) = int4((n ushr 32).toInt()) + int4(n.toInt())
    private fun little4(n: Int) = int4(Integer.reverseBytes(n))

    private fun RandomAccessFile.copy(from: Long, to: Long, out: OutputStream) {
        val buffer = ByteArray(1 shl 16)
        seek(from)
        var left = to - from
        while (left > 0) {
            val n = read(buffer, 0, minOf(buffer.size.toLong(), left).toInt())
            if (n < 0) throw FileSystemException("The song ends too early")
            out.write(buffer, 0, n)
            left -= n
        }
    }

    private fun mimeOf(picture: ByteArray) = if (picture.size > 4 && picture[0] == 0x89.toByte() && picture[1] == 'P'.code.toByte()) "image/png" else "image/jpeg"

    // ---- MP3: ID3v2 ----

    private object Id3 {
        class Frame(val id: String, val flags: ByteArray, val body: ByteArray)

        /** Where the sound starts, from the first ten bytes. */
        fun end(head: ByteArray): Long = 10L + safe(head, 6) + if (head[3].toInt() == 4 && (head[5].toInt() and 0x10) != 0) 10 else 0

        private fun safe(b: ByteArray, at: Int) = ((b[at].toInt() and 0x7F) shl 21) or ((b[at + 1].toInt() and 0x7F) shl 14) or
            ((b[at + 2].toInt() and 0x7F) shl 7) or (b[at + 3].toInt() and 0x7F)
        private fun safe4(n: Int) = byteArrayOf(((n ushr 21) and 0x7F).toByte(), ((n ushr 14) and 0x7F).toByte(), ((n ushr 7) and 0x7F).toByte(), (n and 0x7F).toByte())

        /** Takes out the zero bytes put after 255s so that old players don't mistake a tag for sound. */
        private fun joined(b: ByteArray): ByteArray {
            val out = ByteArrayOutputStream(b.size)
            var i = 0
            while (i < b.size) {
                out.write(b[i].toInt())
                if (b[i] == 0xFF.toByte() && i + 1 < b.size && b[i + 1].toInt() == 0) i++
                i++
            }
            return out.toByteArray()
        }

        private val OLD = mapOf(
            "TT2" to "TIT2", "TP1" to "TPE1", "TAL" to "TALB", "TP2" to "TPE2", "TRK" to "TRCK", "TYE" to "TYER", "TCO" to "TCON",
            "COM" to "COMM", "ULT" to "USLT", "TCM" to "TCOM", "TPA" to "TPOS", "TBP" to "TBPM", "TEN" to "TENC", "TSS" to "TSSE", "TCP" to "TCMP",
        )

        fun open(f: RandomAccessFile, start: Long): Song {
            var version = 3
            val frames = ArrayList<Frame>()
            if (start > 0) {
                val head = ByteArray(10)
                f.seek(0); f.readFully(head)
                version = head[3].toInt()
                if (version !in 2..4) throw FileSystemException("This song's tags are of a kind Strata doesn't know")
                if (start > f.length()) throw FileSystemException("This song's tags are damaged")
                var body = ByteArray(safe(head, 6)).also(f::readFully)
                val all = (head[5].toInt() and 0x80) != 0
                if (all && version < 4) body = joined(body)
                var at = 0
                if ((head[5].toInt() and 0x40) != 0 && version > 2 && body.size >= 4) at = if (version == 4) safe(body, 0) else body.int(0) + 4
                val short = version == 2
                val top = if (short) 6 else 10
                while (at + top <= body.size && body[at].toInt() != 0) {
                    val id = body.latin(at, if (short) 3 else 4)
                    val size = when (version) {
                        2 -> ((body[at + 3].toInt() and 0xFF) shl 16) or ((body[at + 4].toInt() and 0xFF) shl 8) or (body[at + 5].toInt() and 0xFF)
                        3 -> body.int(at + 4)
                        else -> safe(body, at + 4)
                    }
                    if (size < 0 || at + top + size > body.size || !id.all { it in 'A'..'Z' || it in '0'..'9' }) break
                    var data = body.copyOfRange(at + top, at + top + size)
                    val flags = if (short) ByteArray(2) else body.copyOfRange(at + 8, at + 10)
                    if (version == 4 && (all || (flags[1].toInt() and 2) != 0)) {
                        data = joined(data)
                        flags[1] = (flags[1].toInt() and 2.inv()).toByte()
                    }
                    if (!short) frames += Frame(id, flags, data)
                    else if (id == "PIC" && data.size > 6) {
                        // The old picture frame names its kind in three letters instead of a media type.
                        val mime = if (data.latin(1, 3) == "PNG") "image/png" else "image/jpeg"
                        frames += Frame("APIC", flags, byteArrayOf(data[0]) + mime.toByteArray() + 0 + data.copyOfRange(4, data.size))
                    } else OLD[id]?.let { frames += Frame(it, flags, data) }
                    at += top + size
                }
            }
            val tail = f.length().let { n ->
                if (n - start < 128) null else ByteArray(128).also { f.seek(n - 128); f.readFully(it) }.takeIf { it.latin(0, 3) == "TAG" }
            }
            val said = tags(frames).let { t -> if (frames.isEmpty() && tail != null) old(tail) else t }
            val soundEnd = f.length() - if (tail != null) 128 else 0
            return object : Song(said, start until soundEnd) {
                override fun write(from: RandomAccessFile, tags: SongTags, out: OutputStream) {
                    val to = if (version == 4) 4 else 3
                    val made = ByteArrayOutputStream()
                    fun frame(id: String, flags: ByteArray, body: ByteArray) {
                        made.write(id.toByteArray()); made.write(if (to == 4) safe4(body.size) else int4(body.size)); made.write(flags); made.write(body)
                    }
                    // What wasn't changed stays as it stands, with its full date or its several artists.
                    fun same(id: String): Boolean = frames.isNotEmpty() && when (id) {
                        "TIT2" -> tags.title.trim() == said.title
                        "TPE1" -> tags.artist.trim() == said.artist
                        "TALB" -> tags.album.trim() == said.album
                        "TPE2" -> tags.albumArtist.trim() == said.albumArtist
                        "TRCK" -> tags.track.trim() == said.track
                        "TYER", "TDRC" -> tags.year.trim() == said.year
                        "TCON" -> tags.genre.trim() == said.genre
                        "COMM" -> tags.comment.trim() == said.comment
                        "USLT" -> tags.lyrics.trim() == said.lyrics
                        "APIC" -> tags.cover.contentEquals(said.cover)
                        else -> true
                    }
                    for ((id, body) in encode(tags, to)) if (!same(id)) frame(id, ByteArray(2), body)
                    val shown = front(frames)
                    for (old in frames) {
                        // Only the picture that is replaced goes; a back cover stays.
                        if (same(old.id) || (old.id == "APIC" && old !== shown)) { frame(old.id, old.flags, old.body); continue }
                        // Comments programs leave for themselves (iTunes' volume notes) have a name; the person's have none.
                        if (old.id == "COMM" && describes(old.body).isNotEmpty()) frame(old.id, old.flags, old.body)
                    }
                    val size = made.size() + PADDING
                    if (size >= 1 shl 28) throw FileSystemException("That is too much for a song's tags; use a smaller picture")
                    out.write("ID3".toByteArray()); out.write(byteArrayOf(to.toByte(), 0, 0)); out.write(safe4(size))
                    made.writeTo(out)
                    out.write(ByteArray(PADDING))
                    from.copy(start, soundEnd, out)
                    if (tail != null) out.write(short(tags, tail))
                }
            }
        }

        private const val PADDING = 1024

        private fun charset(mark: Int) = when (mark) { 1 -> Charsets.UTF_16; 2 -> Charsets.UTF_16BE; 3 -> Charsets.UTF_8; else -> Charsets.ISO_8859_1 }

        private fun text(bytes: ByteArray, from: Int, mark: Int): String =
            if (from >= bytes.size) "" else String(bytes, from, bytes.size - from, charset(mark)).trimEnd('\u0000')

        /** Where the text that starts at [from] stops: at a zero, or two of them for the wide kinds. */
        private fun stop(b: ByteArray, from: Int, mark: Int): Pair<Int, Int> {
            if (mark == 1 || mark == 2) {
                var i = from
                while (i + 1 < b.size) { if (b[i].toInt() == 0 && b[i + 1].toInt() == 0) return i to i + 2; i += 2 }
            } else {
                for (i in from until b.size) if (b[i].toInt() == 0) return i to i + 1
            }
            return b.size to b.size
        }

        /** The name a comment or lyrics frame carries. */
        private fun describes(b: ByteArray): String {
            if (b.size < 5) return ""
            val (end, _) = stop(b, 4, b[0].toInt())
            return String(b, 4, end - 4, charset(b[0].toInt())).trim('\uFEFF', '\u0000', ' ')
        }

        /** A frame's bytes. A squeezed or locked frame can't be read here; it is kept as it is. */
        private fun plain(f: Frame) = f.body.takeIf { (f.flags[1].toInt() and 0xCD) == 0 && it.isNotEmpty() }

        /** A picture frame's kind (3 is the front cover) and its picture. */
        private fun picture(f: Frame): Pair<Int, ByteArray>? {
            val b = plain(f) ?: return null
            val (_, type) = stop(b, 1, 0)
            if (type + 1 >= b.size) return null
            val (_, data) = stop(b, type + 1, b[0].toInt())
            return if (data >= b.size) null else b[type].toInt() to b.copyOfRange(data, b.size)
        }

        private fun front(frames: List<Frame>): Frame? {
            val all = frames.filter { it.id == "APIC" }.mapNotNull { f -> picture(f)?.let { f to it.first } }
            return (all.firstOrNull { it.second == 3 } ?: all.firstOrNull())?.first
        }

        private fun tags(frames: List<Frame>): SongTags {
            fun first(id: String) = frames.firstOrNull { it.id == id }?.let { plain(it) }
            // Several artists in one frame are parted by zeros; a slash shows them all.
            fun say(id: String) = first(id)?.let { text(it, 1, it[0].toInt()).replace("\u0000", " / ").replace("\uFEFF", "").trim() }.orEmpty()
            fun long(id: String): String {
                val f = frames.filter { it.id == id }.mapNotNull { plain(it) }.filter { it.size > 4 }.firstOrNull { describes(it).isEmpty() } ?: return ""
                val mark = f[0].toInt()
                return text(f, stop(f, 4, mark).second, mark).replace("\r\n", "\n").replace('\r', '\n').replace("\uFEFF", "").trim()
            }
            val picture = front(frames)?.let(::picture)?.second
            return SongTags(
                say("TIT2"), say("TPE1"), say("TALB"), say("TPE2"), say("TRCK"),
                say("TDRC").take(4).ifEmpty { say("TYER") }, genre(say("TCON")), long("COMM"), long("USLT"), picture,
            )
        }

        /** "(17)" and "17" are Rock, by the old numbered list. */
        private fun genre(text: String): String {
            val number = Regex("^\\(?(\\d{1,3})\\)?$").find(text)?.groupValues?.get(1)?.toInt() ?: return text.replace(Regex("^\\(\\d+\\)(?=.)"), "")
            return GENRES.getOrNull(number) ?: text
        }

        private fun encode(t: SongTags, version: Int): List<Pair<String, ByteArray>> = buildList {
            val mark = if (version == 4) 3 else 1
            fun bytes(s: String) = if (version == 4) s.toByteArray() else byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + s.toByteArray(Charsets.UTF_16LE)
            val zero = if (version == 4) ByteArray(1) else ByteArray(2)
            fun say(id: String, s: String) { if (s.isNotBlank()) add(id to byteArrayOf(mark.toByte()) + bytes(s.trim())) }
            fun long(id: String, s: String) {
                if (s.isNotBlank()) add(id to byteArrayOf(mark.toByte()) + "eng".toByteArray() + (if (version == 4) zero else bytes("") + zero) + bytes(s.replace("\r\n", "\n").trim()))
            }
            say("TIT2", t.title); say("TPE1", t.artist); say("TALB", t.album); say("TPE2", t.albumArtist); say("TRCK", t.track)
            say(if (version == 4) "TDRC" else "TYER", t.year); say("TCON", t.genre)
            long("COMM", t.comment); long("USLT", t.lyrics)
            t.cover?.let { add("APIC" to byteArrayOf(0) + mimeOf(it).toByteArray() + 0 + 3 + 0 + it) }
        }

        /** The 128 bytes at a song's end that the oldest players read. */
        private fun short(t: SongTags, old: ByteArray): ByteArray {
            val b = old.copyOf()
            fun put(at: Int, n: Int, s: String) {
                val text = s.trim().map { if (it.code < 256) it else '?' }.joinToString("").toByteArray(Charsets.ISO_8859_1)
                for (i in 0 until n) b[at + i] = text.getOrElse(i) { 0 }
            }
            put(3, 30, t.title); put(33, 30, t.artist); put(63, 30, t.album); put(93, 4, t.year); put(97, 28, t.comment)
            b[125] = 0
            b[126] = (t.track.substringBefore('/').trim().toIntOrNull()?.takeIf { it in 1..255 } ?: 0).toByte()
            b[127] = GENRES.indexOfFirst { it.equals(t.genre.trim(), ignoreCase = true) }.let { if (it < 0) 255 else it }.toByte()
            return b
        }

        private fun old(b: ByteArray): SongTags {
            fun get(at: Int, n: Int) = b.latin(at, n).substringBefore('\u0000').trim()
            val track = if (b[125].toInt() == 0) b[126].toInt() and 0xFF else 0
            return SongTags(get(3, 30), get(33, 30), get(63, 30), "", if (track > 0) "$track" else "", get(93, 4), GENRES.getOrNull(b[127].toInt() and 0xFF).orEmpty(), get(97, if (track > 0) 28 else 30))
        }

        private val GENRES = (
            "Blues|Classic Rock|Country|Dance|Disco|Funk|Grunge|Hip-Hop|Jazz|Metal|New Age|Oldies|Other|Pop|R&B|Rap|Reggae|Rock|Techno|Industrial|" +
                "Alternative|Ska|Death Metal|Pranks|Soundtrack|Euro-Techno|Ambient|Trip-Hop|Vocal|Jazz+Funk|Fusion|Trance|Classical|Instrumental|Acid|House|" +
                "Game|Sound Clip|Gospel|Noise|AlternRock|Bass|Soul|Punk|Space|Meditative|Instrumental Pop|Instrumental Rock|Ethnic|Gothic|Darkwave|" +
                "Techno-Industrial|Electronic|Pop-Folk|Eurodance|Dream|Southern Rock|Comedy|Cult|Gangsta|Top 40|Christian Rap|Pop/Funk|Jungle|" +
                "Native American|Cabaret|New Wave|Psychadelic|Rave|Showtunes|Trailer|Lo-Fi|Tribal|Acid Punk|Acid Jazz|Polka|Retro|Musical|Rock & Roll|Hard Rock"
            ).split('|')
    }

    // ---- FLAC ----

    private object Flac {
        fun open(f: RandomAccessFile, start: Long): Song {
            class Block(val type: Int, val body: ByteArray)
            val blocks = ArrayList<Block>()
            f.seek(start + 4)
            while (true) {
                val head = ByteArray(4).also(f::readFully)
                val size = head.int(0) and 0xFFFFFF
                if (f.filePointer + size > f.length()) throw FileSystemException("This song's tags are damaged")
                blocks += Block(head[0].toInt() and 0x7F, ByteArray(size).also(f::readFully))
                if ((head[0].toInt() and 0x80) != 0) break
            }
            val soundAt = f.filePointer
            var maker = "Strata"
            val notes = ArrayList<Pair<String, String>>()
            blocks.firstOrNull { it.type == 4 }?.body?.let { b ->
                var at = 0
                fun say(): String {
                    val n = b.littleInt(at)
                    if (n < 0 || at + 4 + n > b.size) throw FileSystemException("This song's tags are damaged")
                    return String(b, at + 4, n, Charsets.UTF_8).also { at += 4 + n }
                }
                maker = say()
                val count = b.littleInt(at); at += 4
                repeat(count) { val s = say(); notes += s.substringBefore('=') to s.substringAfter('=', "") }
            }
            fun get(vararg keys: String) = keys.firstNotNullOfOrNull { k -> notes.filter { it.first.equals(k, true) }.map { it.second }.filter { it.isNotBlank() }.takeIf { it.isNotEmpty() } }
                ?.joinToString(" / ")?.replace("\r\n", "\n")?.trim().orEmpty()
            val total = get("TRACKTOTAL", "TOTALTRACKS")
            val track = get("TRACKNUMBER").let { if (it.isNotEmpty() && '/' !in it && total.isNotEmpty()) "$it/$total" else it }
            class Picture(val block: Block, val type: Int, val data: ByteArray)
            val pictures = blocks.filter { it.type == 6 }.mapNotNull { block ->
                runCatching {
                    val b = block.body
                    var at = 4
                    at += 4 + b.int(at)
                    at += 4 + b.int(at) + 16
                    Picture(block, b.int(0), b.copyOfRange(at + 4, at + 4 + b.int(at)))
                }.getOrNull()
            }
            val front = pictures.firstOrNull { it.type == 3 } ?: pictures.firstOrNull()
            val said = SongTags(
                get("TITLE"), get("ARTIST"), get("ALBUM"), get("ALBUMARTIST", "ALBUM ARTIST"), track, get("DATE", "YEAR").take(4), get("GENRE"),
                get("COMMENT", "DESCRIPTION"), get("LYRICS", "UNSYNCEDLYRICS"), front?.data,
            )
            val ours = setOf("TITLE", "ARTIST", "ALBUM", "ALBUMARTIST", "ALBUM ARTIST", "TRACKNUMBER", "TRACKTOTAL", "TOTALTRACKS", "DATE", "YEAR", "GENRE", "COMMENT", "DESCRIPTION", "LYRICS", "UNSYNCEDLYRICS")
            return object : Song(said, soundAt until f.length()) {
                override fun write(from: RandomAccessFile, tags: SongTags, out: OutputStream) {
                    val lines = buildList {
                        fun put(key: String, value: String, was: String) {
                            // What wasn't changed goes back as it stood: a full date, or several artists on lines of their own.
                            if (value.trim() == was && key != "TRACKNUMBER") {
                                val group = when (key) { "ALBUMARTIST" -> setOf(key, "ALBUM ARTIST"); "DATE" -> setOf(key, "YEAR"); "COMMENT" -> setOf(key, "DESCRIPTION"); "LYRICS" -> setOf(key, "UNSYNCEDLYRICS"); else -> setOf(key) }
                                notes.filter { it.first.uppercase() in group }.forEach { add("${it.first}=${it.second}") }
                            } else if (value.isNotBlank()) add("$key=${value.replace("\r\n", "\n").trim()}")
                        }
                        put("TITLE", tags.title, said.title); put("ARTIST", tags.artist, said.artist); put("ALBUM", tags.album, said.album)
                        put("ALBUMARTIST", tags.albumArtist, said.albumArtist)
                        put("TRACKNUMBER", tags.track.substringBefore('/'), ""); put("TRACKTOTAL", tags.track.substringAfter('/', ""), "")
                        put("DATE", tags.year, said.year); put("GENRE", tags.genre, said.genre); put("COMMENT", tags.comment, said.comment); put("LYRICS", tags.lyrics, said.lyrics)
                        notes.filter { it.first.uppercase() !in ours }.forEach { add("${it.first}=${it.second}") }
                    }
                    val words = ByteArrayOutputStream()
                    fun say(s: String) { val b = s.toByteArray(); words.write(little4(b.size)); words.write(b) }
                    say(maker); words.write(little4(lines.size)); lines.forEach(::say)
                    val made = ArrayList<Pair<Int, ByteArray>>()
                    // The first block says how the sound is stored and has to stay first.
                    val sameCover = tags.cover.contentEquals(said.cover)
                    for (b in blocks) if (b.type != 1 && b.type != 4 && (sameCover || b !== front?.block)) made += b.type to b.body
                    made.add(1.coerceAtMost(made.size), 4 to words.toByteArray())
                    if (!sameCover) tags.cover?.let { p ->
                        val mime = mimeOf(p).toByteArray()
                        made += 6 to int4(3) + int4(mime.size) + mime + int4(0) + ByteArray(16) + int4(p.size) + p
                    }
                    made += 1 to ByteArray(2048)
                    out.write("fLaC".toByteArray())
                    made.forEachIndexed { i, (type, body) ->
                        if (body.size > 0xFFFFFF) throw FileSystemException("That is too much for a song's tags; use a smaller picture")
                        out.write(int4(body.size or ((type or if (i == made.lastIndex) 0x80 else 0) shl 24)))
                        out.write(body)
                    }
                    from.copy(soundAt, from.length(), out)
                }
            }
        }
    }

    // ---- M4A ----

    private object M4a {
        class Box(val type: String, val at: Long, val head: Int, val size: Long)

        private fun boxes(f: RandomAccessFile): List<Box> = buildList {
            var at = 0L
            while (at + 8 <= f.length()) {
                f.seek(at)
                val h = ByteArray(8).also(f::readFully)
                val small = h.int(0).toLong() and 0xFFFFFFFFL
                val (head, size) = when (small) {
                    1L -> 16 to ByteArray(8).also(f::readFully).long(0)
                    0L -> 8 to f.length() - at
                    else -> 8 to small
                }
                if (size < head || at + size > f.length()) throw FileSystemException("This song file is damaged")
                add(Box(h.latin(4, 4), at, head, size))
                at += size
            }
        }

        /** The boxes inside [b] between two places, as type, start and end (heads included). */
        private fun inside(b: ByteArray, from: Int, to: Int): List<Triple<String, Int, Int>> = buildList {
            var at = from
            while (at + 8 <= to) {
                val size = b.int(at)
                if (size < 8 || at + size > to) break
                add(Triple(b.latin(at + 4, 4), at, at + size))
                at += size
            }
        }

        private fun box(type: String, body: ByteArray) = int4(body.size + 8) + type.toByteArray(Charsets.ISO_8859_1) + body

        private fun metaStart(b: ByteArray, at: Int) = if (b.latin(at + 12, 4) == "hdlr") at + 8 else at + 12

        fun open(f: RandomAccessFile): Song {
            val top = boxes(f)
            if (top.any { it.type == "moof" }) throw FileSystemException("This song is stored in pieces, as streams are. Its tags can't be changed.")
            val place = top.singleOrNull { it.type == "moov" } ?: throw FileSystemException("This song file is damaged")
            if (place.size > 256L shl 20 || place.head != 8) throw FileSystemException("This song file is too unusual to change")
            val moov = ByteArray(place.size.toInt()).also { f.seek(place.at); f.readFully(it) }
            val items = LinkedHashMap<String, MutableList<ByteArray>>()
            inside(moov, 8, moov.size).firstOrNull { it.first == "udta" }?.let { u ->
                inside(moov, u.second + 8, u.third).firstOrNull { it.first == "meta" }?.let { m ->
                    inside(moov, metaStart(moov, m.second), m.third).firstOrNull { it.first == "ilst" }?.let { l ->
                        for ((type, a, z) in inside(moov, l.second + 8, l.third)) items.getOrPut(type) { ArrayList() } += moov.copyOfRange(a, z)
                    }
                }
            }
            /** The bytes an item holds, without its heads. */
            fun data(item: ByteArray): ByteArray? = inside(item, 8, item.size).firstOrNull { it.first == "data" && it.third - it.second >= 16 }?.let { item.copyOfRange(it.second + 16, it.third) }
            fun say(type: String) = items[type]?.mapNotNull(::data)?.joinToString(" / ") { it.decodeToString() }?.replace("\r\n", "\n")?.replace('\r', '\n')?.trim().orEmpty()
            val track = items["trkn"]?.firstOrNull()?.let(::data)?.takeIf { it.size >= 6 }?.let { b ->
                val n = b.int(0) and 0xFFFF
                val of = b.int(2) and 0xFFFF
                if (n == 0) "" else if (of == 0) "$n" else "$n/$of"
            }.orEmpty()
            val said = SongTags(
                say("\u00A9nam"), say("\u00A9ART"), say("\u00A9alb"), say("aART"), track, say("\u00A9day").take(4), say("\u00A9gen"), say("\u00A9cmt"), say("\u00A9lyr"),
                items["covr"]?.firstOrNull()?.let(::data)?.takeIf { it.isNotEmpty() },
            )
            val sound = top.filter { it.type == "mdat" }.maxByOrNull { it.size } ?: throw FileSystemException("There is no sound in this file")
            return object : Song(said, sound.at + sound.head until sound.at + sound.size) {
                override fun write(from: RandomAccessFile, tags: SongTags, out: OutputStream) {
                    fun item(type: String, kind: Int, data: ByteArray) = box(type, box("data", int4(kind) + ByteArray(4) + data))
                    val made = LinkedHashMap(items)
                    fun put(type: String, value: String, was: String) {
                        if (value.trim() == was) return
                        if (value.isBlank()) made.remove(type) else made[type] = mutableListOf(item(type, 1, value.replace("\r\n", "\n").trim().toByteArray()))
                    }
                    put("\u00A9nam", tags.title, said.title); put("\u00A9ART", tags.artist, said.artist); put("\u00A9alb", tags.album, said.album)
                    put("aART", tags.albumArtist, said.albumArtist); put("\u00A9day", tags.year, said.year)
                    put("\u00A9cmt", tags.comment, said.comment); put("\u00A9lyr", tags.lyrics, said.lyrics)
                    if (tags.genre.trim() != said.genre) made.remove("gnre")
                    put("\u00A9gen", tags.genre, said.genre)
                    if (tags.track.trim() != said.track) {
                        val n = tags.track.substringBefore('/').trim().toIntOrNull()?.takeIf { it in 1..65535 }
                        val of = tags.track.substringAfter('/', "").trim().toIntOrNull()?.takeIf { it in 1..65535 } ?: 0
                        if (tags.track.isBlank()) made.remove("trkn")
                        else made["trkn"] = mutableListOf(item("trkn", 0, int4(n ?: throw FileSystemException("The track is a number, such as 3 or 3/12")) + byteArrayOf((of ushr 8).toByte(), of.toByte(), 0, 0)))
                    }
                    if (!tags.cover.contentEquals(said.cover)) {
                        val p = tags.cover
                        if (p == null) made.remove("covr") else made["covr"] = mutableListOf(item("covr", if (mimeOf(p) == "image/png") 14 else 13, p))
                    }
                    val list = box("ilst", made.values.flatten().fold(ByteArrayOutputStream()) { o, b -> o.write(b); o }.toByteArray())
                    val fresh = rebuilt(moov, list)
                    // What stands after the index moves by as much as the index grew, and the index says where the sound is.
                    val grown = (fresh.size - moov.size).toLong()
                    shift(fresh, 8, fresh.size, place.at, grown)
                    from.copy(0, place.at, out)
                    out.write(fresh)
                    from.copy(place.at + place.size, from.length(), out)
                }
            }
        }

        /** [moov] with [list] as its list of tags, making the boxes round it if they aren't there. */
        private fun rebuilt(moov: ByteArray, list: ByteArray): ByteArray {
            val hdlr = box("hdlr", ByteArray(8) + "mdirappl".toByteArray() + ByteArray(9))
            val out = ByteArrayOutputStream()
            var done = false
            for ((type, a, z) in inside(moov, 8, moov.size)) {
                if (type != "udta" || done) { out.write(moov, a, z - a); continue }
                done = true
                val udta = ByteArrayOutputStream()
                var had = false
                for ((t, x, y) in inside(moov, a + 8, z)) {
                    if (t != "meta" || had) { udta.write(moov, x, y - x); continue }
                    had = true
                    val start = metaStart(moov, x)
                    val meta = ByteArrayOutputStream()
                    meta.write(moov, x + 8, start - x - 8)
                    val kept = inside(moov, start, y).filter { it.first != "ilst" && it.first != "free" }
                    if (kept.none { it.first == "hdlr" }) meta.write(hdlr)
                    for ((_, p, q) in kept) meta.write(moov, p, q - p)
                    meta.write(list)
                    udta.write(box("meta", meta.toByteArray()))
                }
                if (!had) udta.write(box("meta", ByteArray(4) + hdlr + list))
                out.write(box("udta", udta.toByteArray()))
            }
            if (!done) out.write(box("udta", box("meta", ByteArray(4) + hdlr + list)))
            return box("moov", out.toByteArray())
        }

        private val HOLDERS = setOf("trak", "mdia", "minf", "stbl")

        private fun shift(b: ByteArray, from: Int, to: Int, after: Long, by: Long) {
            if (by == 0L) return
            for ((type, a, z) in inside(b, from, to)) when (type) {
                in HOLDERS -> shift(b, a + 8, z, after, by)
                "stco" -> repeat(minOf(b.int(a + 12), (z - a - 16) / 4)) { i ->
                    val at = a + 16 + i * 4
                    val was = b.int(at).toLong() and 0xFFFFFFFFL
                    if (was > after) {
                        if (was + by > 0xFFFFFFFFL) throw FileSystemException("This song file is too large to change")
                        int4((was + by).toInt()).copyInto(b, at)
                    }
                }
                "co64" -> repeat(minOf(b.int(a + 12), (z - a - 16) / 8)) { i ->
                    val at = a + 16 + i * 8
                    val was = b.long(at)
                    if (was > after) long8(was + by).copyInto(b, at)
                }
            }
        }
    }
}

/** Lyrics with times, from a .lrc file: each line and when it is sung, in milliseconds. */
object Lyrics {
    private val STAMP = Regex("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?]")

    /** The timed lines in order, or an empty list when [text] has no times. */
    fun timed(text: String): List<Pair<Long, String>> {
        val offset = Regex("\\[offset:\\s*([+-]?\\d+)\\s*]", RegexOption.IGNORE_CASE).find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0
        return text.lines().flatMap { line ->
            val stamps = STAMP.findAll(line).toList()
            val words = STAMP.replace(line, "").trim()
            stamps.map { m ->
                val (min, sec, part) = m.destructured
                val ms = min.toLong() * 60_000 + sec.toLong() * 1000 + if (part.isEmpty()) 0 else part.padEnd(3, '0').toLong()
                (ms - offset).coerceAtLeast(0) to words
            }
        }.sortedBy { it.first }
    }

    /** Which of [lines] is being sung at [now], or -1 before the first. */
    fun at(lines: List<Pair<Long, String>>, now: Long): Int = lines.indexOfLast { it.first <= now }
}

package app.strata.vfs

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ArchivesTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun sampleTree(): File {
        val dir = tmp.newFolder("photos")
        File(dir, "a.txt").writeText("alpha")
        File(dir, "sub").mkdir()
        File(dir, "sub/b.txt").writeText("bravo bravo")
        File(dir, "empty").mkdir()
        return dir
    }

    @Test
    fun zipRoundTrip() = runTest {
        val dir = sampleTree()
        val zip = File(tmp.root, "out.zip")
        val packed = zip.outputStream().use { Archives.zip(LocalFileSystem(), listOf(dir.path), it) }
        assertEquals(2, packed)

        val listing = Archives.list(zip)
        assertEquals(2, listing.fileCount)
        assertEquals(16L, listing.totalBytes)
        assertEquals(listOf("photos"), listing.list("/").map { it.name })
        assertEquals(setOf("a.txt", "sub", "empty"), listing.list("/photos").map { it.name }.toSet())
        assertTrue(listing.list("/photos").first { it.name == "sub" }.isDirectory)

        val target = File(tmp.root, "unpacked")
        assertEquals(2, Archives.extract(zip, target))
        assertEquals("bravo bravo", File(target, "photos/sub/b.txt").readText())
        assertTrue(File(target, "photos/empty").isDirectory)

        val only = File(tmp.root, "only")
        assertEquals(1, Archives.extract(zip, only, only = setOf("/photos/sub")))
        assertTrue(File(only, "photos/sub/b.txt").exists())
        assertTrue(!File(only, "photos/a.txt").exists())

        assertEquals("alpha", Archives.read(zip, "/photos/a.txt", 100)?.decodeToString())
        assertEquals("al", Archives.read(zip, "/photos/a.txt", 2)?.decodeToString())
        assertNull(Archives.read(zip, "/photos/missing", 100))
    }

    @Test
    fun addsFilesToEachWritableFormat() = runTest {
        val dir = sampleTree()
        val extra = tmp.newFolder("extra")
        File(extra, "c.txt").writeText("charlie")
        File(extra, "a.txt").writeText("alpha again")
        for (format in Archives.PackFormat.entries) {
            val file = File(tmp.root, "add.${format.ending}")
            file.outputStream().use { Archives.pack(LocalFileSystem(), listOf(dir.path), format, it, scratch = tmp.root) }
            val grown = File(tmp.root, "grown.${format.ending}")
            // One new file at the top, and one that replaces photos/a.txt.
            val written = grown.outputStream().use {
                Archives.add(
                    file, LocalFileSystem(),
                    listOf(File(extra, "c.txt").path, File(extra, "a.txt").path), "photos", it, scratch = tmp.root,
                )
            }
            assertEquals(format.name, 3, written)
            val listing = Archives.list(grown)
            assertEquals(format.name, setOf("a.txt", "c.txt", "sub", "empty"), listing.list("/photos").map { it.name }.toSet())
            assertEquals(format.name, "alpha again", Archives.read(grown, "/photos/a.txt", 100)?.decodeToString())
            assertEquals(format.name, "bravo bravo", Archives.read(grown, "/photos/sub/b.txt", 100)?.decodeToString())
            assertEquals(format.name, "charlie", Archives.read(grown, "/photos/c.txt", 100)?.decodeToString())
        }
        assertNull(Archives.addableFormat("old.rar"))
    }

    @Test
    fun packsSevenZAndTars() = runTest {
        val dir = sampleTree()
        for (format in listOf(Archives.PackFormat.SEVEN_Z, Archives.PackFormat.TAR_GZ, Archives.PackFormat.TAR_XZ)) {
            val file = File(tmp.root, "out.${format.ending}")
            val packed = file.outputStream().use { Archives.pack(LocalFileSystem(), listOf(dir.path), format, it, scratch = tmp.root) }
            assertEquals(format.name, 2, packed)
            val listing = Archives.list(file)
            assertEquals(format.name, 2, listing.fileCount)
            assertEquals(format.name, setOf("a.txt", "sub", "empty"), listing.list("/photos").map { it.name }.toSet())
            assertEquals(format.name, "bravo bravo", Archives.read(file, "/photos/sub/b.txt", 100)?.decodeToString())
            val target = File(tmp.root, "unpacked-${format.name}")
            assertEquals(format.name, 2, Archives.extract(file, target))
            assertEquals(format.name, "alpha", File(target, "photos/a.txt").readText())
            assertTrue(format.name, File(target, "photos/empty").isDirectory)
        }
        // The 7z was made in a temporary file that is gone again.
        assertTrue(tmp.root.listFiles()!!.none { it.name.startsWith("pack") })
    }

    @Test
    fun namesThatClimbOutStayInside() {
        val zip = File(tmp.root, "evil.zip")
        ZipOutputStream(zip.outputStream()).use {
            it.putNextEntry(ZipEntry("../../escape.txt"))
            it.write("x".toByteArray())
            it.closeEntry()
            it.putNextEntry(ZipEntry("deep\\win.txt"))
            it.write("y".toByteArray())
            it.closeEntry()
        }
        val target = File(tmp.root, "safe")
        Archives.extract(zip, target)
        assertTrue(File(target, "escape.txt").exists())
        assertTrue(File(target, "deep/win.txt").exists())
        assertTrue(!File(tmp.root.parentFile, "escape.txt").exists())
    }

    @Test
    fun tarGzAndPlainGz() {
        val tgz = File(tmp.root, "bundle.tar.gz")
        TarArchiveOutputStream(GZIPOutputStream(tgz.outputStream())).use { tar ->
            val data = "hello tar".toByteArray()
            tar.putArchiveEntry(TarArchiveEntry("docs/readme.md").apply { size = data.size.toLong() })
            tar.write(data)
            tar.closeArchiveEntry()
        }
        val listing = Archives.list(tgz)
        assertEquals(listOf("docs"), listing.list("/").map { it.name })
        assertEquals(9L, listing.list("/docs").single().size)
        val target = File(tmp.root, "tar-out")
        assertEquals(1, Archives.extract(tgz, target))
        assertEquals("hello tar", File(target, "docs/readme.md").readText())

        val gz = File(tmp.root, "notes.txt.gz")
        GZIPOutputStream(gz.outputStream()).use { it.write("just one".toByteArray()) }
        assertEquals(listOf("notes.txt"), Archives.list(gz).list("/").map { it.name })
        val single = File(tmp.root, "gz-out")
        Archives.extract(gz, single)
        assertEquals("just one", File(single, "notes.txt").readText())
    }

    @Test
    fun sevenZ() {
        val file = File(tmp.root, "pack.7z")
        val source = File(tmp.root, "seven.txt").apply { writeText("seven zip") }
        val second = File(tmp.root, "two.txt").apply { writeText("second") }
        SevenZOutputFile(file).use { out ->
            for ((f, name) in listOf(source to "dir/seven.txt", second to "two.txt")) {
                out.putArchiveEntry(out.createArchiveEntry(f, name))
                out.write(f.readBytes())
                out.closeArchiveEntry()
            }
        }
        val listing = Archives.list(file)
        assertEquals(setOf("dir", "two.txt"), listing.list("/").map { it.name }.toSet())
        val target = File(tmp.root, "7z-out")
        assertEquals(2, Archives.extract(file, target))
        assertEquals("seven zip", File(target, "dir/seven.txt").readText())
        assertEquals("second", Archives.read(file, "/two.txt", 100)?.decodeToString())
    }

    @Test
    fun formats() {
        assertEquals(Archives.Format.TAR_GZ, Archives.format("A.TGZ"))
        assertEquals(Archives.Format.GZ, Archives.format("log.gz"))
        assertEquals(Archives.Format.RAR, Archives.format("movie.rar"))
        assertNull(Archives.format("movie.mkv"))
        assertEquals("backup", Archives.baseName("backup.tar.xz"))
        assertEquals("My Files", Archives.baseName("My Files.zip"))
    }

    @Test fun lockedZipNeedsItsPassword() = runTest {
        val dir = tmp.newFolder("secret")
        File(dir, "a.txt").writeText("alpha")
        File(dir, "sub").mkdirs()
        File(dir, "sub/b.bin").writeBytes(ByteArray(70_000) { (it % 251).toByte() })
        val zip = File(tmp.root, "locked.zip")
        val packed = zip.outputStream().use { Archives.zip(LocalFileSystem(), listOf(dir.path), it, password = "s3cret pä") }
        assertEquals(2, packed)

        // Names can be listed without the password, and the listing says it is locked.
        val listing = Archives.list(zip)
        assertEquals(true, listing.locked)
        assertEquals(listOf("a.txt", "sub"), listing.list("/secret").map { it.name }.sorted())
        assertEquals(false, Archives.list(File(tmp.root, "plain.zip").also { plain ->
            plain.outputStream().use { Archives.zip(LocalFileSystem(), listOf(dir.path), it) }
        }).locked)

        val target = tmp.newFolder("out")
        try {
            Archives.extract(zip, target); org.junit.Assert.fail()
        } catch (_: PasswordNeededException) {
        }
        try {
            Archives.extract(zip, target, password = "wrong"); org.junit.Assert.fail()
        } catch (_: WrongPasswordException) {
        }
        // Nothing half-written is left behind by the failed tries.
        assertEquals(false, File(target, "secret/a.txt").exists())

        assertEquals(2, Archives.extract(zip, target, password = "s3cret pä"))
        assertEquals("alpha", File(target, "secret/a.txt").readText())
        assertEquals(70_000L, File(target, "secret/sub/b.bin").length())
        assertEquals("alpha", Archives.read(zip, "/secret/a.txt", 100, password = "s3cret pä")?.decodeToString())
    }

    /** A zip whose files are stored as they are, so a file's bytes can be found and spoiled. */
    private fun storedZip(name: String, files: Map<String, String>): File {
        val out = File(tmp.root, name)
        ZipOutputStream(out.outputStream()).use { zip ->
            for ((n, text) in files) {
                val bytes = text.toByteArray()
                val crc = java.util.zip.CRC32().apply { update(bytes) }
                zip.putNextEntry(ZipEntry(n).apply { method = ZipEntry.STORED; size = bytes.size.toLong(); compressedSize = size; this.crc = crc.value })
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return out
    }

    @Test fun testPassesAGoodArchive() {
        val result = Archives.test(storedZip("good.zip", mapOf("a.txt" to "alpha alpha", "b.txt" to "bravo")))
        assertTrue(result.ok)
        assertEquals(2, result.files)
        assertEquals(16L, result.bytes)
    }

    @Test fun testFindsTheDamagedFileAndReadsTheRest() {
        val zip = storedZip("bad.zip", mapOf("a.txt" to "alpha alpha", "b.txt" to "bravo"))
        val bytes = zip.readBytes()
        val at = String(bytes, Charsets.ISO_8859_1).indexOf("alpha alpha")
        bytes[at] = 'X'.code.toByte()
        zip.writeBytes(bytes)
        val result = Archives.test(zip)
        assertEquals(listOf("/a.txt"), result.problems.map { it.first })
        assertEquals(2, result.files)
    }

    @Test fun testCatchesACutShortGz() {
        val gz = File(tmp.root, "notes.txt.gz")
        GZIPOutputStream(gz.outputStream()).use { it.write(ByteArray(50_000) { i -> (i * 7).toByte() }) }
        gz.writeBytes(gz.readBytes().copyOf(gz.length().toInt() - 20))
        assertTrue(!Archives.test(gz).ok)
    }

    @Test fun insidePathsSplitBack() {
        val p = Archives.insidePath("/sdcard/Download/a b.zip", "/photos/x.jpg")
        assertEquals("/sdcard/Download/a b.zip!/photos/x.jpg", p)
        assertEquals("/sdcard/Download/a b.zip" to "/photos/x.jpg", Archives.splitInside(p))
        assertNull(Archives.splitInside("/sdcard/Download/odd!/name.txt"))
    }

    @Test fun searchFindsNamesInsideArchives() = runTest {
        val dir = tmp.newFolder("findme")
        val zip = File(dir, "pack.zip")
        ZipOutputStream(zip.outputStream()).use { z ->
            z.putNextEntry(ZipEntry("docs/report-2024.pdf")); z.write(ByteArray(10)); z.closeEntry()
            z.putNextEntry(ZipEntry("other.txt")); z.write(ByteArray(3)); z.closeEntry()
        }
        val fs = LocalFileSystem()
        val plain = fs.search(dir.path.replace('\\', '/'), SearchQuery(name = "report")).toList()
        assertTrue(plain.isEmpty())
        val inside = fs.search(dir.path.replace('\\', '/'), SearchQuery(name = "report", insideArchives = true)).toList()
        assertEquals(listOf("report-2024.pdf"), inside.map { it.name })
        assertTrue(inside[0].path.endsWith("pack.zip!/docs/report-2024.pdf"))
    }

    @Test fun zstdLz4DebAndCpio() {
        fun tarBytes(): ByteArray {
            val out = java.io.ByteArrayOutputStream()
            TarArchiveOutputStream(out).use { tar ->
                val data = "inside".toByteArray()
                tar.putArchiveEntry(TarArchiveEntry("dir/hello.txt").apply { size = data.size.toLong() }); tar.write(data); tar.closeArchiveEntry()
            }
            return out.toByteArray()
        }
        val zst = File(tmp.root, "pack.tar.zst")
        com.github.luben.zstd.ZstdOutputStream(zst.outputStream()).use { it.write(tarBytes()) }
        assertEquals(listOf("hello.txt"), Archives.list(zst).list("/dir").map { it.name })
        assertTrue(Archives.test(zst).ok)

        val lz4 = File(tmp.root, "notes.txt.lz4")
        org.apache.commons.compress.compressors.lz4.FramedLZ4CompressorOutputStream(lz4.outputStream()).use { it.write("four".toByteArray()) }
        assertEquals("four", String(Archives.read(lz4, "/notes.txt", 100)!!))

        val deb = File(tmp.root, "tool.deb")
        org.apache.commons.compress.archivers.ar.ArArchiveOutputStream(deb.outputStream()).use { ar ->
            for ((n, text) in listOf("debian-binary" to "2.0\n", "data.tar" to "x")) {
                val b = text.toByteArray()
                ar.putArchiveEntry(org.apache.commons.compress.archivers.ar.ArArchiveEntry(n, b.size.toLong())); ar.write(b); ar.closeArchiveEntry()
            }
        }
        assertEquals(listOf("data.tar", "debian-binary"), Archives.list(deb).list("/").map { it.name }.sorted())

        val cpio = File(tmp.root, "init.cpio")
        org.apache.commons.compress.archivers.cpio.CpioArchiveOutputStream(cpio.outputStream()).use { c ->
            val b = "boot".toByteArray()
            c.putArchiveEntry(org.apache.commons.compress.archivers.cpio.CpioArchiveEntry("init.rc", b.size.toLong()).apply { mode = org.apache.commons.compress.archivers.cpio.CpioConstants.C_ISREG.toLong() or 420L })
            c.write(b); c.closeArchiveEntry()
        }
        assertEquals(listOf("init.rc"), Archives.list(cpio).list("/").map { it.name })
    }

    /** A tiny ISO 9660 image with one folder and one file, built by hand. */
    private fun tinyIso(): File {
        val sector = 2048
        val img = ByteArray(sector * 21)
        fun le32(at: Int, v: Int) { for (i in 0..3) img[at + i] = (v shr (8 * i)).toByte() }
        fun be32(at: Int, v: Int) { for (i in 0..3) img[at + 3 - i] = (v shr (8 * i)).toByte() }
        fun record(at: Int, name: ByteArray, lba: Int, size: Int, dir: Boolean): Int {
            val len = 33 + name.size + (if (name.size % 2 == 0) 1 else 0)
            img[at] = len.toByte()
            le32(at + 2, lba); be32(at + 6, lba); le32(at + 10, size); be32(at + 14, size)
            img[at + 18] = 126; img[at + 19] = 5; img[at + 20] = 4
            img[at + 25] = if (dir) 2 else 0
            img[at + 32] = name.size.toByte()
            name.copyInto(img, at + 33)
            return len
        }
        val pvd = 16 * sector
        img[pvd] = 1; "CD001".toByteArray().copyInto(img, pvd + 1); img[pvd + 6] = 1
        record(pvd + 156, byteArrayOf(0), 18, sector, true)
        val term = 17 * sector
        img[term] = 255.toByte(); "CD001".toByteArray().copyInto(img, term + 1)
        // Root: ".", "..", DOCS (folder at 19).
        var at = 18 * sector
        at += record(at, byteArrayOf(0), 18, sector, true)
        at += record(at, byteArrayOf(1), 18, sector, true)
        record(at, "DOCS".toByteArray(), 19, sector, true)
        // DOCS: ".", "..", HELLO.TXT;1 (at 20).
        val text = "hello from a disc".toByteArray()
        at = 19 * sector
        at += record(at, byteArrayOf(0), 19, sector, true)
        at += record(at, byteArrayOf(1), 18, sector, true)
        record(at, "HELLO.TXT;1".toByteArray(), 20, text.size, false)
        text.copyInto(img, 20 * sector)
        return File(tmp.root, "disc.iso").apply { writeBytes(img) }
    }

    @Test
    fun readsIsoImages() {
        val iso = tinyIso()
        val listing = Archives.list(iso)
        assertEquals(listOf("DOCS"), listing.list("/").map { it.name })
        assertEquals(listOf("HELLO.TXT"), listing.list("/DOCS").map { it.name })
        assertEquals("hello from a disc", String(Archives.read(iso, "/DOCS/HELLO.TXT", 1000)!!))
        val out = tmp.newFolder("iso-out")
        assertEquals(1, Archives.extract(iso, out))
        assertEquals("hello from a disc", File(out, "DOCS/HELLO.TXT").readText())
    }

    @Test
    fun opensArchivesSplitIntoParts() = runTest {
        val dir = sampleTree()
        val whole = File(tmp.root, "set.zip")
        whole.outputStream().use { Archives.zip(LocalFileSystem(), listOf(dir.path), it) }
        whole.inputStream().use { input ->
            FileParts.split(input, 100) { n -> File(tmp.root, FileParts.partName("set.zip", n)).outputStream() }
        }
        whole.delete()
        val first = File(tmp.root, "set.zip.001")
        assertTrue(File(tmp.root, "set.zip.002").exists())
        assertEquals(Archives.Format.ZIP, Archives.format(first.name))
        assertEquals("set", Archives.baseName(first.name))
        assertEquals(setOf("a.txt", "sub", "empty"), Archives.list(first).list("/photos").map { it.name }.toSet())
        assertEquals("bravo bravo", String(Archives.read(first, "/photos/sub/b.txt", 100)!!))
        assertNull(Archives.format("set.rar.001"))
    }

    @Test
    fun convertsBetweenFormats() = runTest {
        val dir = sampleTree()
        val zip = File(tmp.root, "c.zip")
        zip.outputStream().use { Archives.zip(LocalFileSystem(), listOf(dir.path), it) }
        for (format in listOf(Archives.PackFormat.TAR_GZ, Archives.PackFormat.SEVEN_Z, Archives.PackFormat.TAR_ZST)) {
            val out = File(tmp.root, "c.${format.ending}")
            val n = out.outputStream().use { Archives.convert(zip, format, it, scratch = tmp.root) }
            assertEquals(format.name, 2, n)
            assertEquals(format.name, "bravo bravo", String(Archives.read(out, "/photos/sub/b.txt", 100)!!))
            assertTrue(format.name, Archives.list(out).list("/photos").any { it.name == "empty" && it.isDirectory })
        }
        // A single packed file has no size ahead; it still goes into a tar.
        val gz = File(tmp.root, "note.txt.gz")
        GZIPOutputStream(gz.outputStream()).use { it.write("just one".toByteArray()) }
        val tar = File(tmp.root, "note.tar.gz")
        tar.outputStream().use { Archives.convert(gz, Archives.PackFormat.TAR_GZ, it, scratch = tmp.root) }
        assertEquals("just one", String(Archives.read(tar, "/note.txt", 100)!!))
    }

    @Test
    fun zipsOnAllCores() {
        val dir = sampleTree()
        repeat(20) { File(dir, "n$it.txt").writeText("number $it ".repeat(200)) }
        val zip = File(tmp.root, "fast.zip")
        val n = zip.outputStream().use { Archives.zipOnAllCores(listOf(dir), it, scratch = tmp.root) }
        assertEquals(22, n)
        val listing = Archives.list(zip)
        assertEquals(22, listing.fileCount)
        assertEquals("number 7 ".repeat(200), String(Archives.read(zip, "/photos/n7.txt", 10_000)!!))
        assertTrue(Archives.test(zip).ok)
    }

    @Test
    fun packsStraightIntoParts() {
        val dir = sampleTree()
        val big = File(dir, "big.bin").apply { writeBytes(java.util.Random(1).let { r -> ByteArray(300_000).also { r.nextBytes(it) } }) }
        val parts = FileParts.Output(100_000) { n -> File(tmp.root, FileParts.partName("p.zip", n)).outputStream() }
        parts.use { Archives.zipOnAllCores(listOf(dir), it, scratch = tmp.root) }
        val sizes = (1..parts.parts).map { File(tmp.root, FileParts.partName("p.zip", it)).length() }
        assertTrue(sizes.toString(), sizes.dropLast(1).all { it == 100_000L })
        val first = File(tmp.root, "p.zip.001")
        val joined = File(tmp.root, "joined.zip")
        joined.outputStream().use { o -> (1..parts.parts).forEach { File(tmp.root, FileParts.partName("p.zip", it)).inputStream().use { i -> i.copyTo(o) } } }
        assertTrue(parts.parts >= 3)
        assertTrue("joined", Archives.list(joined).list("/photos").any { it.name == "big.bin" })
        assertEquals(big.length(), Archives.list(first).list("/photos").first { it.name == "big.bin" }.size)
        assertTrue(Archives.test(first).ok)
    }
}

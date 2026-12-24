package app.strata.net

import app.strata.vfs.FileSystemException
import app.strata.vfs.LocalFileSystem
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Base64

/** Encrypted folders: used like any other, and against folders the original programs made. */
class LockedFolderTest {
    @get:Rule val temp = TemporaryFolder()

    private fun open(folder: File, kind: LockedKind, password: String = "test") =
        LockedFolders.open(NetConfig("1", "Mine", NetKind.LOCKED, folder.path.replace('\\', '/'), password = password, label = kind.label), LocalFileSystem())

    private fun RemoteFileSystem.names(path: String = "/") = runBlocking { list(path).map { it.name }.sorted() }
    private fun RemoteFileSystem.bytes(path: String) = openInput(path).use { it.readBytes() }
    private fun RemoteFileSystem.put(path: String, data: ByteArray) = openOutput(path).use { out -> for (from in data.indices step 7000) out.write(data, from, minOf(7000, data.size - from)) }
    private fun message(what: () -> Unit) = assertThrows(FileSystemException::class.java) { what() }.message

    private fun cryptomator(folder: File = temp.newFolder()) = folder.also { LockedFolders.create(LocalFileSystem(), it.path.replace('\\', '/'), "test") }

    /** The settings and top folder of a sample from gocryptfs's own tests, with its file. */
    private fun gocryptfs(folder: File = temp.newFolder()) = folder.also {
        File(it, "gocryptfs.conf").writeText(
            """{"Creator":"gocryptfs v1.2.1","EncryptedKey":"WGhKfCvV/LBZdwpWz3Fs+9UFUJbtTooBiZMuthd8Hz3nq0g+zU7H+68ZkrCLdcC08PUNHVbvDdlGpRh0czbbyA==",
            "ScryptObject":{"Salt":"LkS43fRGN3SfcFbVhPLo3uKh3h+4LYLNlqEUf+JIWf4=","N":1024,"R":8,"P":1,"KeyLen":32},"Version":2,"FeatureFlags":["GCMIV128","DirIV","EMENames","LongNames","Raw64","HKDF"]}""",
        )
        File(it, "gocryptfs.diriv").writeBytes(Base64.getDecoder().decode("TqY4kW1tJDv5uTvzXAo2tg=="))
        File(it, "mGj2_hdnHe34Sp0iIQUwuw").writeBytes(Base64.getDecoder().decode("AAI+XRURVCW3qZoS6NQlSfPnv5dY8JlFJt6sKAGA5YJLzMQx/Ml6zq+k7G9GbOJY8uAoDCEVLTe2J1Jw"))
    }

    private val sizes = listOf(0, 1, 4095, 4096, 4097, 32767, 32768, 32769, 100_000)
    private fun data(n: Int) = ByteArray(n) { (it * 31 + n).toByte() }
    private val long = "Émile & a very long name ".repeat(9) + "end.txt"

    private fun use(folder: File, kind: LockedKind) {
        val fs = open(folder, kind)
        runBlocking {
            for (n in sizes) fs.put("/f$n", data(n))
            for (n in sizes) { assertArrayEquals(data(n), fs.bytes("/f$n")); assertEquals(n.toLong(), fs.stat("/f$n")!!.size) }
            fs.createDirectory("/", "Ünï")
            fs.createDirectory("/Ünï", long)
            fs.put("/Ünï/$long/$long", data(50))
            fs.createFile("/Ünï", ".hidden")
            assertEquals(listOf(".hidden", long).sorted(), fs.names("/Ünï"))
            // Afresh, so that nothing is only remembered.
            val again = open(folder, kind)
            assertArrayEquals(data(50), again.bytes("/Ünï/$long/$long"))
            // Files between short and long names, and folders with things in them.
            again.rename("/f4097", long); assertArrayEquals(data(4097), again.bytes("/$long"))
            again.rename("/$long", "2$long"); assertArrayEquals(data(4097), again.bytes("/2$long"))
            again.rename("/2$long", "short"); assertArrayEquals(data(4097), again.bytes("/short"))
            again.rename("/Ünï/$long", "b"); assertArrayEquals(data(50), again.bytes("/Ünï/b/$long"))
            assertTrue(again.moveFast("/Ünï/b", "/2$long")); assertArrayEquals(data(50), again.bytes("/2$long/$long"))
            assertTrue(again.moveFast("/2$long/$long", "/moved")); assertArrayEquals(data(50), again.bytes("/moved"))
            assertFalse(again.moveFast("/Ünï", "/Ünï/inside"))
            assertFalse(again.moveFast("/moved", "/short"))
            again.put("/short", data(3)); assertArrayEquals(data(3), again.bytes("/short"))
            assertTrue(message { runBlocking { again.createDirectory("/", "short") } }!!.contains("already"))
            assertTrue(message { runBlocking { again.createDirectory("/", "../x") } }!!.contains("valid name"))
            assertEquals(null, again.stat("/nothing/here"))
            // Nothing readable on the storage.
            assertFalse(folder.walk().any { "short" in it.name || "moved" in it.name || "Ünï" in it.name })
            again.delete("/Ünï"); again.delete("/2$long"); again.delete("/moved"); again.delete("/short")
            for (n in sizes) again.delete("/f$n")
        }
        assertEquals(LockedFolders.WRONG, message { open(folder, kind, "wrong").names() })
    }

    @Test
    fun cryptomatorIsUsedLikeAnyFolder() {
        val folder = cryptomator()
        assertEquals(LockedKind.CRYPTOMATOR, LockedKind.of(folder.list()!!.toList()))
        val before = folder.walk().filter { it.isFile }.count()
        use(folder, LockedKind.CRYPTOMATOR)
        assertEquals(before, folder.walk().filter { it.isFile }.count())
        assertEquals(emptyList<String>(), open(folder, LockedKind.CRYPTOMATOR).names())
    }

    @Test
    fun gocryptfsIsUsedLikeAnyFolder() {
        val folder = gocryptfs()
        assertEquals(LockedKind.GOCRYPTFS, LockedKind.of(folder.list()!!.toList()))
        assertEquals("It works!\n", open(folder, LockedKind.GOCRYPTFS).bytes("/status.txt").decodeToString())
        use(folder, LockedKind.GOCRYPTFS)
        assertEquals(3, folder.walk().filter { it.isFile }.count())
        assertEquals(listOf("status.txt"), open(folder, LockedKind.GOCRYPTFS).names())
    }

    @Test
    fun changesFromOutsideAreNoticed() {
        for ((folder, kind) in listOf(cryptomator() to LockedKind.CRYPTOMATOR, gocryptfs() to LockedKind.GOCRYPTFS)) {
            val fs = open(folder, kind)
            fs.put("/big", data(100_000))
            val file = folder.walk().filter { it.isFile }.maxBy { it.length() }
            val good = file.readBytes()
            file.writeBytes(good.copyOf().also { it[60_000] = (it[60_000] + 1).toByte() })
            assertThrows(java.io.IOException::class.java) { fs.bytes("/big") }
            // Two blocks changing places.
            val block = if (kind == LockedKind.CRYPTOMATOR) 32768 + 28 else 4096 + 32
            val head = if (kind == LockedKind.CRYPTOMATOR) 68 else 18
            file.writeBytes(good.copyOf().also { good.copyInto(it, head, head + block, head + 2 * block); good.copyInto(it, head + block, head, head + block) })
            assertThrows(java.io.IOException::class.java) { fs.bytes("/big") }
        }
    }

    // ---- Against the original programs; STRATA_VAULTS is the folder their samples were put in ----

    private fun samples() = System.getenv("STRATA_VAULTS").also { assumeNotNull(it) }!!.let(::File)

    @Test
    fun opensWhatGocryptfsMade() {
        val all = File(samples(), "gocryptfs/src/tests/example_filesystems").listFiles()!!.filter { File(it, "gocryptfs.conf").exists() && it.name >= "v0.6" }
        assertTrue(all.size >= 9)
        for (folder in all.filter { it.name != "v0.6" && it.name != "v0.6-plaintextnames" }) {
            val fs = open(folder, LockedKind.GOCRYPTFS)
            assertEquals(folder.name, "It works!\n", fs.bytes("/status.txt").decodeToString())
            fs.names().filter { it.startsWith("longname") }.forEach { assertEquals(folder.name, 255, it.length); assertEquals("It works!\n", fs.bytes("/$it").decodeToString()) }
            println("${folder.name}: ${fs.names().map { it.take(14) }}")
        }
        assertTrue(message { open(all.first { it.name == "v0.6" }, LockedKind.GOCRYPTFS).names() }!!.contains("very old"))
    }

    @Test
    fun opensWhatEncfsMade() {
        val at = File(samples(), "encfs/src/test/encfs_samples")
        fun fs(name: String, password: String = "test") = open(File(at, name), LockedKind.ENCFS, password)
        val plain = fs("testvol-default")
        assertEquals("This is a test file.\n", plain.bytes("/test.txt").decodeToString())
        assertEquals(6000, plain.bytes("/longfile.txt").size)
        assertEquals(6000L, runBlocking { plain.stat("/longfile.txt")!!.size })
        assertEquals("Test file for non-unique-IV file.\n", fs("testvol-nouniqueiv").bytes("/testfile.txt").decodeToString())
        assertEquals("stream name algorithm\n", fs("testvol-streamname").bytes("/dir/testfile.txt").decodeToString())
        assertEquals(6000, fs("testvol-blockmac").bytes("/longfile.txt").size)
        assertEquals(6000L, runBlocking { fs("testvol-blockmac").stat("/longfile.txt")!!.size })
        val chained = fs("testvol-extivchn")
        assertEquals("this is a test file with external IV chaining", chained.bytes("/test.txt").decodeToString().trim())
        val inner = chained.names().first { it != "test.txt" }
        println("chained: " + chained.bytes("/$inner/another-test-file.txt").decodeToString().trim())
        assertEquals("test file\r\n", fs("boxcryptor_1").bytes("/testfile.txt").decodeToString())
        println("null names: " + fs("boxcryptor_null").bytes("/testfile.txt").decodeToString().trim())
        assertEquals(LockedFolders.WRONG, message { fs("testvol-default", "no").names() })
        assertTrue(message { plain.put("/new", data(1)) }!!.contains("no longer safe"))
    }

    @Test
    fun opensWhatCryptomatorMadeAndMakesSomeForThem() {
        val at = samples()
        for (name in listOf("SIV_GCM", "SIV_CTRMAC")) {
            val fs = open(File(at, "made/$name"), LockedKind.CRYPTOMATOR, "pässword")
            for (n in sizes) assertArrayEquals("$name $n", data(n), fs.bytes("/dir/f$n"))
            assertArrayEquals(data(77), fs.bytes("/dir/$long/$long"))
            println("$name: ${fs.names("/dir").map { it.take(14) }}")
        }
        File(at, "ours").deleteRecursively()
        val folders = listOf(
            cryptomator(File(at, "ours/cryptomator").also { it.mkdirs() }) to LockedKind.CRYPTOMATOR, gocryptfs(File(at, "ours/gocryptfs").also { it.mkdirs() }) to LockedKind.GOCRYPTFS,
            File(at, "ours/xchacha").also { File(at, "gocryptfs/src/tests/example_filesystems/v2.2-xchacha").copyRecursively(it) } to LockedKind.GOCRYPTFS,
            File(at, "ours/aessiv").also { File(at, "gocryptfs/src/tests/example_filesystems/v1.1-aessiv").copyRecursively(it) } to LockedKind.GOCRYPTFS,
        )
        for ((folder, kind) in folders) {
            val fs = open(folder, kind)
            runBlocking {
                fs.createDirectory("/", "dir"); fs.createDirectory("/dir", long)
                for (n in sizes) fs.put("/dir/f$n", data(n))
                fs.put("/dir/$long/first", data(77)); fs.rename("/dir/$long/first", long)
            }
        }
    }
}

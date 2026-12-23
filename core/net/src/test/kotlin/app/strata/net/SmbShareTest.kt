package app.strata.net

import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.fileinformation.FileStandardInformation
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.mssmb2.SMBApiException
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.share.DiskShare
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.ServerSocket
import java.util.EnumSet

/** The phone's Windows-style server, spoken to by an independent client. */
class SmbShareTest {
    @get:Rule val temp = TemporaryFolder()
    private val port = ServerSocket(0).use { it.localPort }

    private fun <T> visit(password: String = "secret", work: (DiskShare) -> T): T =
        SMBClient(SmbConfig.builder().withSigningRequired(true).build()).use { client ->
            client.connect("127.0.0.1", port).use { c ->
                c.authenticate(AuthenticationContext("me", password.toCharArray(), "")).use { s -> (s.connectShare(SmbShare.SHARE) as DiskShare).use(work) }
            }
        }

    private fun <T> serving(settings: ShareSettings = ShareSettings(temp.root, port, "me", "secret"), work: () -> T): T = SmbShare(settings).use { it.start(); work() }

    private fun DiskShare.put(name: String, bytes: ByteArray) = openFile(name, EnumSet.of(AccessMask.GENERIC_WRITE), null, SMB2ShareAccess.ALL, SMB2CreateDisposition.FILE_OVERWRITE_IF, null).use { f -> f.outputStream.use { it.write(bytes) } }
    private fun DiskShare.fetch(name: String) = openFile(name, EnumSet.of(AccessMask.GENERIC_READ), null, SMB2ShareAccess.ALL, SMB2CreateDisposition.FILE_OPEN, null).use { f -> f.inputStream.use { it.readBytes() } }

    @Test fun everydayWork() = serving {
        val big = ByteArray(5_300_000).also { java.util.Random(4).nextBytes(it) }
        visit { d ->
            d.mkdir("Résumés"); d.put("Résumés\\big file.bin", big)
            assertArrayEquals(big, d.fetch("Résumés\\big file.bin"))
            assertEquals(setOf(".", "..", "big file.bin"), d.list("Résumés").map { it.fileName }.toSet())
            assertEquals(big.size.toLong(), d.getFileInformation("Résumés\\big file.bin", FileStandardInformation::class.java).endOfFile)
            assertTrue(d.fileExists("Résumés\\big file.bin") && d.folderExists("Résumés") && !d.fileExists("nothing"))
            d.openFile("Résumés\\big file.bin", EnumSet.of(AccessMask.DELETE), null, SMB2ShareAccess.ALL, SMB2CreateDisposition.FILE_OPEN, null).use { it.rename("small.bin") }
            d.put("small.bin", byteArrayOf(7))
            assertArrayEquals(byteArrayOf(7), d.fetch("small.bin"))
            assertThrows(SMBApiException::class.java) { d.put("Résumés", byteArrayOf(1)) }
            d.rm("small.bin"); d.rmdir("Résumés", false)
            assertTrue(d.shareInformation.totalSpace > 0)
        }
        assertEquals(0, temp.root.list()!!.size)
    }

    @Test fun manyFilesAreListedInPieces() {
        repeat(3000) { File(temp.root, "file with a rather long name number $it.txt").createNewFile() }
        serving { visit { d ->
            assertEquals(3002, d.list("").size)
            assertEquals(1, d.list("", "*number 77.txt").size)
        } }
    }

    @Test fun strataItselfCanConnectAndFindTheShare() = runBlocking {
        File(temp.root, "hello.txt").writeText("hi")
        serving {
            runBlocking {
                assertEquals(listOf(SmbShare.SHARE), SmbFinder.shares("127.0.0.1", port, "me", "secret").map { it.name }.filter { !it.endsWith("$") })
                SmbFileSystem(NetConfig("1", "Phone", NetKind.SMB, "127.0.0.1", port, "me", "secret", SmbShare.SHARE)).use { fs ->
                    assertTrue(fs.list("/").any { it.name == "hello.txt" })
                }
            }
        }
    }

    @Test fun wrongPasswordAndOutsideAreRefused() {
        File(temp.root, "inside").mkdir()
        File(temp.root, "secret.txt").writeText("no")
        serving(ShareSettings(File(temp.root, "inside"), port, "me", "secret")) {
            assertThrows(SMBApiException::class.java) { visit("wrong") { } }
            assertThrows(SMBApiException::class.java) { visit("") { } }
            visit { d ->
                assertFalse(d.fileExists("..\\secret.txt"))
                assertThrows(SMBApiException::class.java) { d.fetch("..\\..\\secret.txt") }
            }
        }
    }

    @Test fun readOnlyChangesNothing() {
        File(temp.root, "a.txt").writeText("stay")
        serving(ShareSettings(temp.root, port, "me", "secret", readOnly = true)) {
            visit { d ->
                assertEquals("stay", String(d.fetch("a.txt")))
                for (work in listOf<() -> Unit>({ d.put("a.txt", byteArrayOf(1)) }, { d.put("b.txt", byteArrayOf(1)) }, { d.rm("a.txt") }, { d.mkdir("c") })) assertThrows(SMBApiException::class.java) { work() }
            }
        }
        assertEquals("stay", File(temp.root, "a.txt").readText())
        assertEquals(1, temp.root.list()!!.size)
    }

    @Test fun severalFoldersSideBySide() {
        val one = temp.newFolder("one").also { File(it, "a.txt").writeText("a") }
        val two = temp.newFolder("two")
        val folders = ShareTree.named(listOf("One" to one, "Two" to two))
        serving(ShareSettings(ShareTree.stage(File(temp.root, "stage"), folders), port, "me", "secret", folders = folders)) {
            visit { d ->
                assertEquals(setOf(".", "..", "One", "Two"), d.list("").map { it.fileName }.toSet())
                d.openFile("One\\a.txt", EnumSet.of(AccessMask.DELETE), null, SMB2ShareAccess.ALL, SMB2CreateDisposition.FILE_OPEN, null).use { it.rename("Two\\b.txt") }
                assertThrows(SMBApiException::class.java) { d.rmdir("One", false) }
                assertThrows(SMBApiException::class.java) { d.put("top.txt", byteArrayOf(1)) }
            }
        }
        assertTrue(one.isDirectory && File(two, "b.txt").readText() == "a")
    }

    /** Windows asks "open this, then close it" in one breath; when there is nothing to open, nothing else may be closed. */
    @Test fun aFailedOpenLeavesOtherFilesOpen() {
        File(temp.root, "a.txt").writeText("a")
        serving {
            visit { d ->
                d.openFile("a.txt", EnumSet.of(AccessMask.GENERIC_READ), null, SMB2ShareAccess.ALL, SMB2CreateDisposition.FILE_OPEN, null).use { f ->
                    assertFalse(d.fileExists("nothing"))
                    assertEquals("a", f.inputStream.use { String(it.readBytes()) })
                }
            }
        }
    }

    /** Nonsense, cut-off and unsigned messages end the visit and nothing else. */
    @Test fun nonsenseDoesNoHarm() = serving {
        val random = java.util.Random(1)
        repeat(200) {
            java.net.Socket("127.0.0.1", port).use { s ->
                val size = 32 + random.nextInt(200)
                val body = ByteArray(size).also(random::nextBytes)
                byteArrayOf(0xFE.toByte(), 0x53, 0x4D, 0x42).copyInto(body)
                if (size > 20) { body[12] = random.nextInt(19).toByte(); body[13] = 0; body.fill(0, 20, minOf(24, size)) }
                s.getOutputStream().write(byteArrayOf(0, 0, 0, size.toByte()) + body)
            }
        }
        // On a busy computer some of the 200 are still being shown out, and the server takes only so many visitors at once.
        val until = System.nanoTime() + 10_000_000_000L
        while (true) {
            try {
                visit { d -> assertEquals(2, d.list("").size) }
                break
            } catch (e: com.hierynomus.protocol.transport.TransportException) {
                if (System.nanoTime() > until) throw e
                Thread.sleep(100)
            }
        }
    }
}

/** Serves a folder for a while so that a real computer can be pointed at it; only when asked to by STRATA_SMB_LIVE. */
class SmbShareLiveTest {
    @Test fun serveForAWhile() {
        val folder = System.getenv("STRATA_SMB_LIVE")
        org.junit.Assume.assumeTrue(folder != null)
        SmbShare(ShareSettings(File(folder!!), 4450, "me", "secret")).use { it.start(); Thread.sleep((System.getenv("STRATA_SMB_SECONDS") ?: "120").toLong() * 1000) }
    }
}

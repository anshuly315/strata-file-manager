package app.strata.net

import kotlinx.coroutines.runBlocking
import org.apache.commons.net.ftp.FTPClient
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URL

/** Several shared folders side by side, through each server that offers them. */
class ShareTreeTest {
    @get:Rule val temp = TemporaryFolder()
    private lateinit var music: File
    private lateinit var other: File
    private lateinit var secret: File
    private lateinit var folders: Map<String, File>
    private lateinit var stage: File
    private val port = ServerSocket(0).use { it.localPort }

    @Before fun fill() {
        music = temp.newFolder("a", "Music").also { File(it, "one.mp3").writeText("song"); File(it, "Sub").mkdir() }
        other = temp.newFolder("b", "music").also { File(it, "two.mp3").writeText("other song") }
        secret = temp.newFolder("private").also { File(it, "no.txt").writeText("no") }
        folders = ShareTree.named(listOf("Music" to music, "music" to other))
        stage = ShareTree.stage(File(temp.root, "stage"), folders)
    }

    private fun settings(readOnly: Boolean = false) = ShareSettings(stage, port, "me", "secret", readOnly, folders = folders)

    @Test fun namesAndLimits() {
        val tree = ShareTree(stage, folders)
        assertEquals(listOf("Music", "music (2)"), folders.keys.toList())
        assertEquals(File(other.canonicalFile, "two.mp3"), tree.find("/music (2)/two.mp3"))
        assertEquals("/music (2)/two.mp3", tree.pathOf(tree.find("/music (2)/two.mp3")!!))
        assertNull(tree.find("/private/no.txt"))
        assertNull(tree.find("/new.txt"))
        assertEquals(tree.top, tree.find("/Music/../../../"))
        assertTrue(tree.fixed(tree.top) && tree.fixed(tree.find("/Music")!!))
        assertFalse(tree.fixed(tree.find("/Music/Sub")!!))
    }

    @Test fun ftp() {
        FtpShare(settings()).use { it.start()
            val c = FTPClient().apply { connect("127.0.0.1", port); assertTrue(login("me", "secret")); enterLocalPassiveMode() }
            assertEquals(setOf("Music", "music (2)"), c.listFiles("/").map { it.name }.toSet())
            assertTrue(c.changeWorkingDirectory("/music (2)"))
            assertEquals(listOf("two.mp3"), c.listFiles().map { it.name })
            assertFalse(c.storeFile("/top.txt", "x".byteInputStream()))
            assertFalse(c.removeDirectory("/Music/")); assertFalse(c.rename("/Music", "/Else")); assertFalse(c.makeDirectory("/New"))
            assertTrue(c.storeFile("/Music/new.txt", "x".byteInputStream()))
            assertTrue(c.rename("/Music/new.txt", "/music (2)/moved.txt"))
            c.disconnect()
        }
        assertEquals("x", File(other, "moved.txt").readText())
        assertTrue(music.isDirectory && stage.walk().none { it.isFile })
    }

    @Test fun sftp() = runBlocking {
        val key = ShareKeys.sshKey(File(temp.root, "key"))
        SftpShare(settings(), key).use { it.start()
            net.schmizz.sshj.SSHClient().use { ssh ->
                ssh.addHostKeyVerifier(net.schmizz.sshj.transport.verification.PromiscuousVerifier())
                ssh.connect("127.0.0.1", port); ssh.authPassword("me", "secret")
                ssh.newSFTPClient().use { c ->
                    assertEquals(setOf("Music", "music (2)"), c.ls("/").map { it.name }.toSet())
                    assertEquals(listOf("/music (2)/two.mp3"), c.ls("/music (2)").map { it.path })
                    assertEquals("/Music/Sub", c.canonicalize("/Music/Sub"))
                    assertEquals(4L, c.stat("/Music/one.mp3").size)
                    fun refused(what: () -> Unit) = assertThrows(java.io.IOException::class.java) { what() }
                    refused { c.mkdir("/New") }; refused { c.rmdir("/Music") }; refused { c.rename("/Music", "/Else") }
                    refused { c.stat("/private/no.txt") }; refused { c.ls("/Music/../../private") }
                    c.mkdir("/Music/Made"); c.rename("/Music/one.mp3", "/music (2)/one.mp3")
                }
            }
        }
        assertTrue(File(music, "Made").isDirectory && File(other, "one.mp3").isFile)
        assertEquals(setOf("Music", "music (2)"), stage.list()!!.toSet())
    }

    @Test fun web() {
        HttpShare(settings().copy(user = "", password = "")).use { it.start()
            fun ask(method: String, path: String): Pair<Int, String> {
                val c = URL("http://127.0.0.1:$port$path").openConnection() as HttpURLConnection
                c.requestMethod = method
                if (method == "PUT") { c.doOutput = true; c.outputStream.use { out -> out.write(1) } }
                return c.responseCode to ((if (c.responseCode < 400) c.inputStream else c.errorStream)?.use { s -> String(s.readBytes()) } ?: "")
            }
            val top = ask("GET", "/").second
            assertTrue("/Music/" in top && "music (2)" in top && "Upload files" !in top && "class=\"a x" !in top)
            assertTrue("two.mp3" in ask("GET", "/music%20(2)/").second && "Upload files" in ask("GET", "/Music/").second)
            assertEquals(404, ask("PUT", "/top.txt").first)
            assertEquals(403, ask("DELETE", "/Music").first)
            assertEquals(201, ask("PUT", "/Music/up.txt").first)
            val zip = URL("http://127.0.0.1:$port/?zip").openStream().use { s -> java.util.zip.ZipInputStream(s).let { z -> generateSequence { z.nextEntry }.map { e -> e.name }.toList() } }
            assertTrue("Strata/music (2)/two.mp3" in zip && "Strata/Music/one.mp3" in zip)
        }
        assertTrue(music.isDirectory && File(music, "up.txt").isFile)
    }
}

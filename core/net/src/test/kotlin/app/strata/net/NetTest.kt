package app.strata.net

import app.strata.vfs.FileOperations
import app.strata.vfs.FileSystem
import app.strata.vfs.FileSystemException
import app.strata.vfs.LocalFileSystem
import app.strata.vfs.ConflictChoice
import kotlinx.coroutines.runBlocking
import org.apache.sshd.common.file.virtualfs.VirtualFileSystemFactory
import org.apache.sshd.server.SshServer
import org.apache.sshd.server.keyprovider.SimpleGeneratorHostKeyProvider
import org.apache.sshd.sftp.server.SftpSubsystemFactory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.File
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URL
import java.nio.file.Files
import java.util.Base64

class NetTest {
    private lateinit var dir: File
    private val closers = mutableListOf<() -> Unit>()

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("strata-net").toFile()
        File(dir, "docs").mkdir()
        File(dir, "docs/notes.txt").writeText("hello")
        File(dir, "photo one.jpg").writeBytes(ByteArray(3000) { (it % 251).toByte() })
        File(dir, "ünïcode ✓.txt").writeText("x")
    }

    @After
    fun tearDown() {
        closers.reversed().forEach { runCatching { it() } }
        dir.deleteRecursively()
    }

    private fun freePort(): Int = ServerSocket(0).use { it.localPort }

    private fun config(kind: NetKind, port: Int, user: String = "me", password: String = "secret", path: String = "") =
        NetConfig(id = "t", name = "Test", kind = kind, host = "127.0.0.1", port = port, user = user, password = password, path = path)

    /** The same walk through every operation, whatever the protocol. */
    private fun exercise(fs: FileSystem) = runBlocking {
        val top = fs.list("/").associateBy { it.name }
        assertEquals(setOf("docs", "photo one.jpg", "ünïcode ✓.txt"), top.keys)
        assertTrue(top.getValue("docs").isDirectory)
        assertEquals(3000L, top.getValue("photo one.jpg").size)
        assertEquals("/photo one.jpg", top.getValue("photo one.jpg").path)
        assertTrue(top.getValue("photo one.jpg").lastModified > 0)

        assertEquals(listOf("/docs/notes.txt"), fs.list("/docs").map { it.path })
        assertEquals("hello", fs.openInput("/docs/notes.txt").use { it.readBytes().decodeToString() })
        assertEquals("x", fs.openInput("/ünïcode ✓.txt").use { it.readBytes().decodeToString() })

        assertTrue(fs.stat("/")!!.isDirectory)
        assertTrue(fs.stat("/docs")!!.isDirectory)
        assertEquals(5L, fs.stat("/docs/notes.txt")!!.size)
        assertNull(fs.stat("/nope.txt"))

        val made = fs.createDirectory("/", "new folder")
        assertEquals("/new folder", made.path)
        assertTrue(made.isDirectory)
        try {
            fs.createDirectory("/", "new folder")
            fail("A second folder with the same name was allowed")
        } catch (_: FileSystemException) {
        }

        val empty = fs.createFile("/new folder", "empty.txt")
        assertEquals(0L, empty.size)
        assertFalse(empty.isDirectory)

        val big = ByteArray(700_000) { (it * 31 % 256).toByte() }
        fs.openOutput("/new folder/big.bin").use { out ->
            var at = 0
            while (at < big.size) {
                val n = minOf(8192, big.size - at)
                out.write(big, at, n)
                at += n
            }
        }
        assertEquals(big.size.toLong(), fs.stat("/new folder/big.bin")!!.size)
        assertTrue(big.contentEquals(fs.openInput("/new folder/big.bin").use { it.readBytes() }))
        assertTrue(big.contentEquals(File(dir, "new folder/big.bin").readBytes()))

        // Overwriting replaces, not appends.
        fs.openOutput("/new folder/big.bin").use { it.write("short".toByteArray()) }
        assertEquals("short", File(dir, "new folder/big.bin").readText())

        val renamed = fs.rename("/new folder/big.bin", "small.bin")
        assertEquals("/new folder/small.bin", renamed.path)
        assertNull(fs.stat("/new folder/big.bin"))
        try {
            fs.rename("/new folder/small.bin", "empty.txt")
            fail("Renaming onto another file was allowed")
        } catch (_: FileSystemException) {
        }

        assertTrue(fs.moveFast("/new folder/small.bin", "/docs/moved.bin"))
        assertTrue(File(dir, "docs/moved.bin").exists())
        assertFalse(File(dir, "new folder/small.bin").exists())

        fs.createDirectory("/new folder", "deep")
        fs.createFile("/new folder/deep", "a.txt")
        fs.delete("/new folder")
        assertFalse(File(dir, "new folder").exists())
        fs.delete("/docs/moved.bin")
        assertNull(fs.stat("/docs/moved.bin"))
        // Deleting what is already gone is not an error.
        fs.delete("/docs/moved.bin")

        try {
            fs.list("/no such folder")
            fail("Listing a missing folder worked")
        } catch (_: FileSystemException) {
        }
    }

    @Test
    fun ftpClientAndServer() {
        val port = freePort()
        val server = FtpShare(ShareSettings(dir, port, "me", "secret"))
        server.start()
        closers += { server.stop() }
        assertTrue(server.isRunning)
        val fs = FtpFileSystem(config(NetKind.FTP, port))
        closers += { fs.close() }
        exercise(fs)
    }

    @Test
    fun ftpStartFolderActsAsTheTop() = runBlocking {
        val port = freePort()
        val server = FtpShare(ShareSettings(dir, port, "me", "secret"))
        server.start()
        closers += { server.stop() }
        val fs = FtpFileSystem(config(NetKind.FTP, port, path = "/docs"))
        closers += { fs.close() }
        assertEquals(listOf("/notes.txt"), fs.list("/").map { it.path })
        assertEquals("hello", fs.openInput("/notes.txt").use { it.readBytes().decodeToString() })
    }

    @Test
    fun ftpWrongPasswordSaysSo() = runBlocking {
        val port = freePort()
        val server = FtpShare(ShareSettings(dir, port, "me", "secret"))
        server.start()
        closers += { server.stop() }
        val fs = FtpFileSystem(config(NetKind.FTP, port, password = "wrong"))
        closers += { fs.close() }
        try {
            fs.list("/")
            fail("Signed in with the wrong password")
        } catch (e: FileSystemException) {
            assertTrue(e.message, e.message!!.contains("Wrong user name or password"))
        }
    }

    @Test
    fun sftpShareServesAndRefuses() {
        val port = freePort()
        val key = ShareKeys.sshKey(File(dir.parentFile, "sshkey-${System.nanoTime()}"))
        val server = SftpShare(ShareSettings(dir, port, "me", "secret"), key)
        server.start()
        closers += { server.stop() }
        var seen = ""
        val fs = SftpFileSystem(config(NetKind.SFTP, port)) { seen = it }
        closers += { fs.close() }
        exercise(fs)
        assertTrue(seen.isNotEmpty())
        assertTrue(ShareKeys.sshPrint(key).startsWith("SHA256:"))
        // A second and third visitor, while the first is still connected and after it has left.
        val second = SftpFileSystem(config(NetKind.SFTP, port))
        closers += { second.close() }
        runBlocking { assertTrue(second.list("/").isNotEmpty()) }
        fs.close()
        second.close()
        val third = SftpFileSystem(config(NetKind.SFTP, port))
        closers += { third.close() }
        runBlocking { assertTrue(third.list("/").isNotEmpty()) }

        val wrong = SftpFileSystem(config(NetKind.SFTP, port, password = "no"))
        closers += { wrong.close() }
        runBlocking {
            try {
                wrong.list("/")
                fail("Signed in with the wrong password")
            } catch (_: FileSystemException) {
            }
        }
    }

    @Test
    fun sftpShareReadOnlyAndKeptKey() {
        val port = freePort()
        val keyFile = File(dir.parentFile, "sshkey-${System.nanoTime()}")
        val key = ShareKeys.sshKey(keyFile)
        // Read again from the file, it is the same key.
        assertEquals(ShareKeys.sshPrint(key), ShareKeys.sshPrint(ShareKeys.sshKey(keyFile)))
        val server = SftpShare(ShareSettings(dir, port, "me", "secret", readOnly = true), key)
        server.start()
        closers += { server.stop() }
        val fs = SftpFileSystem(config(NetKind.SFTP, port))
        closers += { fs.close() }
        runBlocking {
            val before = fs.list("/")
            assertEquals(3, before.size)
            try {
                fs.createDirectory("/", "nope")
                fail("A read-only share let a folder be made")
            } catch (_: FileSystemException) {
            }
            try {
                fs.delete(before.first { !it.isDirectory }.path)
                fail("A read-only share let a file be deleted")
            } catch (_: FileSystemException) {
            }
            assertEquals(3, fs.list("/").size)
        }
        assertFalse(File(dir, "nope").exists())
        try {
            SftpShare(ShareSettings(dir, freePort()), key).start()
            fail("SFTP started without a password")
        } catch (_: IllegalArgumentException) {
        }
    }

    @Test
    fun ftpsShareBothWays() {
        val store = ShareKeys.tlsStore(File(dir.parentFile, "tls-${System.nanoTime()}.p12"))
        assertTrue(ShareKeys.tlsPrint(store)!!.length > 60)
        // Only encrypted, on its own port.
        val port = freePort()
        val server = FtpShare(ShareSettings(dir, port, "me", "secret"), tls = store, secureOnly = true)
        server.start()
        closers += { server.stop() }
        val fs = FtpFileSystem(config(NetKind.FTP, port).copy(secure = true, implicitTls = true, trustAll = true))
        closers += { fs.close() }
        exercise(fs)

        // The ordinary port: encryption when the program asks for it, plain otherwise.
        val port2 = freePort()
        val both = FtpShare(ShareSettings(dir, port2, "me", "secret"), tls = store)
        both.start()
        closers += { both.stop() }
        val asked = FtpFileSystem(config(NetKind.FTP, port2).copy(secure = true, trustAll = true))
        closers += { asked.close() }
        runBlocking { assertEquals(3, asked.list("/").size) }
        val plain = FtpFileSystem(config(NetKind.FTP, port2))
        closers += { plain.close() }
        runBlocking { assertEquals(3, plain.list("/").size) }
    }

    @Test
    fun gateAsksOnceAndRemembers() {
        val gate = ShareGate(askFirst = true, waitMillis = 3_000)
        assertTrue(gate.admit("127.0.0.1"))
        val answers = java.util.concurrent.Executors.newSingleThreadExecutor()
        answers.execute {
            while (gate.waiting.value.isEmpty()) Thread.sleep(20)
            gate.answer(gate.waiting.value.first(), allow = true)
        }
        assertTrue(gate.admit("192.168.1.7"))
        assertTrue(gate.admit("192.168.1.7"))
        answers.shutdown()
        gate.answer("192.168.1.9", allow = false)
        assertFalse(gate.admit("192.168.1.9"))
        // No answer in time is a no, and the question stays up.
        val quick = ShareGate(askFirst = true, waitMillis = 100)
        assertFalse(quick.admit("192.168.1.8"))
        assertEquals(listOf("192.168.1.8"), quick.waiting.value)
        quick.entered()
        assertFalse(quick.idleFor(0))
        quick.left()
        assertTrue(quick.idleFor(0))
        assertTrue(ShareGate().admit("192.168.1.8"))
    }

    @Test
    fun webShareWaitsForTheGate() {
        val port = freePort()
        // Requests from this computer count as the phone itself, so the gate lets them through and counts them.
        val gate = ShareGate(askFirst = true)
        val server = HttpShare(ShareSettings(dir, port, gate = gate))
        server.start()
        closers += { server.stop() }
        val text = java.net.URL("http://127.0.0.1:$port/").readText()
        assertTrue(text.isNotEmpty())
        assertTrue(gate.waiting.value.isEmpty())
    }

    @Test
    fun ftpAnonymousReadOnly() = runBlocking {
        val port = freePort()
        val server = FtpShare(ShareSettings(dir, port, readOnly = true))
        server.start()
        closers += { server.stop() }
        val fs = FtpFileSystem(config(NetKind.FTP, port, user = "", password = ""))
        closers += { fs.close() }
        assertEquals(3, fs.list("/").size)
        try {
            fs.createDirectory("/", "nope")
            fail("A read-only share let a folder be made")
        } catch (_: FileSystemException) {
        }
        assertFalse(File(dir, "nope").exists())
    }

    @Test
    fun webDavClientAndHttpShare() {
        val port = freePort()
        val server = HttpShare(ShareSettings(dir, port, "me", "secret"))
        server.start()
        closers += { server.stop() }
        val fs = WebDavFileSystem(config(NetKind.WEBDAV, port))
        closers += { fs.close() }
        exercise(fs)
    }

    @Test
    fun webDavWrongPasswordSaysSo() = runBlocking {
        val port = freePort()
        val server = HttpShare(ShareSettings(dir, port, "me", "secret"))
        server.start()
        closers += { server.stop() }
        val fs = WebDavFileSystem(config(NetKind.WEBDAV, port, password = "wrong"))
        closers += { fs.close() }
        try {
            fs.list("/")
            fail("Signed in with the wrong password")
        } catch (e: FileSystemException) {
            assertTrue(e.message, e.message!!.contains("Wrong user name or password"))
        }
    }

    @Test
    fun sftpClient() {
        val port = freePort()
        // The test server manages with the JDK's own cryptography.
        System.setProperty("org.apache.sshd.security.provider.BC.enabled", "false")
        val server = SshServer.setUpDefaultServer()
        server.port = port
        server.host = "127.0.0.1"
        server.keyPairProvider = SimpleGeneratorHostKeyProvider(File(dir.parentFile, "hostkey-${System.nanoTime()}").toPath())
        server.setPasswordAuthenticator { user, password, _ -> user == "me" && password == "secret" }
        server.subsystemFactories = listOf(SftpSubsystemFactory())
        server.fileSystemFactory = VirtualFileSystemFactory(dir.toPath())
        server.start()
        closers += { server.stop(true) }

        var seen = ""
        val fs = SftpFileSystem(config(NetKind.SFTP, port)) { seen = it }
        closers += { fs.close() }
        exercise(fs)
        assertTrue("The server key was not reported", seen.isNotEmpty())

        // A remembered key that doesn't match stops the sign-in.
        val wrong = SftpFileSystem(config(NetKind.SFTP, port).copy(hostKey = "00:11:22"))
        closers += { wrong.close() }
        runBlocking {
            try {
                wrong.list("/")
                fail("A changed server key was accepted")
            } catch (e: FileSystemException) {
                assertTrue(e.message, e.message!!.contains("different server key"))
            }
        }
        // The right one is accepted.
        val right = SftpFileSystem(config(NetKind.SFTP, port).copy(hostKey = seen))
        closers += { right.close() }
        runBlocking { assertEquals(3, right.list("/").size) }
    }

    @Test
    fun unreachableServerGivesAPlainMessage() = runBlocking {
        val port = freePort()
        for (kind in listOf(NetKind.FTP, NetKind.SFTP, NetKind.WEBDAV, NetKind.SMB)) {
            val fs = Remotes.open(config(kind, port).copy(share = "x"))
            try {
                fs.list("/")
                fail("$kind listed a server that isn't there")
            } catch (e: FileSystemException) {
                assertTrue("$kind: ${e.message}", e.message!!.startsWith("Can't reach 127.0.0.1:$port"))
            } finally {
                fs.close()
            }
        }
    }

    @Test
    fun mountsMapPathsBothWays() = runBlocking {
        val port = freePort()
        val server = HttpShare(ShareSettings(dir, port))
        server.start()
        closers += { server.stop() }
        var configs = listOf(config(NetKind.WEBDAV, port, user = "", password = "").copy(id = "a", name = "Home NAS"))
        var opened = 0
        val mounts = NetMounts(configs = { configs }, open = { opened++; Remotes.open(it) })
        closers += { mounts.closeAll() }

        assertTrue(mounts.contains("/net"))
        assertTrue(mounts.contains("/net/Home NAS/docs"))
        assertFalse(mounts.contains("/network"))
        assertEquals(listOf("/net/Home NAS"), mounts.list("/net").map { it.path })
        assertTrue(mounts.stat("/net/Home NAS")!!.isDirectory)
        assertNull(mounts.stat("/net/Other"))
        assertEquals(0, opened)

        assertEquals(
            setOf("/net/Home NAS/docs", "/net/Home NAS/photo one.jpg", "/net/Home NAS/ünïcode ✓.txt"),
            mounts.list("/net/Home NAS").map { it.path }.toSet(),
        )
        assertEquals("/net/Home NAS/docs/notes.txt", mounts.stat("/net/Home NAS/docs/notes.txt")!!.path)
        assertEquals("hello", mounts.openInput("/net/Home NAS/docs/notes.txt").use { it.readBytes().decodeToString() })
        assertEquals("/net/Home NAS/made", mounts.createDirectory("/net/Home NAS", "made").path)
        assertTrue(File(dir, "made").isDirectory)
        assertEquals(1, opened)
        assertEquals("Home NAS", mounts.configFor("/net/Home NAS/docs")!!.name)

        // Copying between the phone and the network goes through the ordinary copy engine.
        val phone = Files.createTempDirectory("strata-phone").toFile()
        closers += { phone.deleteRecursively() }
        File(phone, "from phone.txt").writeText("up")
        val engine = FileOperations()
        val up = engine.copy(listOf(LocalFileSystem() to File(phone, "from phone.txt").path), mounts, "/net/Home NAS/made", { ConflictChoice.SKIP })
        assertEquals(1, up.done)
        assertEquals("up", File(dir, "made/from phone.txt").readText())
        val down = engine.copy(listOf(mounts to "/net/Home NAS/docs"), LocalFileSystem(), phone.path, { ConflictChoice.SKIP })
        assertTrue(down.failed.toString(), down.failed.isEmpty())
        assertEquals("hello", File(phone, "docs/notes.txt").readText())

        // Things that only make sense on the Network screen are refused here.
        for (attempt in listOf<suspend () -> Unit>(
            { mounts.createDirectory("/net", "x") },
            { mounts.delete("/net/Home NAS") },
            { mounts.rename("/net/Home NAS", "y") },
            { mounts.list("/net/Missing") },
        )) {
            try {
                attempt()
                fail("Allowed something it shouldn't")
            } catch (_: FileSystemException) {
            }
        }

        // An edited connection is opened afresh; a remembered server key alone is not an edit.
        configs = listOf(configs[0].copy(hostKey = "aa"))
        mounts.list("/net/Home NAS")
        assertEquals(1, opened)
        configs = listOf(configs[0].copy(path = "/docs"))
        assertEquals(listOf("/net/Home NAS/notes.txt"), mounts.list("/net/Home NAS").map { it.path })
        assertEquals(2, opened)
    }

    private fun http(port: Int, path: String, method: String = "GET", headers: Map<String, String> = emptyMap(), body: ByteArray? = null): Triple<Int, Map<String, String>, ByteArray> {
        val connection = URL("http://127.0.0.1:$port$path").openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.instanceFollowRedirects = false
        headers.forEach { (k, v) -> connection.setRequestProperty(k, v) }
        if (body != null) {
            connection.doOutput = true
            connection.outputStream.use { it.write(body) }
        }
        val code = connection.responseCode
        val bytes = (if (code >= 400) connection.errorStream else connection.inputStream)?.use { it.readBytes() } ?: ByteArray(0)
        val out = connection.headerFields.filterKeys { it != null }.mapValues { it.value.joinToString(",") }
        return Triple(code, out, bytes)
    }

    @Test
    fun httpSharePagesRangesAndUploads() {
        val port = freePort()
        val server = HttpShare(ShareSettings(dir, port))
        server.start()
        closers += { server.stop() }

        val (code, headers, page) = http(port, "/")
        assertEquals(200, code)
        assertTrue(headers.getValue("Content-Type").startsWith("text/html"))
        val html = page.decodeToString()
        assertTrue(html.contains("href=\"/photo%20one.jpg\""))
        assertTrue(html.contains("href=\"/docs/\""))
        assertTrue(html.contains("Upload files"))

        val (fileCode, fileHeaders, bytes) = http(port, "/photo%20one.jpg")
        assertEquals(200, fileCode)
        assertEquals("image/jpeg", fileHeaders["Content-Type"])
        assertEquals(3000, bytes.size)

        val (rangeCode, rangeHeaders, part) = http(port, "/photo%20one.jpg", headers = mapOf("Range" to "bytes=100-199"))
        assertEquals(206, rangeCode)
        assertEquals("bytes 100-199/3000", rangeHeaders["Content-Range"])
        assertEquals(100, part.size)
        assertEquals((100 % 251).toByte(), part[0])
        assertEquals(416, http(port, "/photo%20one.jpg", headers = mapOf("Range" to "bytes=5000-")).first)
        assertEquals(500, http(port, "/photo%20one.jpg", headers = mapOf("Range" to "bytes=-500")).third.size)

        assertEquals(201, http(port, "/docs/up%20load.txt", "PUT", body = "sent".toByteArray()).first)
        assertEquals("sent", File(dir, "docs/up load.txt").readText())
        assertEquals(204, http(port, "/docs/up%20load.txt", "PUT", body = "again".toByteArray()).first)
        assertEquals("again", File(dir, "docs/up load.txt").readText())
        assertEquals(409, http(port, "/missing/x.txt", "PUT", body = "x".toByteArray()).first)
        assertEquals(404, http(port, "/nothing-here").first)
        assertEquals(204, http(port, "/docs/up%20load.txt", "DELETE").first)
        assertFalse(File(dir, "docs/up load.txt").exists())

        // Nothing outside the shared folder is reachable.
        File(dir.parentFile, "strata-secret.txt").apply { writeText("no"); deleteOnExit() }
        val escape = http(port, "/..%2Fstrata-secret.txt")
        assertTrue(escape.first == 404 || escape.first == 403)
        assertFalse(escape.third.decodeToString().contains("no\n") || escape.third.decodeToString() == "no")
    }

    @Test
    fun httpShareSignInAndReadOnly() {
        val port = freePort()
        val server = HttpShare(ShareSettings(dir, port, "me", "pass word", readOnly = true))
        server.start()
        closers += { server.stop() }
        val (code, headers, _) = http(port, "/")
        assertEquals(401, code)
        assertNotNull(headers["WWW-Authenticate"])
        val auth = mapOf("Authorization" to "Basic " + Base64.getEncoder().encodeToString("me:pass word".toByteArray()))
        val page = http(port, "/", headers = auth)
        assertEquals(200, page.first)
        assertFalse(page.third.decodeToString().contains("Upload files"))
        assertEquals(403, http(port, "/x.txt", "PUT", auth, "x".toByteArray()).first)
        assertEquals(403, http(port, "/docs/notes.txt", "DELETE", auth).first)
        assertTrue(File(dir, "docs/notes.txt").exists())
        assertEquals(401, http(port, "/", headers = mapOf("Authorization" to "Basic " + Base64.getEncoder().encodeToString("me:wrong".toByteArray()))).first)
    }

    @Test
    fun configChecksAndAddresses() {
        val ok = NetConfig(id = "1", name = "NAS", kind = NetKind.SMB, host = "192.168.1.5", share = "media", user = "me", path = "films")
        assertNull(ok.problem())
        assertEquals("smb://me@192.168.1.5:445/media/films", ok.address)
        assertEquals("Enter the shared folder's name", ok.copy(share = "").problem())
        assertEquals("Give the connection a name", ok.copy(name = " ").problem())
        assertEquals("The name can't contain /", ok.copy(name = "a/b").problem())
        assertEquals("Enter the server's address", ok.copy(host = "").problem())
        val dav = NetConfig(id = "2", name = "Cloud", kind = NetKind.WEBDAV, host = "dav.example.org", secure = true, path = "/remote.php/dav")
        assertEquals(443, dav.effectivePort)
        assertEquals("https://dav.example.org:443/remote.php/dav", dav.address)
        assertEquals("ftp://ftp.example.org:21", NetConfig(id = "3", name = "F", kind = NetKind.FTP, host = "ftp.example.org").address)
        assertEquals("Mon, 01 Jan 2024 00:00:00 GMT", HttpShare.httpDate(1704067200000))
    }

    @Test
    fun savedDataRoundTripsAndKeepsNamesUnique() {
        val nas = NetConfig(id = "1", name = "NAS", kind = NetKind.SMB, host = "nas", share = "media", password = "p\"w")
        var data = NetData().with(nas).with(nas.copy(id = "2")).with(nas.copy(id = "3", name = "nas "))
        // The third clashes with "NAS" and then with "NAS (2)", whatever the case.
        assertEquals(listOf("NAS", "NAS (2)", "nas (3)"), data.connections.map { it.name })
        assertEquals(3, data.connections.map { it.name.lowercase() }.toSet().size)
        data = data.with(nas.copy(host = "nas.local")).copy(share = ShareSetup(user = "me", password = "pw", readOnly = true))
        assertEquals("nas.local", data.connections[0].host)
        assertEquals(3, data.connections.size)
        val back = NetData.decode(data.encode())
        assertEquals(data, back)
        assertEquals(2, back.without("2").connections.size)
        assertEquals(NetData(), NetData.decode("not json"))
        assertEquals(NetData(), NetData.decode(""))
        assertNull(ShareSetup().problem())
        assertNotNull(ShareSetup(ftpPort = 80).problem())
        assertNotNull(ShareSetup(ftpPort = 8080).problem())
        assertNotNull(ShareSetup(user = "me").problem())
    }

    /** Servers that couldn't be read for a while come back beside the ones added since. */
    @Test
    fun oldServersJoinTheNewOnes() {
        fun c(id: String, name: String, host: String = "h") = NetConfig(id, name, NetKind.FTP, host)
        val now = NetData(listOf(c("3", "Home"), c("1", "NAS", "new")))
        val old = NetData(listOf(c("1", "NAS", "old"), c("2", "Home")), ShareSetup(user = "me"))
        val all = now.joinedWith(old)
        assertEquals(listOf("3" to "Home", "1" to "NAS", "2" to "Home (2)"), all.connections.map { it.id to it.name })
        assertEquals("new", all.connections[1].host)
        assertEquals("me", all.share.user)
    }
}

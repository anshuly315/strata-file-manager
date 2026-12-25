package app.strata.net

import app.strata.vfs.ConflictChoice
import app.strata.vfs.FileOperations
import app.strata.vfs.LocalFileSystem
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

/** The real clients and servers when the other side misbehaves: breaks off, is busy, shows a stranger's certificate. */
class MisbehavingServerTest {
    @get:Rule val temp = TemporaryFolder()
    private fun File.p() = path.replace('\\', '/')

    private class BadFtp(val files: MutableMap<String, String>, val cutAt: Int = -1, val busy: Boolean = false, val dropLine: Boolean = false) {
        val srv = ServerSocket(0); val log = java.util.Collections.synchronizedList(ArrayList<String>())
        init { thread(isDaemon = true) { while (true) { val s = try { srv.accept() } catch (_: Exception) { break }; thread(isDaemon = true) { try { serve(s) } catch (_: Exception) {} } } } }
        private fun serve(s: Socket) {
            val o = s.getOutputStream(); fun say(t: String) { o.write((t + "\r\n").toByteArray()); o.flush() }
            var data: ServerSocket? = null; var from = ""
            say("220 hi")
            for (line in s.getInputStream().bufferedReader().lineSequence()) {
                val cmd = line.substringBefore(' ').uppercase(); val arg = line.substringAfter(' ', ""); log += line
                when (cmd) {
                    "USER" -> say("331 pw"); "PASS" -> say("230 in"); "TYPE", "NOOP", "OPTS" -> say("200 ok")
                    "FEAT" -> say("211-Features\r\n MLST type*;size*;modify*;\r\n MLSD\r\n UTF8\r\n211 End")
                    "PASV" -> { data = ServerSocket(0); val p = data!!.localPort; say("227 Entering Passive Mode (127,0,0,1,${p / 256},${p % 256})") }
                    "EPSV" -> { data = ServerSocket(0); say("229 Entering Extended Passive Mode (|||${data!!.localPort}|)") }
                    "MLST" -> { val c = files[arg]; if (busy) say("450 Busy, try again") else if (c == null) say("550 No such file") else say("250-Listing\r\n type=file;size=${c.length};modify=20260101000000; $arg\r\n250 End") }
                    "RETR" -> { say("150 here"); val d = data!!.accept(); val c = files[arg]!!
                        d.getOutputStream().apply { write((if (cutAt >= 0) c.take(cutAt) else c).toByteArray()); flush() }; d.close()
                        if (dropLine) { s.close(); return }
                        say(if (cutAt >= 0) "426 Connection closed; transfer aborted." else "226 done") }
                    "STOR" -> { say("150 go"); val d = data!!.accept(); files[arg] = d.getInputStream().readBytes().decodeToString(); d.close(); say("226 done") }
                    "DELE" -> { files.remove(arg); say("250 gone") }
                    "RNFR" -> { from = arg; say("350 go on") }
                    "RNTO" -> { files[arg] = files.remove(from)!!; say("250 renamed") }
                    "QUIT" -> { say("221 bye"); s.close(); return }
                    else -> say("502 no")
                }
            }
        }
    }
    private fun client(s: BadFtp) = FtpFileSystem(NetConfig("i", "n", NetKind.FTP, "127.0.0.1", port = s.srv.localPort, user = "u", password = "p", timeoutSeconds = 5))

    /** Moving a film off an FTP server that says "transfer aborted" half way. */
    @Test fun ftpMoveOfAnAbortedDownload() = runBlocking {
        for (drop in listOf(false, true)) {
            val s = BadFtp(mutableMapOf("/film.mkv" to "0123456789"), cutAt = 4, dropLine = drop); val fs = client(s); val b = temp.newFolder("b$drop")
            val r = FileOperations().move(listOf(fs to "/film.mkv"), LocalFileSystem(), b.p(), { ConflictChoice.REPLACE })
                assertTrue("whole file still somewhere", s.files["/film.mkv"] == "0123456789" || File(b, "film.mkv").let { it.isFile && it.readText() == "0123456789" })
        }
    }

    /** Copying onto a busy FTP server that has a file of that name: is the person asked? */
    @Test fun ftpBusyIsNotAbsent() = runBlocking {
        val s = BadFtp(mutableMapOf("/x.txt" to "THEIRS"), busy = true); val fs = client(s); val a = File(temp.newFolder("a"), "x.txt").apply { writeText("MINE") }
        var asked = false
        val r = runCatching { FileOperations().copy(listOf(LocalFileSystem() to a.p()), fs, "/", { asked = true; ConflictChoice.SKIP }) }
        assertTrue("asked, or nothing overwritten", asked || s.files["/x.txt"] == "THEIRS")
    }

    /** FTPS without "trust its own certificate": a stranger's home-made certificate must be refused before the password goes out. */
    @Test fun ftpsRefusesAStrangersCertificate() = runBlocking {
        for (implicit in listOf(true, false)) {
            val dir = temp.newFolder("srv$implicit"); File(dir, "secret.txt").writeText("hello"); val port = ServerSocket(0).use { it.localPort }
            val share = FtpShare(ShareSettings(dir, port, "me", "secret"), tls = ShareKeys.tlsStore(File(temp.root, "k$implicit.p12")), secureOnly = implicit); share.start()
            val fs = FtpFileSystem(NetConfig("i", "n", NetKind.FTP, "127.0.0.1", port = port, user = "me", password = "secret", secure = true, implicitTls = implicit, trustAll = false))
            val got = runCatching { fs.list("/").map { it.name } }
            assertTrue("refused", got.isFailure)
            assertTrue(got.exceptionOrNull()?.message, got.exceptionOrNull()?.message.orEmpty().contains("can't verify the certificate"))
        }
    }

    /** With it: the first certificate is remembered, the same one gets in again, another is refused. */
    @Test fun ftpsRemembersAHomeServersCertificate() = runBlocking {
        val dir = temp.newFolder("home"); File(dir, "film.mkv").writeText("hello"); var seen = ""
        for ((round, keys) in listOf("one.p12", "one.p12", "two.p12").withIndex()) {
            val port = ServerSocket(0).use { it.localPort }
            val share = FtpShare(ShareSettings(dir, port, "me", "secret"), tls = ShareKeys.tlsStore(File(temp.root, keys)), secureOnly = false); share.start()
            var told = ""
            val fs = FtpFileSystem(NetConfig("i", "n", NetKind.FTP, "127.0.0.1", port = port, user = "me", password = "secret", secure = true, trustAll = true, hostKey = seen)) { told = it }
            val got = runCatching { fs.openInput("/film.mkv").use { it.readBytes().decodeToString() } }
            fs.close(); share.stop()
            when (round) {
                0 -> { assertEquals("hello", got.getOrNull()); assertTrue(told, told.startsWith("SHA256:")); seen = told }
                1 -> { assertEquals("hello", got.getOrNull()); assertEquals("", told) }
                else -> assertTrue(got.exceptionOrNull()?.message, got.exceptionOrNull()?.message.orEmpty().contains("different certificate"))
            }
        }
    }

    /** An upload to the phone's web share that breaks off half way must not take the good file's place. */
    @Test fun webShareUploadBreaksOff() {
        for (chunked in listOf(false, true)) {
            val dir = temp.newFolder("web$chunked"); val f = File(dir, "doc.txt").apply { writeText("THE GOOD OLD FILE") }; val port = ServerSocket(0).use { it.localPort }
            val share = HttpShare(ShareSettings(dir, port, "", "")); share.start()
            Socket("127.0.0.1", port).use { c ->
                val head = if (chunked) "Transfer-Encoding: chunked" else "Content-Length: 1000"
                val body = if (chunked) "64\r\nhalf" else "half"
                c.getOutputStream().apply { write("PUT /doc.txt HTTP/1.1\r\nHost: x\r\n$head\r\n\r\n$body".toByteArray()); flush() }
                c.shutdownOutput(); runCatching { c.getInputStream().readBytes() }
            }
            Thread.sleep(300); share.stop()
            assertEquals("THE GOOD OLD FILE", f.readText())
        }
    }

    /** MOVE of a file onto the folder it is in, and of a folder into itself, through the web share. */
    @Test fun webShareMoveOntoItsOwnFolder() {
        val dir = temp.newFolder("dav"); File(dir, "docs/sub").mkdirs(); File(dir, "docs/a.txt").writeText("A"); File(dir, "docs/b.txt").writeText("B"); File(dir, "docs/sub/c.txt").writeText("C")
        val port = ServerSocket(0).use { it.localPort }; val share = HttpShare(ShareSettings(dir, port, "", "")); share.start()
        fun ask(from: String, to: String): String = Socket("127.0.0.1", port).use { c -> c.soTimeout = 15000
            c.getOutputStream().apply { write("MOVE $from HTTP/1.1\r\nHost: x\r\nDestination: http://x$to\r\nConnection: close\r\n\r\n".toByteArray()); flush() }
            runCatching { c.getInputStream().bufferedReader().readLine() }.toString() }
        fun left() = dir.walk().filter { it.isFile }.map { it.relativeTo(dir).path.replace('\\', '/') }.sorted().toList()
        val one = ask("/docs", "/docs/sub/in")
        val two = ask("/docs/a.txt", "/docs"); share.stop()
        assertTrue(one + two, "403" in one && "403" in two)
        assertEquals(listOf("docs/a.txt", "docs/b.txt", "docs/sub/c.txt"), left())
    }

    /** Phones, like Windows, don't tell capitals apart: writing a name another way must not delete the file first. */
    @Test fun webShareChangesTheCaseOfAName() {
        val dir = temp.newFolder("case"); File(dir, "photo.jpg").writeText("P"); File(dir, "other.jpg").writeText("O")
        val port = ServerSocket(0).use { it.localPort }; val share = HttpShare(ShareSettings(dir, port, "", "")); share.start()
        fun ask(from: String, to: String): String = Socket("127.0.0.1", port).use { c -> c.soTimeout = 15000
            c.getOutputStream().apply { write("MOVE $from HTTP/1.1\r\nHost: x\r\nDestination: http://x$to\r\nConnection: close\r\n\r\n".toByteArray()); flush() }
            c.getInputStream().bufferedReader().readLine() }
        val renamed = ask("/photo.jpg", "/Photo.jpg"); val replaced = ask("/other.jpg", "/Photo.jpg"); share.stop()
        assertTrue(renamed, "201" in renamed); assertTrue(replaced, "204" in replaced)
        assertEquals(listOf("Photo.jpg=O"), dir.listFiles()!!.map { it.name + "=" + it.readText() })
    }
}

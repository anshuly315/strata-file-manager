package app.strata.net

import org.apache.sshd.common.keyprovider.KeyPairProvider
import org.apache.sshd.server.Environment
import org.apache.sshd.server.ExitCallback
import org.apache.sshd.server.SshServer
import org.apache.sshd.server.channel.ChannelSession
import org.apache.sshd.server.command.Command
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import kotlin.concurrent.thread

class TermScreenTest {
    @get:Rule val temp = TemporaryFolder()
    private val e = "\u001B"
    private fun TermScreen.text() = snapshot().lines.map { it.text.trimEnd() }

    @Test fun plainTextWrapsAndScrollsIntoThePast() {
        val t = TermScreen(5, 3)
        t.feed("abcdefg\r\n1\r\n2\r\n3")
        assertEquals(listOf("abcde", "fg", "1", "2", "3"), t.text())
        assertEquals(4 to 1, t.snapshot().let { it.row to it.col })
    }

    @Test fun lettersCutInTheMiddleOfBytes() {
        val t = TermScreen(20, 2)
        for (b in "né 日本 😀!".toByteArray()) t.feed(byteArrayOf(b))
        assertEquals("né 日本 😀!", t.text()[0])
    }

    @Test fun movingClearingInsertingDeleting() {
        val t = TermScreen(10, 4)
        t.feed("one\r\ntwo\r\nthree$e[2;1Hxx$e[K$e[1;2H$e[P$e[4;1Hz$e[1A$e[2@")
        assertEquals(listOf("oe", "xx", "t  hree", "z"), t.text())
        t.feed("$e[2J$e[H$e[3b"); assertEquals("zzz", t.text()[0].replace("2", "z"))
    }

    @Test fun coloursAndSwap() {
        val t = TermScreen(20, 1)
        t.feed("$e[1;31mred$e[0m $e[38;5;196ma$e[48;2;1;2;3mb$e[0;7mc")
        val s = t.snapshot().lines[0].spans
        assertEquals(TermScreen.Span(0, 3, 0xE0626A, null, true, false), s[0])
        assertEquals(0xFF0000, s[1].fore); assertEquals(0x010203, s[2].back)
        assertEquals(TermScreen.PAPER to TermScreen.PAPER_TEXT, s[3].fore to s[3].back)
    }

    @Test fun editorsUseTheirOwnScreenAndScrollAPart() {
        val t = TermScreen(8, 4)
        t.feed("shell$e[?1049h$e[H1\r\n2\r\n3\r\n4$e[2;3r$e[3;1H\r\nnew")
        assertEquals(listOf("1", "3", "new", "4"), t.text())
        t.feed("$e[2;1H${e}M"); assertEquals(listOf("1", "", "3", "4"), t.text())
        t.feed("$e[?1049l"); assertEquals("shell", t.text()[0]); assertEquals(5, t.snapshot().col)
    }

    @Test fun answersQuestionsAndKeepsModes() {
        val said = StringBuilder()
        val t = TermScreen(10, 3) { said.append(it) }
        t.feed("ab$e[6n$e[?1h$e[?2004h$e]0;my title\u0007x")
        assertEquals("$e[1;3R", said.toString())
        assertTrue(t.arrowsForProgram && t.bracketPaste); assertEquals("my title", t.title); assertEquals("abx", t.text()[0])
    }

    @Test fun resizingKeepsTheText() {
        val t = TermScreen(10, 4)
        t.feed("1\r\n2\r\n3\r\n4"); t.resize(6, 2)
        assertEquals(listOf("1", "2", "3", "4"), t.text()); assertEquals(3, t.snapshot().row)
        t.resize(12, 5); t.feed("!"); assertEquals("4!", t.text().first { it.startsWith("4") })
    }

    @Test fun nonsenseNeverBreaksIt() {
        val r = java.util.Random(9)
        val t = TermScreen(17, 7)
        val bits = listOf("$e[", "$e]", "$e", ";", "?", "9999", "H", "r", "L", "M", "@", "P", "m", "38;5;", "\n", "日", "h", "l", "1049", "S", "T", "\u0007", "é")
        repeat(20000) { t.feed(bits[r.nextInt(bits.size)]); if (it % 50 == 0) { t.feed(ByteArray(8).also(r::nextBytes)); t.resize(2 + r.nextInt(30), 2 + r.nextInt(20)) } }
        assertTrue(t.snapshot().lines.size >= 2)
    }

    /** A real sign-in to a real SSH server, with a small echoing program behind it. */
    @Test fun shellOnAServer() {
        val port = java.net.ServerSocket(0).use { it.localPort }
        System.setProperty("org.apache.sshd.security.provider.BC.enabled", "false")
        var term = ""
        val server = SshServer.setUpDefaultServer().apply {
            this.port = port
            keyPairProvider = KeyPairProvider.wrap(ShareKeys.sshKey(File(temp.root, "k")))
            setPasswordAuthenticator { u, p, _ -> u == "me" && p == "secret" }
            setShellFactory { object : Command {
                lateinit var i: InputStream; lateinit var o: OutputStream; lateinit var done: ExitCallback
                override fun setInputStream(s: InputStream) { i = s }
                override fun setOutputStream(s: OutputStream) { o = s }
                override fun setErrorStream(s: OutputStream) = Unit
                override fun setExitCallback(c: ExitCallback) { done = c }
                override fun start(c: ChannelSession, env: Environment) {
                    term = env.env["TERM"] + " " + env.env["COLUMNS"]
                    thread { o.write("ready> ".toByteArray()); o.flush(); while (true) { val b = i.read(); if (b < 0 || b == 4) break; o.write(b); o.flush() }; done.onExit(0) }
                }
                override fun destroy(c: ChannelSession) = Unit
            } }
            start()
        }
        try {
            var key = ""
            val shell = SshShell(NetConfig("1", "s", NetKind.SFTP, "127.0.0.1", port, "me", "secret"), 90, 20, { key = it }) {}
            fun until(what: () -> Boolean) { val end = System.currentTimeMillis() + 15000; while (!what() && System.currentTimeMillis() < end) Thread.sleep(20); assertTrue(what()) }
            shell.start(); until { shell.screen.text()[0].startsWith("ready>") }
            shell.send("ls é"); until { shell.screen.text()[0] == "ready> ls é" }
            assertEquals("xterm-256color 90", term); assertTrue(key.isNotEmpty())
            shell.send("\u0004"); until { shell.ended != null }
            val bad = SshShell(NetConfig("1", "s", NetKind.SFTP, "127.0.0.1", port, "me", "nope"), 90, 20) {}
            bad.start(); until { bad.ended != null }; assertTrue(bad.ended!!.contains("Wrong user name or password"))
        } finally { server.stop(true) }
    }
}

package app.strata.net

import net.schmizz.sshj.SSHClient
import net.schmizz.sshj.connection.channel.direct.Session
import java.io.Closeable
import java.util.concurrent.Executors
import kotlin.concurrent.thread

/** A command line on a saved SSH server, signed in the same way as its files are. [onChange] is called when there is something new to show. */
class SshShell(private val config: NetConfig, cols: Int, rows: Int, private val onHostKey: (String) -> Unit = {}, private val onChange: () -> Unit) : Closeable {
    val screen = TermScreen(cols, rows) { send(it) }

    /** Why it ended; null while it runs. */
    @Volatile var ended: String? = null
        private set
    @Volatile var ready = false
        private set

    @Volatile private var ssh: SSHClient? = null
    @Volatile private var shell: Session.Shell? = null
    @Volatile private var closed = false

    /** What is typed goes out in order, away from the caller's thread. */
    private val out = Executors.newSingleThreadExecutor { Thread(it, "ssh-type").apply { isDaemon = true } }

    fun start() {
        thread(name = "ssh-shell", isDaemon = true) {
            var why = "The server ended the session"
            try {
                val client = signInSsh(config, config.hostKey, onHostKey)
                ssh = client
                if (closed) return@thread
                // An idle line is otherwise forgotten by routers on the way.
                client.connection.keepAlive.keepAliveInterval = 30
                client.timeout = 0
                val session = client.startSession()
                session.allocatePTY("xterm-256color", screen.cols, screen.rows, 0, 0, emptyMap())
                val s = session.startShell()
                shell = s
                ready = true
                // The size may have changed while signing in.
                runCatching { s.changeWindowDimensions(screen.cols, screen.rows, 0, 0) }
                onChange()
                val buffer = ByteArray(16 * 1024)
                val input = s.inputStream
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    screen.feed(buffer, n)
                    onChange()
                }
            } catch (e: Exception) {
                why = e.message ?: "The connection broke"
            } finally {
                ready = false
                ended = why
                close()
                onChange()
            }
        }
    }

    fun send(text: String) {
        runCatching { out.execute { runCatching { shell?.outputStream?.apply { write(text.toByteArray()); flush() } } } }
    }

    fun resize(cols: Int, rows: Int) {
        if (cols < 2 || rows < 2 || (cols == screen.cols && rows == screen.rows)) return
        screen.resize(cols, rows)
        runCatching { out.execute { runCatching { shell?.changeWindowDimensions(cols, rows, 0, 0) } } }
        onChange()
    }

    override fun close() {
        if (closed) return
        closed = true
        out.shutdown()
        thread(name = "ssh-close", isDaemon = true) { runCatching { ssh?.disconnect() } }
    }
}

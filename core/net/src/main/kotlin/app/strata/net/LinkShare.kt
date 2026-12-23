package app.strata.net

import java.io.Closeable
import java.io.File
import java.security.SecureRandom

/**
 * Offers just [files] to whoever has the link, for as long as it is open. The link holds a secret made anew each time;
 * without it the server says nothing about what it has. Nothing else on the phone can be reached and nothing changed.
 */
class LinkShare(private val files: List<File>, port: Int = 0) : Closeable {
    private val secret = ByteArray(9).also { SecureRandom().nextBytes(it) }.joinToString("") { ALPHABET[(it.toInt() and 0xFF) % ALPHABET.length].toString() }

    /** Goes up with each whole file sent. */
    @Volatile var sent = 0
        private set

    private val server = object : HttpShare(ShareSettings(File("/"), port, readOnly = true), "Strata") {
        override fun handle(request: Request): Reply {
            val parts = request.path.split('/').filter { it.isNotEmpty() }
            if (request.method !in setOf("GET", "HEAD") || parts.firstOrNull() != secret) return text(404, "Not found")
            if (parts.size == 1) return Reply(200, bytes = page().toByteArray()).apply {
                headers["Content-Type"] = "text/html; charset=utf-8"
                headers["Cache-Control"] = "no-store"
            }
            val file = parts.getOrNull(1)?.toIntOrNull()?.let(files::getOrNull)?.takeIf { it.exists() } ?: return text(404, "Not found")
            if (request.method == "GET" && request.headers["range"] == null) sent++
            return if (file.isDirectory) zipped(file, links = false) else get(request, file).apply {
                headers["Content-Disposition"] = "attachment; filename*=UTF-8''${encode(file.name)}"
            }
        }
    }

    fun start() = server.start()
    override fun close() = server.close()

    /** The link's path, to put after the phone's address. */
    val link: String get() = ":${server.boundPort}/$secret/"

    private fun page() = buildString {
        append(HttpShare.PAGE_HEAD.replace("{title}", "Files for you"))
        append("<header><h1>Files for you</h1><nav>From Strata, on the same Wi-Fi</nav></header><ul>")
        files.forEachIndexed { i, f ->
            append("<li><a class=\"n\" href=\"/$secret/$i/${HttpShare.encode(f.name)}\">${HttpShare.escape(f.name)}</a>")
            append("<span class=\"s\">${if (f.isDirectory) "Folder, as ZIP" else HttpShare.size(f.length())}</span></li>")
        }
        append("</ul></body></html>")
    }

    private companion object { const val ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789AB" }
}

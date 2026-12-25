package app.strata.net

import app.strata.vfs.FileSystem
import app.strata.vfs.FileSystemException
import app.strata.vfs.Paths
import app.strata.vfs.Progress
import app.strata.vfs.partPath
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLDecoder
import java.util.concurrent.TimeUnit

/** Fetches the file behind a web link into a folder, which can be anywhere Strata reaches. */
object LinkDownload {
    private val http = OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()

    /** The address in [text], or null when it isn't a web link. */
    internal fun address(text: String): HttpUrl? = text.trim().let { if ("://" in it || it.isEmpty()) it else "https://$it" }.toHttpUrlOrNull()?.takeIf { '.' in it.host || it.host == "localhost" || ':' in it.host }

    fun isLink(text: String): Boolean = address(text) != null

    /** What to call the file: what the site says, else the end of the address. Never anything that could leave the folder. */
    internal fun nameFor(disposition: String?, url: HttpUrl, type: String?): String {
        val said = disposition?.let { d ->
            Regex("filename\\*=(?:UTF-8|utf-8)''([^;]+)").find(d)?.groupValues?.get(1)?.let { runCatching { URLDecoder.decode(it.trim().replace("+", "%2B"), "UTF-8") }.getOrNull() }
                ?: Regex("filename=\"([^\"]+)\"").find(d)?.groupValues?.get(1)
                ?: Regex("filename=([^;]+)").find(d)?.groupValues?.get(1)?.trim()
        }
        val raw = said ?: url.pathSegments.lastOrNull { it.isNotEmpty() } ?: url.host
        val name = raw.substringAfterLast('/').substringAfterLast('\\').filter { it >= ' ' && it !in ":*?\"<>|" }.trim().trimStart('.').take(150).ifEmpty { "download" }
        val page = type?.substringBefore(';')?.trim() == "text/html"
        return if (page && !name.lowercase().let { it.endsWith(".html") || it.endsWith(".htm") }) "$name.html" else name
    }

    /** Downloads [link] into [folder] and returns the new file's name. A file that stops half way is not left behind. */
    suspend fun fetch(link: String, fs: FileSystem, folder: String, onProgress: (Progress) -> Unit = {}): String {
        val url = address(link) ?: throw FileSystemException("That isn't a web link")
        val job = currentCoroutineContext()
        val call = http.newCall(Request.Builder().url(url).header("User-Agent", "Mozilla/5.0 (Android) Strata").build())
        try {
            call.execute().use { answer ->
                if (!answer.isSuccessful) throw FileSystemException(
                    when (answer.code) { 401, 403 -> "The site doesn't allow this download without signing in"; 404, 410 -> "There is nothing at that link any more"; else -> "The site answered with error ${answer.code}" },
                )
                val body = answer.body ?: throw FileSystemException("The site sent nothing")
                val wanted = nameFor(answer.header("Content-Disposition"), answer.request.url, answer.header("Content-Type"))
                var name = wanted
                var n = 2
                while (fs.stat(Paths.join(folder, name)) != null) name = Paths.numbered(wanted, n++, false)
                val part = partPath(Paths.join(folder, name))
                val total = body.contentLength().coerceAtLeast(0)
                try {
                    fs.openOutput(part).use { out ->
                        body.byteStream().use { input ->
                            val buffer = ByteArray(128 * 1024)
                            var done = 0L
                            while (true) {
                                job.ensureActive()
                                val read = input.read(buffer)
                                if (read < 0) break
                                out.write(buffer, 0, read)
                                done += read
                                onProgress(Progress(0, 1, done, total, name))
                            }
                        }
                    }
                    fs.rename(part, name)
                } catch (e: Throwable) {
                    app.strata.vfs.tidy { fs.delete(part) }
                    throw e
                }
                return name
            }
        } catch (e: java.net.UnknownHostException) {
            throw FileSystemException("Couldn't find ${url.host}. Check the link and the internet connection.", e)
        } catch (e: java.io.IOException) {
            throw FileSystemException("The download stopped: ${e.message ?: "the connection was lost"}", e)
        }
    }
}

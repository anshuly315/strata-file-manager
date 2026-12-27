package app.strata.net

import app.strata.vfs.FileSystemException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * A cloud service's sign-in, the way apps without a secret do it (OAuth 2 with PKCE): the browser shows the
 * service's own page, the service sends the browser back to a small server on the phone itself with a one-time
 * code, and the code is traded for tokens. Strata never sees the password.
 */
class OAuthApp(
    val service: String,
    val authorizeUrl: String,
    val tokenUrl: String,
    val clientId: String,
    /** Space-separated, or null when the service takes none. */
    val scope: String?,
    /** Anything else the service wants on its sign-in page, e.g. Dropbox's token_access_type=offline. */
    val extra: Map<String, String> = emptyMap(),
    /** Sent with a refresh too (Microsoft wants the scope again). */
    val scopeOnRefresh: Boolean = false,
    /** Only for services that give even a phone app a "secret" to send along (Google's desktop apps). */
    val clientSecret: String? = null,
    /** What to tell the person when the service no longer accepts the saved sign-in. */
    val expired: String? = null,
) {
    class Tokens(val access: String, val refresh: String?, val expiresInSeconds: Long)

    /** One sign-in attempt's secrets. */
    class Attempt(val verifier: String, val state: String, val redirect: String, val url: String)

    fun begin(redirect: String): Attempt {
        val verifier = randomText(48)
        val state = randomText(16)
        val url = authorizeUrl.toHttpUrl().newBuilder().apply {
            addQueryParameter("client_id", clientId)
            addQueryParameter("response_type", "code")
            addQueryParameter("redirect_uri", redirect)
            addQueryParameter("code_challenge", challenge(verifier))
            addQueryParameter("code_challenge_method", "S256")
            addQueryParameter("state", state)
            scope?.let { addQueryParameter("scope", it) }
            for ((k, v) in extra) addQueryParameter(k, v)
        }.build().toString()
        return Attempt(verifier, state, redirect, url)
    }

    /** Trades the code the browser brought back for tokens. */
    fun exchange(attempt: Attempt, code: String): Tokens = exchange(TokenKeeper.defaultHttp, attempt, code)

    fun exchange(http: OkHttpClient, attempt: Attempt, code: String): Tokens = post(
        http,
        FormBody.Builder()
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("client_id", clientId)
            .add("redirect_uri", attempt.redirect)
            .add("code_verifier", attempt.verifier)
            .apply { scope?.let { add("scope", it) } }
            .apply { clientSecret?.let { add("client_secret", it) } }
            .build(),
    )

    fun refresh(http: OkHttpClient, refreshToken: String): Tokens = post(
        http,
        FormBody.Builder()
            .add("grant_type", "refresh_token")
            .add("refresh_token", refreshToken)
            .add("client_id", clientId)
            .apply { if (scopeOnRefresh) scope?.let { add("scope", it) } }
            .apply { clientSecret?.let { add("client_secret", it) } }
            .build(),
    )

    private fun post(http: OkHttpClient, form: FormBody): Tokens {
        val request = Request.Builder().url(tokenUrl).post(form).header("Accept", "application/json").build()
        http.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            val o = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull()
            if (!response.isSuccessful || o == null) {
                val error = o?.str("error")
                val detail = o?.str("error_description")?.lineSequence()?.firstOrNull()
                throw if (error == "invalid_grant") {
                    FileSystemException(expired ?: "$service needs you to sign in again: open Network, remove it and add it again")
                } else if (error == "invalid_client") {
                    FileSystemException("$service doesn't know this key. Check that the ID and the secret were copied whole, and belong together")
                } else {
                    FileSystemException("$service didn't sign Strata in: ${detail ?: error ?: "it answered ${response.code}"}")
                }
            }
            return Tokens(
                access = o.str("access_token") ?: throw FileSystemException("$service sent no access token"),
                refresh = o.str("refresh_token"),
                expiresInSeconds = o.str("expires_in")?.toLongOrNull() ?: 3600,
            )
        }
    }

    companion object {
        private val random = SecureRandom()

        internal fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

        fun randomText(bytes: Int): String {
            val b = ByteArray(bytes)
            random.nextBytes(b)
            return Base64.getUrlEncoder().withoutPadding().encodeToString(b)
        }

        fun challenge(verifier: String): String =
            Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
    }
}

/**
 * Keeps a current access token for one saved sign-in, fetching a new one with the refresh token when it runs
 * out. Some services hand out a new refresh token each time; [onNewRefresh] hears of it so it can be saved.
 */
class TokenKeeper internal constructor(
    private val app: OAuthApp,
    @Volatile private var refreshToken: String,
    private val onNewRefresh: (String) -> Unit,
    private val http: OkHttpClient,
    private val clock: () -> Long,
) {
    constructor(app: OAuthApp, refreshToken: String, onNewRefresh: (String) -> Unit = {}) :
        this(app, refreshToken, onNewRefresh, defaultHttp, System::currentTimeMillis)

    private var access: String? = null
    private var until = 0L

    /** Seeds the keeper with the token the sign-in just gave, so the first call needs no refresh. */
    @Synchronized
    fun seed(token: String, expiresInSeconds: Long) {
        access = token
        until = clock() + expiresInSeconds * 1000
    }

    /** A current access token. Blocks on the network when a new one is needed. */
    @Synchronized
    fun get(): String {
        access?.takeIf { clock() < until - 60_000 }?.let { return it }
        val fresh = app.refresh(http, refreshToken)
        access = fresh.access
        until = clock() + fresh.expiresInSeconds * 1000
        fresh.refresh?.takeIf { it.isNotEmpty() && it != refreshToken }?.let {
            refreshToken = it
            onNewRefresh(it)
        }
        return fresh.access
    }

    /** The service turned [old] down, so the next [get] fetches a new one. */
    @Synchronized
    fun rejected(old: String) {
        if (access == old) access = null
    }

    internal companion object {
        val defaultHttp: OkHttpClient by lazy {
            OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
        }
    }
}

/**
 * The small server on the phone that the browser comes back to after signing in. It listens only on the phone's
 * own loopback addresses, so nothing else on the network can reach it, and only until the code arrives.
 */
class LoopbackReceiver(port: Int = PORT, private val page: (ok: Boolean) -> String = ::defaultPage) : Closeable {
    private val sockets: List<ServerSocket> = buildList {
        for (host in listOf("127.0.0.1", "::1")) {
            runCatching {
                add(ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(InetAddress.getByName(host), port))
                })
            }
        }
    }.ifEmpty { throw FileSystemException("Strata couldn't open its sign-in return point on port $port; another app may be using it") }

    /** Where the service sends the browser back to. */
    val redirect: String = "http://localhost:${sockets.first().localPort}/"

    private val lock = Object()
    private var result: Pair<String?, String?>? = null // code, error
    @Volatile private var closed = false

    init {
        for (s in sockets) {
            thread(name = "sign-in-return", isDaemon = true) {
                while (!closed) {
                    val client = try {
                        s.accept()
                    } catch (_: IOException) {
                        break
                    }
                    runCatching { serve(client) }
                }
            }
        }
    }

    private var expectState: String? = null

    private fun serve(client: Socket): Unit = client.use { c ->
        c.soTimeout = 10_000
        val line = c.getInputStream().bufferedReader(Charsets.ISO_8859_1).readLine() ?: return
        // Read and drop the headers' first part is enough: the browser doesn't wait for us to read them all.
        val target = line.split(' ').getOrNull(1) ?: return
        val query = parseQuery(target.substringAfter('?', ""))
        val code = query["code"]
        val error = query["error_description"] ?: query["error"]
        val state = query["state"]
        val counts = (code != null || error != null) && (expectState == null || state == expectState)
        val html = page(code != null && counts)
        val bytes = html.toByteArray()
        val out = c.getOutputStream()
        out.write(
            ("HTTP/1.1 ${if (counts || target == "/") 200 else 404} OK\r\nContent-Type: text/html; charset=utf-8\r\n" +
                "Content-Length: ${bytes.size}\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n").toByteArray(),
        )
        out.write(bytes)
        out.flush()
        if (counts) {
            synchronized(lock) {
                if (result == null) {
                    result = code to error
                    lock.notifyAll()
                }
            }
        }
    }

    /** Waits for the browser to come back and returns the code; throws if the user said no or it took too long. */
    fun await(attempt: OAuthApp.Attempt, service: String, timeoutMillis: Long = 10 * 60_000L): String {
        expectState = attempt.state
        val end = System.currentTimeMillis() + timeoutMillis
        synchronized(lock) {
            while (result == null && !closed) {
                val left = end - System.currentTimeMillis()
                if (left <= 0) throw FileSystemException("Signing in to $service took too long; try again")
                lock.wait(left)
            }
        }
        val (code, error) = result ?: throw FileSystemException("Signing in to $service was cancelled")
        return code ?: throw FileSystemException("$service didn't let Strata in${error?.let { ": $it" } ?: ""}")
    }

    override fun close() {
        closed = true
        synchronized(lock) { lock.notifyAll() }
        sockets.forEach { runCatching { it.close() } }
    }

    companion object {
        /** The fixed port registered with each service as http://localhost:53682/. */
        const val PORT = 53682

        fun parseQuery(q: String): Map<String, String> = q.split('&').filter { it.isNotEmpty() }.associate { part ->
            val k = part.substringBefore('=')
            val v = part.substringAfter('=', "")
            URLDecoder.decode(k, "UTF-8") to URLDecoder.decode(v, "UTF-8")
        }

        fun defaultPage(ok: Boolean): String = """
            <!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"><title>Strata</title>
            <style>body{font-family:sans-serif;margin:3em 1.5em;text-align:center}a{display:inline-block;margin-top:1.5em;padding:.8em 1.6em;border-radius:2em;background:#3d5afe;color:#fff;text-decoration:none}</style></head>
            <body><h2>${if (ok) "Signed in" else "Not signed in"}</h2>
            <p>${if (ok) "You can go back to Strata now." else "Go back to Strata and try again."}</p>
            <a href="intent:#Intent;action=android.intent.action.MAIN;category=android.intent.category.LAUNCHER;package=dev.anshul.strata;end">Back to Strata</a>
            </body></html>
        """.trimIndent()
    }
}

/**
 * Collects what is written in a temporary file and hands the file over on close, for services whose uploads
 * need the size up front or go up in parts. The file is deleted afterwards either way.
 */
internal class SpoolOutputStream(private val upload: (File) -> Unit) : OutputStream(), app.strata.vfs.Abandonable {
    private val file: File = File.createTempFile("strata-up", ".part")
    private val out = FileOutputStream(file).buffered(256 * 1024)
    private var done = false

    override fun write(b: Int) = out.write(b)

    override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)

    override fun close() {
        if (done) return
        done = true
        try {
            out.close()
            upload(file)
        } finally {
            file.delete()
        }
    }

    /** Nothing has been sent yet, so nothing changes on the service. */
    override fun abandon() {
        if (done) return
        done = true
        runCatching { out.close() }
        file.delete()
    }
}

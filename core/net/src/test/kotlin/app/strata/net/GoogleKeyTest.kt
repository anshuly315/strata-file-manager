package app.strata.net

import com.sun.net.httpserver.HttpServer
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import app.strata.vfs.FileSystemException

class GoogleKeyTest {
    private val key = GoogleKey("123-abc.apps.googleusercontent.com", "not-a-real-secret")

    @Test
    fun saysWhatIsWrongWithAKey() {
        assertNull(key.problem())
        assertNotNull(key.copy(id = "").problem())
        assertNotNull(key.copy(secret = "").problem())
        assertNotNull(key.copy(id = "123-abc").problem())
        assertNotNull(key.copy(secret = "two parts").problem())
    }

    @Test
    fun readsTheFileGoogleOffers() {
        val file = """{"installed":{"client_id":"${key.id}","project_id":"strata","client_secret":"${key.secret}","redirect_uris":["http://localhost"]}}"""
        assertEquals(key, GoogleKey.fromFile(file))
        // A key for a website can't sign a phone in.
        assertNull(GoogleKey.fromFile(file.replace("installed", "web")))
        assertNull(GoogleKey.fromFile(key.id))
    }

    @Test
    fun asksGoogleForALastingSignIn() {
        val sent = LoopbackReceiver.parseQuery(googleApp(key).begin("http://localhost:53682/").url.substringAfter('?'))
        assertEquals(key.id, sent["client_id"])
        assertEquals("offline", sent["access_type"])
        assertEquals("consent", sent["prompt"])
        assertEquals("https://www.googleapis.com/auth/drive", sent["scope"])
        assertTrue(key.secret !in sent.values)
    }

    @Test
    fun sendsTheSecretAndExplainsRefusals() {
        val forms = ArrayList<Map<String, String>>()
        var answer = 200 to """{"access_token":"a1","refresh_token":"r1","expires_in":3600}"""
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex ->
            forms += LoopbackReceiver.parseQuery(ex.requestBody.readBytes().decodeToString())
            val bytes = answer.second.toByteArray()
            ex.sendResponseHeaders(answer.first, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val real = googleApp(key)
            val app = OAuthApp(
                real.service, real.authorizeUrl, "http://127.0.0.1:${server.address.port}/token", real.clientId, real.scope, real.extra,
                clientSecret = real.clientSecret, expired = real.expired,
            )
            val http = OkHttpClient()
            app.exchange(http, app.begin("http://localhost:53682/"), "code")
            assertEquals(key.secret, forms.last()["client_secret"])

            fun refresh() = TokenKeeper(app, "r1", {}, http, System::currentTimeMillis).get()
            assertEquals("a1", refresh())
            assertEquals(key.secret, forms.last()["client_secret"])
            answer = 400 to """{"error":"invalid_grant"}"""
            assertTrue("Publish app" in assertThrows(FileSystemException::class.java) { refresh() }.message!!)
            answer = 401 to """{"error":"invalid_client"}"""
            assertTrue("doesn't know this key" in assertThrows(FileSystemException::class.java) { refresh() }.message!!)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun aNewSignInRenewsTheSameAccountsPlaces() {
        val mine = NetConfig(id = "1", name = "Drive", kind = NetKind.GDRIVE, host = "", user = "me@example.com")
        val shared = mine.copy(id = "2", name = "Team", share = "x")
        val other = mine.copy(id = "3", name = "Work", user = "work@example.com")
        val dropbox = mine.copy(id = "4", name = "Dropbox", kind = NetKind.DROPBOX)
        val signed = mine.copy(id = "9", name = "Google Drive", password = "r", domain = key.id, privateKey = key.secret)
        val got = signed.renews(listOf(shared, other, dropbox, mine))
        assertEquals(listOf("Drive", "Team"), got.map { it.name })
        assertTrue(got.all { it.password == "r" && GoogleKey.of(it) == key })
        assertEquals("x", got[1].share)
        assertTrue(signed.copy(user = "").renews(listOf(mine)).isEmpty())
        assertNull(GoogleKey.of(mine))
    }
}

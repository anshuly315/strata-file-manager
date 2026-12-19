package app.strata.net

import app.strata.vfs.FileSystemException
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.time.Instant

/** A small S3 in memory, path style, that checks every request's signature as the real one would. */
private class FakeS3(val access: String, val secret: String) {
    val buckets = sortedMapOf("photos" to sortedMapOf<String, ByteArray>(), "backups" to sortedMapOf())
    val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    var badSignatures = 0

    init {
        server.createContext("/") { ex -> try { handle(ex) } catch (e: Exception) { reply(ex, 500, e.toString()) } }
        server.start()
    }

    val host get() = "127.0.0.1:${server.address.port}"

    private fun reply(ex: HttpExchange, code: Int, body: String = "") {
        val bytes = body.toByteArray()
        if (ex.requestMethod == "HEAD") { ex.sendResponseHeaders(code, -1); ex.close(); return }
        ex.sendResponseHeaders(code, if (bytes.isEmpty()) -1 else bytes.size.toLong())
        if (bytes.isNotEmpty()) ex.responseBody.use { it.write(bytes) } else ex.close()
    }

    private fun error(ex: HttpExchange, code: Int, name: String) = reply(ex, code, "<Error><Code>$name</Code><Message>$name</Message></Error>")

    private fun dec(s: String) = URLDecoder.decode(s.replace("+", "%2B"), "UTF-8")

    private fun handle(ex: HttpExchange) {
        val rawPath = ex.requestURI.rawPath
        val rawQuery = ex.requestURI.rawQuery.orEmpty()
        val body = ex.requestBody.readBytes()
        // Check the signature exactly as S3 does.
        val auth = ex.requestHeaders.getFirst("Authorization").orEmpty()
        val signedNames = auth.substringAfter("SignedHeaders=").substringBefore(",").split(';')
        val headers = signedNames.associateWith { ex.requestHeaders.getFirst(it).orEmpty() }
        val payload = ex.requestHeaders.getFirst("x-amz-content-sha256").orEmpty()
        if (payload != S3Sign.sha256Hex(body)) { badSignatures++; return error(ex, 400, "XAmzContentSHA256Mismatch") }
        val query = rawQuery.split('&').filter { it.isNotEmpty() }.map { dec(it.substringBefore('=')) to dec(it.substringAfter('=', "")) }
        val expected = S3Sign.authorization(ex.requestMethod, rawPath, S3Sign.canonicalQuery(query), headers, payload, access, secret, "us-east-1", ex.requestHeaders.getFirst("x-amz-date"))
        if (expected != auth) { badSignatures++; return error(ex, 403, "SignatureDoesNotMatch") }

        val parts = rawPath.trimStart('/').split('/', limit = 2)
        val bucketName = dec(parts[0])
        val key = if (parts.size > 1) parts[1].split('/').joinToString("/") { dec(it) } else ""
        if (bucketName.isEmpty()) {
            return reply(ex, 200, "<ListAllMyBucketsResult><Buckets>" + buckets.keys.joinToString("") { "<Bucket><Name>$it</Name><CreationDate>2024-01-01T00:00:00.000Z</CreationDate></Bucket>" } + "</Buckets></ListAllMyBucketsResult>")
        }
        val bucket = buckets[bucketName] ?: return error(ex, 404, "NoSuchBucket")
        val q = query.toMap()
        when (ex.requestMethod) {
            "GET" -> if (key.isEmpty()) {
                val prefix = q["prefix"].orEmpty()
                val delimiter = q["delimiter"]
                val folders = sortedSetOf<String>()
                val sb = StringBuilder("<ListBucketResult xmlns=\"http://s3.amazonaws.com/doc/2006-03-01/\"><IsTruncated>false</IsTruncated>")
                for ((k, v) in bucket) {
                    if (!k.startsWith(prefix)) continue
                    val rest = k.removePrefix(prefix)
                    if (delimiter != null && rest.contains('/') && rest.substringAfter('/').isNotEmpty() || delimiter != null && rest.endsWith("/") && rest.isNotEmpty()) {
                        folders += prefix + rest.substringBefore('/') + "/"; continue
                    }
                    sb.append("<Contents><Key>${k.replace("&", "&amp;")}</Key><Size>${v.size}</Size><LastModified>2024-05-01T10:00:00.000Z</LastModified></Contents>")
                }
                for (f in folders) sb.append("<CommonPrefixes><Prefix>${f.replace("&", "&amp;")}</Prefix></CommonPrefixes>")
                reply(ex, 200, sb.append("</ListBucketResult>").toString())
            } else {
                val bytes = bucket[key] ?: return error(ex, 404, "NoSuchKey")
                ex.sendResponseHeaders(200, if (bytes.isEmpty()) -1 else bytes.size.toLong())
                if (bytes.isNotEmpty()) ex.responseBody.use { it.write(bytes) } else ex.close()
            }
            "HEAD" -> {
                val bytes = bucket[key] ?: return reply(ex, 404)
                ex.responseHeaders.add("Content-Length", bytes.size.toString())
                ex.sendResponseHeaders(200, -1); ex.close()
            }
            "PUT" -> {
                val copy = ex.requestHeaders.getFirst("x-amz-copy-source")
                if (copy != null) {
                    val from = copy.trimStart('/').split('/', limit = 2)
                    val src = buckets[dec(from[0])]?.get(from[1].split('/').joinToString("/") { dec(it) }) ?: return error(ex, 404, "NoSuchKey")
                    bucket[key] = src
                    reply(ex, 200, "<CopyObjectResult/>")
                } else {
                    bucket[key] = body
                    reply(ex, 200)
                }
            }
            "DELETE" -> { bucket.remove(key); reply(ex, 204) }
            else -> reply(ex, 405)
        }
    }
}

class S3Test {
    private val s3 = FakeS3("AKTEST", "secret/key+1")

    @After fun stop() = s3.server.stop(0)

    private fun fs(bucket: String = "", access: String = "AKTEST", secret: String = "secret/key+1") = S3FileSystem(
        NetConfig(id = "t", name = "Test", kind = NetKind.S3, host = s3.host, user = access, password = secret, share = bucket, domain = "us-east-1"),
        clock = { Instant.parse("2026-12-19T10:00:00Z") },
    )

    @Test fun listsBucketsAtTheTopWithNoBucketSet() = runTest {
        assertEquals(listOf("backups", "photos"), fs().list("/").map { it.name })
        assertTrue(fs().list("/").all { it.isDirectory })
    }

    @Test fun writesReadsRenamesAndDeletes() = runTest {
        val fs = fs("photos")
        fs.createDirectory("/", "Trip 2024 & more")
        fs.openOutput("/Trip 2024 & more/été+1.txt").use { it.write("bonjour".toByteArray()) }
        val top = fs.list("/")
        assertEquals(listOf("Trip 2024 & more"), top.map { it.name })
        val inside = fs.list("/Trip 2024 & more")
        assertEquals(listOf("été+1.txt"), inside.map { it.name })
        assertEquals(7L, inside.single().size)
        assertEquals("bonjour", fs.openInput("/Trip 2024 & more/été+1.txt").use { it.readBytes().decodeToString() })
        assertEquals(7L, fs.stat("/Trip 2024 & more/été+1.txt")!!.size)
        assertTrue(fs.stat("/Trip 2024 & more")!!.isDirectory)

        fs.rename("/Trip 2024 & more", "Trip")
        assertEquals(listOf("Trip"), fs.list("/").map { it.name })
        assertEquals("bonjour", fs.openInput("/Trip/été+1.txt").use { it.readBytes().decodeToString() })
        assertNull(fs.stat("/Trip 2024 & more"))

        fs.delete("/Trip")
        assertEquals(emptyList<String>(), fs.list("/").map { it.name })
        assertEquals(0, s3.badSignatures)
    }

    @Test fun pathsUnderNoBucketGoIntoTheNamedBucket() = runTest {
        val fs = fs()
        fs.openOutput("/backups/a/b.bin").use { it.write(ByteArray(3)) }
        assertEquals(listOf("a"), fs.list("/backups").map { it.name })
        assertEquals(3L, fs.list("/backups/a").single().size)
    }

    @Test fun aWrongSecretIsSaidPlainly() = runTest {
        val e = runCatching { fs("photos", secret = "nope").list("/") }.exceptionOrNull()
        assertTrue(e is FileSystemException)
        assertTrue(e!!.message!!, e.message!!.contains("secret key doesn't match"))
    }
}

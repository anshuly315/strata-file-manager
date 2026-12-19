package app.strata.net

import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * AWS Signature Version 4 for S3 and the services that copy it (Backblaze B2, Cloudflare R2, Wasabi,
 * MinIO). Written from AWS's published description; checked against its own worked example in the tests.
 */
object S3Sign {
    const val EMPTY_SHA256 = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"
    private val STAMP = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC)

    /** Percent-encodes everything but letters, digits and - _ . ~, as S3 expects; '/' too unless [keepSlash]. */
    fun encode(text: String, keepSlash: Boolean = false): String {
        val out = StringBuilder()
        for (b in text.toByteArray(Charsets.UTF_8)) {
            val c = b.toInt() and 0xFF
            val ch = c.toChar()
            if (ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' || ch == '-' || ch == '_' || ch == '.' || ch == '~' || (keepSlash && ch == '/')) {
                out.append(ch)
            } else {
                out.append('%').append("0123456789ABCDEF"[c shr 4]).append("0123456789ABCDEF"[c and 15])
            }
        }
        return out.toString()
    }

    /** The query string in S3's canonical form: names sorted, names and values encoded. */
    fun canonicalQuery(params: List<Pair<String, String>>): String =
        params.map { (k, v) -> encode(k) to encode(v) }.sortedWith(compareBy({ it.first }, { it.second })).joinToString("&") { "${it.first}=${it.second}" }

    fun sha256Hex(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).hex()

    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
    private fun hmac(key: ByteArray, text: String): ByteArray =
        Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }.doFinal(text.toByteArray(Charsets.UTF_8))

    /** The x-amz-date value for [now]. */
    fun stamp(now: Instant): String = STAMP.format(now)

    /**
     * The Authorization header for a request. [encodedPath] and [query] must be exactly what is sent;
     * [headers] are the ones to sign (names in any case), and must include host, x-amz-date and
     * x-amz-content-sha256.
     */
    fun authorization(
        method: String,
        encodedPath: String,
        query: String,
        headers: Map<String, String>,
        payloadHash: String,
        accessKey: String,
        secretKey: String,
        region: String,
        amzDate: String,
        service: String = "s3",
    ): String {
        val signed = headers.entries.map { it.key.lowercase() to it.value.trim().replace(Regex("\\s+"), " ") }.sortedBy { it.first }
        val day = amzDate.substring(0, 8)
        val scope = "$day/$region/$service/aws4_request"
        val signature = signature(method, encodedPath, query, signed, payloadHash, secretKey, region, amzDate, service)
        return "AWS4-HMAC-SHA256 Credential=$accessKey/$scope, SignedHeaders=${signed.joinToString(";") { it.first }}, Signature=$signature"
    }

    /** The hex signature of a request, as [authorization] and [presign] both need. */
    private fun signature(
        method: String, encodedPath: String, query: String, signed: List<Pair<String, String>>, payloadHash: String,
        secretKey: String, region: String, amzDate: String, service: String,
    ): String {
        val canonical = listOf(
            method,
            encodedPath.ifEmpty { "/" },
            query,
            signed.joinToString("") { "${it.first}:${it.second}\n" },
            signed.joinToString(";") { it.first },
            payloadHash,
        ).joinToString("\n")
        val day = amzDate.substring(0, 8)
        val toSign = "AWS4-HMAC-SHA256\n$amzDate\n$day/$region/$service/aws4_request\n${sha256Hex(canonical.toByteArray(Charsets.UTF_8))}"
        var key = hmac("AWS4$secretKey".toByteArray(Charsets.UTF_8), day)
        key = hmac(key, region)
        key = hmac(key, service)
        key = hmac(key, "aws4_request")
        return hmac(key, toSign).hex()
    }

    /**
     * The query string for a link that opens [encodedPath] on [host] with no keys, for [seconds]
     * (at most 7 days): the signature travels in the link itself.
     */
    fun presign(
        encodedPath: String, host: String, accessKey: String, secretKey: String, region: String, amzDate: String, seconds: Long,
        service: String = "s3",
    ): String {
        val day = amzDate.substring(0, 8)
        val params = listOf(
            "X-Amz-Algorithm" to "AWS4-HMAC-SHA256",
            "X-Amz-Credential" to "$accessKey/$day/$region/$service/aws4_request",
            "X-Amz-Date" to amzDate,
            "X-Amz-Expires" to seconds.toString(),
            "X-Amz-SignedHeaders" to "host",
        )
        val query = canonicalQuery(params)
        val sig = signature("GET", encodedPath, query, listOf("host" to host), "UNSIGNED-PAYLOAD", secretKey, region, amzDate, service)
        return "$query&X-Amz-Signature=$sig"
    }
}

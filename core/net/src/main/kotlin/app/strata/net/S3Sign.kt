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
        val canonical = listOf(
            method,
            encodedPath.ifEmpty { "/" },
            query,
            signed.joinToString("") { "${it.first}:${it.second}\n" },
            signed.joinToString(";") { it.first },
            payloadHash,
        ).joinToString("\n")
        val day = amzDate.substring(0, 8)
        val scope = "$day/$region/$service/aws4_request"
        val toSign = "AWS4-HMAC-SHA256\n$amzDate\n$scope\n${sha256Hex(canonical.toByteArray(Charsets.UTF_8))}"
        var key = hmac("AWS4$secretKey".toByteArray(Charsets.UTF_8), day)
        key = hmac(key, region)
        key = hmac(key, service)
        key = hmac(key, "aws4_request")
        val signature = hmac(key, toSign).hex()
        return "AWS4-HMAC-SHA256 Credential=$accessKey/$scope, SignedHeaders=${signed.joinToString(";") { it.first }}, Signature=$signature"
    }
}

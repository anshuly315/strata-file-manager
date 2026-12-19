package app.strata.net

import org.junit.Assert.assertEquals
import org.junit.Test

class S3SignTest {
    /** AWS's own worked example: "GET Object" with a Range header (S3 API reference, sig-v4-header-based-auth). */
    @Test fun matchesAwsExample() {
        val auth = S3Sign.authorization(
            method = "GET",
            encodedPath = "/test.txt",
            query = "",
            headers = mapOf(
                "Host" to "examplebucket.s3.amazonaws.com",
                "Range" to "bytes=0-9",
                "x-amz-content-sha256" to S3Sign.EMPTY_SHA256,
                "x-amz-date" to "20130524T000000Z",
            ),
            payloadHash = S3Sign.EMPTY_SHA256,
            accessKey = "AKIAIOSFODNN7EXAMPLE",
            secretKey = "wJalrXUtnFEMI/K7MDENG/bPxRfiCYEXAMPLEKEY",
            region = "us-east-1",
            amzDate = "20130524T000000Z",
        )
        assertEquals(
            "AWS4-HMAC-SHA256 Credential=AKIAIOSFODNN7EXAMPLE/20130524/us-east-1/s3/aws4_request, " +
                "SignedHeaders=host;range;x-amz-content-sha256;x-amz-date, " +
                "Signature=f0e8bdb87c964420e857bd35b5d6ed310bd44f0170aba48dd91039c6036bdb41",
            auth,
        )
    }

    @Test fun encodesLikeS3() {
        assertEquals("a%20b%2Bc", S3Sign.encode("a b+c"))
        assertEquals("photos/2024/%C3%A9t%C3%A9.jpg", S3Sign.encode("photos/2024/été.jpg", keepSlash = true))
        assertEquals("delimiter=%2F&list-type=2&prefix=a%20b%2F", S3Sign.canonicalQuery(listOf("prefix" to "a b/", "list-type" to "2", "delimiter" to "/")))
    }
}

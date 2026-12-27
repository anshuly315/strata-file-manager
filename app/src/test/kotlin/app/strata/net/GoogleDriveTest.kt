package app.strata.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleDriveTest {
    @Test
    fun `a fingerprint is written the way Google Cloud wants it`() {
        // SHA-1 of "abc", from FIPS 180-1.
        assertEquals("A9:99:3E:36:47:06:81:6A:BA:3E:25:71:78:50:C2:6C:9C:D0:D8:9D", GoogleDrive.fingerprint("abc".toByteArray()))
    }

    @Test
    fun `the message names this copy's own package and every key it was signed with`() {
        val one = GoogleDrive.unknownToGoogle("dev.anshul.strata", listOf("AA:BB"))
        assertTrue(one, one.endsWith("the package dev.anshul.strata with the SHA-1 AA:BB."))
        val both = GoogleDrive.unknownToGoogle("dev.anshul.strata", listOf("AA:BB", "CC:DD"))
        assertTrue(both, both.endsWith("the SHA-1 AA:BB, and another with CC:DD."))
        assertTrue(GoogleDrive.unknownToGoogle("x", emptyList()).endsWith("the SHA-1 of the key it is signed with."))
    }
}

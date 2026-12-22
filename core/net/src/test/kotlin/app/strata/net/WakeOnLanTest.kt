package app.strata.net

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

class WakeOnLanTest {
    @Test
    fun readsAddressesHoweverTheyAreWritten() {
        for (text in listOf("aa:bb:cc:01:02:03", "AA-BB-CC-01-02-03", "aabb.cc01.0203", " aabbcc010203 ")) {
            assertEquals("AA:BB:CC:01:02:03", WakeOnLan.tidy(text))
        }
        for (text in listOf("", "aa:bb:cc", "aa:bb:cc:01:02:0g", "aa:bb:cc:01:02:03:04")) assertNull(WakeOnLan.parse(text))
    }

    @Test
    fun sendsTheMagicPacket() {
        val here = InetAddress.getByName("127.0.0.1")
        DatagramSocket(0, here).use { listener ->
            listener.soTimeout = 5000
            assertEquals(1, WakeOnLan.send("aa:bb:cc:01:02:03", listOf(listener.localPort), listOf(here)))
            val got = DatagramPacket(ByteArray(200), 200).also(listener::receive)
            assertEquals(102, got.length)
            val card = byteArrayOf(0xAA.toByte(), 0xBB.toByte(), 0xCC.toByte(), 1, 2, 3)
            assertArrayEquals(ByteArray(6) { 0xFF.toByte() }, got.data.copyOfRange(0, 6))
            assertArrayEquals(card, got.data.copyOfRange(6, 12))
            assertArrayEquals(card, got.data.copyOfRange(96, 102))
        }
    }
}

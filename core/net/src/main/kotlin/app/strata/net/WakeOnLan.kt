package app.strata.net

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.NetworkInterface

/**
 * Wakes a sleeping computer on the same network with a "magic packet": six bytes of 255 and then the network
 * card's address sixteen times. Nothing answers it, so there is no way to know whether it worked but to wait.
 */
object WakeOnLan {
    /** The six bytes of a card's address written as aa:bb:cc:dd:ee:ff, with dashes, dots or nothing between; null if it isn't one. */
    fun parse(mac: String): ByteArray? {
        val digits = mac.filter { it !in ":-. " }
        if (digits.length != 12 || digits.any { it.digitToIntOrNull(16) == null }) return null
        return ByteArray(6) { digits.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }

    /** The address in its usual form, AA:BB:CC:DD:EE:FF. */
    fun tidy(mac: String): String? = parse(mac)?.joinToString(":") { "%02X".format(it) }

    fun packet(mac: ByteArray): ByteArray = ByteArray(6) { 0xFF.toByte() } + ByteArray(16 * 6) { mac[it % 6] }

    /** Sends the packet to every network the phone is on, on both usual ports. Returns how many went out. */
    fun send(mac: String, ports: List<Int> = listOf(9, 7), to: List<InetAddress> = broadcasts()): Int {
        val bytes = packet(requireNotNull(parse(mac)) { "That isn't a network card's address" })
        var sent = 0
        DatagramSocket().use { socket ->
            socket.broadcast = true
            for (address in to) for (port in ports) {
                if (runCatching { socket.send(DatagramPacket(bytes, bytes.size, address, port)) }.isSuccess) sent++
            }
        }
        return sent
    }

    private fun broadcasts(): List<InetAddress> {
        val nets = runCatching {
            NetworkInterface.getNetworkInterfaces().asSequence().filter { it.isUp && !it.isLoopback }
                .flatMap { it.interfaceAddresses.asSequence() }.mapNotNull { it.broadcast }.toList()
        }.getOrDefault(emptyList())
        return (nets + InetAddress.getByName("255.255.255.255")).distinct()
    }
}

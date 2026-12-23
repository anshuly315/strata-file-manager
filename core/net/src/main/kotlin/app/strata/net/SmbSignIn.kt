package app.strata.net

import org.bouncycastle.crypto.digests.MD4Digest
import org.bouncycastle.crypto.engines.RC4Engine
import org.bouncycastle.crypto.params.KeyParameter
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * The sign-in Windows uses (NTLM version 2), seen from the server: [challenge] asks, [check] judges the answer.
 * The password itself never travels. One instance serves one attempt.
 */
internal class SmbSignIn(private val user: String, private val password: String, private val computer: String) {
    private val question = ByteArray(8).also { SecureRandom().nextBytes(it) }
    private var kinds: ByteArray? = null

    /** What to send back to a first message, already wrapped the way Windows expects. */
    fun challenge(blob: ByteArray): ByteArray? {
        val at = find(blob) ?: return null
        val first = buffer(blob, at)
        if (first.getInt(8) != 1) return null
        kinds = offered(blob)
        val asked = first.getInt(12)
        val flags = ALWAYS or (asked and (KEY_EXCHANGE or BITS_128 or BITS_56 or VERSION))
        val name = computer.toByteArray(Charsets.UTF_16LE)
        val info = LittleOut().apply {
            fun pair(id: Int, value: ByteArray) { u16(id); u16(value.size); bytes(value) }
            pair(2, name); pair(1, name); pair(4, name); pair(3, name)
            pair(7, LittleOut().u64(SmbShare.fileTime(System.currentTimeMillis())).done())
            pair(0, ByteArray(0))
        }.done()
        val token = LittleOut().apply {
            bytes(MARK); u32(2)
            u16(name.size); u16(name.size); u32(56)
            u32(flags); bytes(question); u64(0)
            u16(info.size); u16(info.size); u32(56 + name.size)
            bytes(byteArrayOf(10, 0, 0, 0, 0, 0, 0, 15))
            bytes(name); bytes(info)
        }.done()
        return der(0xA1, der(0x30, der(0xA0, byteArrayOf(0x0A, 1, 1)) + der(0xA1, der(0x06, NTLM)) + der(0xA2, der(0x04, token))))
    }

    /** The key both sides now share, or null when the user name or password is wrong. */
    fun check(blob: ByteArray): ByteArray? {
        val at = find(blob) ?: return null
        val b = buffer(blob, at)
        if (b.getInt(8) != 3) return null
        fun field(where: Int): ByteArray {
            val size = b.getShort(where).toInt() and 0xFFFF
            val from = b.getInt(where + 4)
            require(from >= 0 && from.toLong() + size <= b.limit()) { "Bad message" }
            return ByteArray(size).also { b.position(from); b.get(it) }
        }
        val answer = field(20)
        val domain = String(field(28), Charsets.UTF_16LE)
        val name = String(field(36), Charsets.UTF_16LE)
        val wrapped = field(52)
        val flags = b.getInt(60)
        // The older, breakable version of the answer is exactly 24 bytes and is not accepted.
        if (answer.size < 48) return null
        val secret = MD4Digest().let { d ->
            val p = password.toByteArray(Charsets.UTF_16LE)
            d.update(p, 0, p.size)
            ByteArray(16).also { d.doFinal(it, 0) }
        }
        val key = hmac("HmacMD5", secret, (name.uppercase(Locale.ROOT) + domain).toByteArray(Charsets.UTF_16LE))
        val proof = answer.copyOf(16)
        val right = hmac("HmacMD5", key, question + answer.copyOfRange(16, answer.size))
        // Both are always looked at, so timing doesn't tell which one was wrong.
        val sameUser = MessageDigest.isEqual(name.lowercase(Locale.ROOT).toByteArray(), user.lowercase(Locale.ROOT).toByteArray())
        if (!(MessageDigest.isEqual(proof, right) and sameUser)) return null
        val base = hmac("HmacMD5", key, proof)
        if (flags and KEY_EXCHANGE == 0) return base
        return if (wrapped.size == 16) rc4(base, wrapped) else null
    }

    /** The closing word of a sign-in that worked, sealed with [key] so the other side knows nobody tampered with the start. */
    fun welcome(key: ByteArray, blob: ByteArray): ByteArray {
        val at = find(blob) ?: 0
        val flags = buffer(blob, at).getInt(60)
        val done = der(0xA0, byteArrayOf(0x0A, 1, 0))
        val list = kinds ?: return der(0xA1, der(0x30, done))
        fun derive(what: String) = MessageDigest.getInstance("MD5").digest(key + "session key to server-to-client $what key magic constant\u0000".toByteArray(Charsets.US_ASCII))
        var sum = hmac("HmacMD5", derive("signing"), ByteArray(4) + list).copyOf(8)
        if (flags and KEY_EXCHANGE != 0) sum = rc4(derive("sealing"), sum)
        val seal = byteArrayOf(1, 0, 0, 0) + sum + ByteArray(4)
        return der(0xA1, der(0x30, done + der(0xA3, der(0x04, seal))))
    }

    /** The list of sign-in kinds from the first message, byte for byte, which the closing seal covers. */
    private fun offered(blob: ByteArray): ByteArray? = runCatching {
        // [APPLICATION 0] { OID, [0] { SEQUENCE { [0] { SEQUENCE OF OID } ... } } }
        var at = 0
        fun enter(tag: Int): Int {
            require(blob[at].toInt() and 0xFF == tag)
            at++
            var size = blob[at++].toInt() and 0xFF
            if (size > 0x7F) { val n = size and 0x7F; require(n <= 3); size = 0; repeat(n) { size = size shl 8 or (blob[at++].toInt() and 0xFF) } }
            return size
        }
        enter(0x60)
        val oid = enter(0x06); at += oid
        enter(0xA0); enter(0x30); enter(0xA0)
        val from = at
        val size = enter(0x30)
        blob.copyOfRange(from, at + size)
    }.getOrNull()

    private fun find(blob: ByteArray): Int? = (0..blob.size - 16).firstOrNull { i -> MARK.indices.all { blob[i + it] == MARK[it] } }

    private fun buffer(blob: ByteArray, at: Int): ByteBuffer = ByteBuffer.wrap(blob, at, blob.size - at).slice().order(ByteOrder.LITTLE_ENDIAN)

    companion object {
        private val MARK = "NTLMSSP\u0000".toByteArray(Charsets.US_ASCII)
        private val NTLM = byteArrayOf(0x2B, 6, 1, 4, 1, 0x82.toByte(), 0x37, 2, 2, 0x0A)
        private val SPNEGO = byteArrayOf(0x2B, 6, 1, 5, 5, 2)
        private const val KEY_EXCHANGE = 0x40000000
        private const val BITS_128 = 0x20000000
        private const val BITS_56 = 1 shl 31
        private const val VERSION = 0x02000000

        /** Unicode, signing, NTLM with extended security, this is a server, and target details follow. */
        private const val ALWAYS = 0x1 or 0x4 or 0x10 or 0x200 or 0x8000 or 0x20000 or 0x80000 or 0x800000

        /** Tells a newcomer that this server signs people in with NTLM. */
        val HINT: ByteArray = der(0x60, der(0x06, SPNEGO) + der(0xA0, der(0x30, der(0xA0, der(0x30, der(0x06, NTLM))))))

        fun der(tag: Int, inside: ByteArray): ByteArray {
            val size = when {
                inside.size < 0x80 -> byteArrayOf(inside.size.toByte())
                inside.size < 0x100 -> byteArrayOf(0x81.toByte(), inside.size.toByte())
                else -> byteArrayOf(0x82.toByte(), (inside.size shr 8).toByte(), inside.size.toByte())
            }
            return byteArrayOf(tag.toByte()) + size + inside
        }

        fun hmac(kind: String, key: ByteArray, data: ByteArray): ByteArray = Mac.getInstance(kind).apply { init(SecretKeySpec(key, kind)) }.doFinal(data)

        private fun rc4(key: ByteArray, data: ByteArray): ByteArray =
            ByteArray(data.size).also { RC4Engine().apply { init(true, KeyParameter(key)) }.processBytes(data, 0, data.size, it, 0) }
    }
}

/** Puts numbers and text together the way SMB writes them: smallest byte first. */
internal class LittleOut(start: Int = 256) {
    private var data = ByteArray(start)
    var size = 0
        private set

    private fun room(n: Int) { if (size + n > data.size) data = data.copyOf(maxOf(data.size * 2, size + n)) }
    fun u8(v: Int) = apply { room(1); data[size++] = v.toByte() }
    fun u16(v: Int) = apply { u8(v); u8(v shr 8) }
    fun u32(v: Int) = apply { u16(v); u16(v shr 16) }
    fun u64(v: Long) = apply { u32(v.toInt()); u32((v shr 32).toInt()) }
    fun bytes(b: ByteArray) = apply { room(b.size); b.copyInto(data, size); size += b.size }
    fun zeros(n: Int) = apply { room(n); size += n }
    fun pad(to: Int) = apply { while (size % to != 0) u8(0) }
    fun put32(at: Int, v: Int) { for (i in 0..3) data[at + i] = (v shr (8 * i)).toByte() }
    fun done(): ByteArray = data.copyOf(size)
}

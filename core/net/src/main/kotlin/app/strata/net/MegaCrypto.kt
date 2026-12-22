package app.strata.net

import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.atomic.AtomicReference
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * The sums behind MEGA, where everything is encrypted before it leaves the phone. Written after the behaviour of
 * go-mega (github.com/t3rm1n4l/go-mega, MIT licence, (c) Sarath Lakshman), the client rclone uses.
 */
internal object MegaCrypto {
    private val ZERO = ByteArray(16)

    fun b64(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    fun unb64(text: String): ByteArray = Base64.getUrlDecoder().decode(text.replace('+', '-').replace('/', '_').trimEnd('='))

    fun ecb(key: ByteArray, encrypt: Boolean): Cipher =
        Cipher.getInstance("AES/ECB/NoPadding").apply { init(if (encrypt) Cipher.ENCRYPT_MODE else Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES")) }

    fun cbc(key: ByteArray, encrypt: Boolean, iv: ByteArray = ZERO): Cipher =
        Cipher.getInstance("AES/CBC/NoPadding").apply { init(if (encrypt) Cipher.ENCRYPT_MODE else Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv)) }

    fun pad(bytes: ByteArray, to: Int): ByteArray = if (bytes.size % to == 0) bytes else bytes.copyOf(bytes.size + to - bytes.size % to)

    fun xor(a: ByteArray, b: ByteArray): ByteArray = ByteArray(a.size) { (a[it].toInt() xor b[it].toInt()).toByte() }

    // ---- Signing in ----

    /** The key older accounts (version 1) make from a password. */
    fun oldPasswordKey(password: String): ByteArray {
        val p = pad(password.toByteArray(), 4)
        val ciphers = (p.indices step 16).map { ecb(p.copyOfRange(it, minOf(p.size, it + 16)).copyOf(16), true) }
        var key = BigInteger("93C467E37DB0C7A4D1BE3F810152CB56", 16).toByteArray().takeLast(16).toByteArray()
        repeat(65536) { for (c in ciphers) key = c.doFinal(key) }
        return key
    }

    fun oldUserHash(email: String, key: ByteArray): String {
        val bytes = pad(email.toByteArray(), 4)
        var h = ByteArray(16)
        for (i in bytes.indices) h[i % 16] = (h[i % 16].toInt() xor bytes[i].toInt()).toByte()
        val c = ecb(key, true)
        repeat(16384) { h = c.doFinal(h) }
        return b64(h.copyOfRange(0, 4) + h.copyOfRange(8, 12))
    }

    /** Newer accounts (version 2): 32 bytes, the first half opens the master key, the second proves the password. */
    fun newPasswordKey(password: String, salt: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA512").apply { init(SecretKeySpec(password.toByteArray(), "HmacSHA512")) }
        var u = mac.doFinal(salt + byteArrayOf(0, 0, 0, 1))
        val out = u.copyOf()
        repeat(99_999) {
            u = mac.doFinal(u)
            for (i in 0 until 32) out[i] = (out[i].toInt() xor u[i].toInt()).toByte()
        }
        return out.copyOf(32)
    }

    /** The session the server hands over locked with the account's own RSA key. */
    fun session(privateKey: String, locked: String, masterKey: ByteArray): String {
        val key = unb64(privateKey).let { ecb(masterKey, false).doFinal(it, 0, it.size - it.size % 16) }
        var at = 0
        fun next(b: ByteArray): BigInteger {
            val len = (((b[at].toInt() and 255) shl 8) + (b[at + 1].toInt() and 255) + 7) shr 3
            return BigInteger(1, b.copyOfRange(at + 2, at + 2 + len)).also { at += 2 + len }
        }
        val p = next(key); val q = next(key); val d = next(key)
        at = 0
        val m = next(unb64(locked))
        val open = m.modPow(d, p.multiply(q)).toByteArray().let { if (it[0] == 0.toByte()) it.copyOfRange(1, it.size) else it }
        return b64(open.copyOf(43))
    }

    // ---- Names and other details ----

    /** The details kept with a file or folder, as JSON text; null when [key] doesn't open them. */
    fun openDetails(key: ByteArray, data: String): String? = runCatching {
        val bytes = unb64(data)
        val text = String(cbc(key, false).doFinal(bytes, 0, bytes.size - bytes.size % 16), Charsets.UTF_8)
        if (!text.startsWith("MEGA{")) null else text.substring(4).trimEnd('\u0000')
    }.getOrNull()

    fun sealDetails(key: ByteArray, json: String): String = b64(cbc(key, true).doFinal(pad("MEGA$json".toByteArray(), 16)))

    // ---- Contents ----

    /** Where each checked piece of a file ends: 128 KB, 256 KB … 1 MB, then 1 MB each. */
    fun pieceSize(index: Int): Int = if (index < 8) (index + 1) * 131072 else 1048576

    /** Locks or opens a file's contents (the same sum both ways) from [offset], which must be a multiple of 16. */
    fun stream(key: ByteArray, nonce: ByteArray, offset: Long): Cipher {
        val iv = java.nio.ByteBuffer.allocate(16).put(nonce).putLong(offset / 16).array()
        return Cipher.getInstance("AES/CTR/NoPadding").apply { init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv)) }
    }

    /** Adds up a file's checksum as its plain contents go by, in order. */
    class Check(private val key: ByteArray, private val nonce: ByteArray) {
        private var total = ByteArray(16)
        private val totals = ecb(key, true)
        private var piece = 0
        private var left = pieceSize(0)
        private var cipher: Cipher? = null
        private var last = ByteArray(16)
        private val odd = ByteArrayOutputStream(16)

        fun add(bytes: ByteArray, off: Int, len: Int) {
            var at = off
            var todo = len
            while (todo > 0) {
                val n = minOf(todo, left)
                take(bytes, at, n)
                at += n; todo -= n; left -= n
                if (left == 0) closePiece()
            }
        }

        private fun take(b: ByteArray, off: Int, len: Int) {
            val c = cipher ?: cbc(key, true, nonce + nonce).also { cipher = it }
            // The cipher keeps back an incomplete block itself; its last full block is the running sum.
            c.update(b, off, len)?.let { if (it.size >= 16) last = it.copyOfRange(it.size - 16, it.size) }
            val tail = (odd.size() + len) % 16
            odd.reset()
            odd.write(ByteArray(tail))
        }

        private fun closePiece() {
            val c = cipher ?: return
            c.doFinal(ByteArray((16 - odd.size()) % 16))?.let { if (it.size >= 16) last = it.copyOfRange(it.size - 16, it.size) }
            total = totals.doFinal(xor(total, last))
            cipher = null
            odd.reset()
            left = pieceSize(++piece)
        }

        /** The eight bytes kept in the file's key to check it by. */
        fun finish(): ByteArray {
            closePiece()
            if (piece == 0) total = totals.doFinal(total) // an empty file counts as one empty piece
            return xor(total.copyOfRange(0, 4), total.copyOfRange(4, 8)) + xor(total.copyOfRange(8, 12), total.copyOfRange(12, 16))
        }
    }

    // ---- The puzzle ----

    /** MEGA may ask the caller to solve a puzzle before answering, to slow down robots. Null when [header] isn't one. */
    fun solve(header: String, giveUpMs: Long = 120_000): String? {
        val parts = header.split(':')
        if (parts.size != 4 || parts[0] != "1") return null
        val easiness = parts[1].toIntOrNull()?.takeIf { it in 0..255 } ?: return null
        val token = parts[3]
        val slot = runCatching { unb64(token) }.getOrNull()?.copyOf(48) ?: return null
        val limit = ((((easiness and 63) shl 1) + 1).toLong() shl ((easiness shr 6) * 7 + 3))
        // 262144 copies of the token follow a four-byte number that is varied until the sum is small enough.
        val block = ByteArray(48 * 1024) { slot[it % 48] }
        val answer = AtomicReference<ByteArray?>()
        val until = System.currentTimeMillis() + giveUpMs
        val workers = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4)
        (0 until workers).map { w ->
            Thread {
                val sha = MessageDigest.getInstance("SHA-256")
                var n = w
                while (answer.get() == null && System.currentTimeMillis() < until) {
                    val prefix = java.nio.ByteBuffer.allocate(4).putInt(n).array()
                    sha.update(prefix)
                    repeat(256) { sha.update(block) }
                    val sum = java.nio.ByteBuffer.wrap(sha.digest()).int.toLong() and 0xFFFFFFFFL
                    if (sum <= limit) answer.compareAndSet(null, prefix)
                    n += workers
                }
            }.apply { isDaemon = true; start() }
        }.forEach { it.join() }
        return answer.get()?.let { "1:$token:${b64(it)}" }
    }
}

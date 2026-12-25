package app.strata.net

import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.engines.AESEngine
import org.bouncycastle.crypto.engines.ChaCha7539Engine
import org.bouncycastle.crypto.generators.HKDFBytesGenerator
import org.bouncycastle.crypto.generators.SCrypt
import org.bouncycastle.crypto.macs.CMac
import org.bouncycastle.crypto.macs.Poly1305
import org.bouncycastle.crypto.modes.GCMBlockCipher
import org.bouncycastle.crypto.params.AEADParameters
import org.bouncycastle.crypto.params.HKDFParameters
import org.bouncycastle.crypto.params.KeyParameter
import org.bouncycastle.crypto.params.ParametersWithIV
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/** What was read isn't what was written: damaged, or changed by somebody without the password. */
internal class Damaged(message: String = "This file is damaged or was changed: it can't be unlocked") : IOException(message)

private val random = SecureRandom()
internal fun randomBytes(n: Int) = ByteArray(n).also(random::nextBytes)
internal fun Long.bigEndian(): ByteArray = ByteBuffer.allocate(8).putLong(this).array()

internal fun scrypt(password: ByteArray, salt: ByteArray, n: Long, r: Int, p: Int, length: Int): ByteArray {
    // The numbers come from a file; ones far beyond any real folder's would only eat the phone's memory.
    if (n < 2 || n and (n - 1) != 0L || r !in 1..64 || p !in 1..16 || 128 * n * r > 300L * 1024 * 1024) throw IOException("This folder's password settings are too heavy for a phone")
    return SCrypt.generate(password, salt, n.toInt(), r, p, length)
}

internal fun hkdf(key: ByteArray, info: String, length: Int): ByteArray =
    ByteArray(length).also { HKDFBytesGenerator(SHA256Digest()).run { init(HKDFParameters(key, null, info.toByteArray())); generateBytes(it, 0, length) } }

/** Locks and unlocks one block of a file. [seal] puts its tag where the format wants it. */
internal interface BlockLock {
    val nonceSize: Int
    fun seal(nonce: ByteArray, data: ByteArray, about: ByteArray): ByteArray
    fun open(nonce: ByteArray, sealed: ByteArray, about: ByteArray): ByteArray
}

/** AES-GCM with a nonce of any length; Android's own only takes 12 bytes. */
internal class LongNonceGcm(private val key: ByteArray, override val nonceSize: Int = 16) : BlockLock {
    override fun seal(nonce: ByteArray, data: ByteArray, about: ByteArray) = run(true, nonce, data, about)
    override fun open(nonce: ByteArray, sealed: ByteArray, about: ByteArray) = run(false, nonce, sealed, about)
    private fun run(lock: Boolean, nonce: ByteArray, data: ByteArray, about: ByteArray): ByteArray {
        val gcm = GCMBlockCipher.newInstance(AESEngine.newInstance())
        gcm.init(lock, AEADParameters(KeyParameter(key), 128, nonce, about))
        if (!lock && data.size < 16) throw Damaged()
        val out = ByteArray(gcm.getOutputSize(data.size))
        val n = gcm.processBytes(data, 0, data.size, out, 0)
        try { gcm.doFinal(out, n) } catch (_: org.bouncycastle.crypto.InvalidCipherTextException) { throw Damaged() }
        return out
    }
}

/** AES-SIV (RFC 5297). */
internal class AesSiv(private val macKey: ByteArray, private val ctrKey: ByteArray) {
    fun seal(data: ByteArray, vararg about: ByteArray): ByteArray = s2v(data, about).let { it + ctr(it, data, 0) }

    fun open(sealed: ByteArray, vararg about: ByteArray): ByteArray {
        if (sealed.size < 16) throw Damaged()
        val iv = sealed.copyOf(16)
        val data = ctr(iv, sealed, 16)
        if (!MessageDigest.isEqual(iv, s2v(data, about))) throw Damaged()
        return data
    }

    private fun ctr(iv: ByteArray, data: ByteArray, from: Int): ByteArray {
        val start = iv.copyOf().also { it[8] = (it[8].toInt() and 0x7f).toByte(); it[12] = (it[12].toInt() and 0x7f).toByte() }
        if (data.size == from) return ByteArray(0)
        return Cipher.getInstance("AES/CTR/NoPadding").run { init(Cipher.ENCRYPT_MODE, SecretKeySpec(ctrKey, "AES"), IvParameterSpec(start)); doFinal(data, from, data.size - from) }
    }

    private fun s2v(data: ByteArray, about: Array<out ByteArray>): ByteArray {
        val mac = CMac(AESEngine.newInstance()).apply { init(KeyParameter(macKey)) }
        fun cmac(b: ByteArray) = ByteArray(16).also { mac.update(b, 0, b.size); mac.doFinal(it, 0) }
        var d = cmac(ByteArray(16))
        for (a in about) { d = double(d); xor(d, cmac(a)) }
        val last = if (data.size >= 16) data.copyOf().also { t -> for (i in 0 until 16) t[t.size - 16 + i] = (t[t.size - 16 + i].toInt() xor d[i].toInt()).toByte() }
        else double(d).also { t -> xor(t, data.copyOf(16).also { p -> p[data.size] = 0x80.toByte() }) }
        return cmac(last)
    }

    private fun xor(into: ByteArray, b: ByteArray) { for (i in into.indices) into[i] = (into[i].toInt() xor b[i].toInt()).toByte() }
    private fun double(b: ByteArray): ByteArray {
        val out = ByteArray(16)
        for (i in 0 until 16) out[i] = ((b[i].toInt() shl 1) or (if (i < 15) (b[i + 1].toInt() and 0x80) ushr 7 else 0)).toByte()
        if (b[0] < 0) out[15] = (out[15].toInt() xor 0x87).toByte()
        return out
    }
}

/** AES-SIV as gocryptfs uses it for files: the first half of the key signs, the nonce is the last thing signed along. */
internal class SivBlocks(key64: ByteArray) : BlockLock {
    private val siv = AesSiv(key64.copyOf(32), key64.copyOfRange(32, 64))
    override val nonceSize = 16
    override fun seal(nonce: ByteArray, data: ByteArray, about: ByteArray) = siv.seal(data, about, nonce)
    override fun open(nonce: ByteArray, sealed: ByteArray, about: ByteArray) = siv.open(sealed, about, nonce)
}

/** XChaCha20-Poly1305. */
internal class XChaCha(private val key: ByteArray) : BlockLock {
    override val nonceSize = 24

    override fun seal(nonce: ByteArray, data: ByteArray, about: ByteArray): ByteArray {
        val engine = engine(nonce)
        val macKey = ByteArray(64).also { engine.processBytes(it, 0, 64, it, 0) }
        val out = ByteArray(data.size + 16)
        engine.processBytes(data, 0, data.size, out, 0)
        tag(macKey, about, out, data.size).copyInto(out, data.size)
        return out
    }

    override fun open(nonce: ByteArray, sealed: ByteArray, about: ByteArray): ByteArray {
        if (sealed.size < 16) throw Damaged()
        val engine = engine(nonce)
        val macKey = ByteArray(64).also { engine.processBytes(it, 0, 64, it, 0) }
        val n = sealed.size - 16
        if (!MessageDigest.isEqual(tag(macKey, about, sealed, n), sealed.copyOfRange(n, sealed.size))) throw Damaged()
        return ByteArray(n).also { engine.processBytes(sealed, 0, n, it, 0) }
    }

    private fun engine(nonce: ByteArray) = ChaCha7539Engine().apply { init(true, ParametersWithIV(KeyParameter(hChaCha(nonce)), ByteArray(4) + nonce.copyOfRange(16, 24))) }

    private fun tag(macKey: ByteArray, about: ByteArray, data: ByteArray, n: Int): ByteArray {
        val mac = Poly1305().apply { init(KeyParameter(macKey.copyOf(32))) }
        mac.update(about, 0, about.size); mac.update(ByteArray((16 - about.size % 16) % 16), 0, (16 - about.size % 16) % 16)
        mac.update(data, 0, n); mac.update(ByteArray((16 - n % 16) % 16), 0, (16 - n % 16) % 16)
        mac.update(ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN).putLong(about.size.toLong()).putLong(n.toLong()).array(), 0, 16)
        return ByteArray(16).also { mac.doFinal(it, 0) }
    }

    private fun hChaCha(nonce: ByteArray): ByteArray {
        val s = IntArray(16)
        s[0] = 0x61707865; s[1] = 0x3320646e; s[2] = 0x79622d32; s[3] = 0x6b206574
        val k = ByteBuffer.wrap(key).order(ByteOrder.LITTLE_ENDIAN); for (i in 0 until 8) s[4 + i] = k.getInt()
        val v = ByteBuffer.wrap(nonce).order(ByteOrder.LITTLE_ENDIAN); for (i in 0 until 4) s[12 + i] = v.getInt()
        fun quarter(a: Int, b: Int, c: Int, d: Int) {
            s[a] += s[b]; s[d] = (s[d] xor s[a]).rotateLeft(16); s[c] += s[d]; s[b] = (s[b] xor s[c]).rotateLeft(12)
            s[a] += s[b]; s[d] = (s[d] xor s[a]).rotateLeft(8); s[c] += s[d]; s[b] = (s[b] xor s[c]).rotateLeft(7)
        }
        repeat(10) {
            quarter(0, 4, 8, 12); quarter(1, 5, 9, 13); quarter(2, 6, 10, 14); quarter(3, 7, 11, 15)
            quarter(0, 5, 10, 15); quarter(1, 6, 11, 12); quarter(2, 7, 8, 13); quarter(3, 4, 9, 14)
        }
        val out = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN)
        for (i in intArrayOf(0, 1, 2, 3, 12, 13, 14, 15)) out.putInt(s[i])
        return out.array()
    }
}

/** EME: AES over a whole name at once, so that changing one letter changes all of it (gocryptfs's names). */
internal class Eme(key: ByteArray) {
    private val lock = AESEngine.newInstance().apply { init(true, KeyParameter(key)) }
    private val unlock = AESEngine.newInstance().apply { init(false, KeyParameter(key)) }

    @Synchronized
    fun run(encrypt: Boolean, tweak: ByteArray, data: ByteArray): ByteArray {
        val aes = if (encrypt) lock else unlock
        val m = data.size / 16
        require(data.size % 16 == 0 && m in 1..128)
        var l = ByteArray(16).also { lock.processBlock(it, 0, it, 0) }
        val ls = Array(m) { l = twice(l); l }
        val c = data.copyOf()
        fun xor(at: Int, b: ByteArray, from: Int = 0) { for (i in 0 until 16) c[at + i] = (c[at + i].toInt() xor b[from + i].toInt()).toByte() }
        val mp = tweak.copyOf()
        for (j in 0 until m) {
            xor(j * 16, ls[j]); aes.processBlock(c, j * 16, c, j * 16)
            for (i in 0 until 16) mp[i] = (mp[i].toInt() xor c[j * 16 + i].toInt()).toByte()
        }
        val mc = ByteArray(16).also { aes.processBlock(mp, 0, it, 0) }
        var mask = ByteArray(16) { (mp[it].toInt() xor mc[it].toInt()).toByte() }
        val first = ByteArray(16) { (mc[it].toInt() xor tweak[it].toInt()).toByte() }
        for (j in 1 until m) {
            mask = twice(mask); xor(j * 16, mask)
            for (i in 0 until 16) first[i] = (first[i].toInt() xor c[j * 16 + i].toInt()).toByte()
        }
        first.copyInto(c)
        for (j in 0 until m) { aes.processBlock(c, j * 16, c, j * 16); xor(j * 16, ls[j]) }
        return c
    }

    /** Doubling with the lowest byte first, the other way round from [AesSiv]'s. */
    private fun twice(b: ByteArray): ByteArray {
        val out = ByteArray(16)
        for (i in 0 until 16) out[i] = ((b[i].toInt() shl 1) or (if (i > 0) (b[i - 1].toInt() and 0x80) ushr 7 else 0)).toByte()
        if (b[15] < 0) out[0] = (out[0].toInt() xor 135).toByte()
        return out
    }
}

/** Reads [source] in blocks of [size] as they are stored, each unlocked by [open], which is told the block's number. */
internal class BlockInput(private val source: InputStream, private val size: Int, private val open: (ByteArray, Long) -> ByteArray) : InputStream() {
    private var ready = ByteArray(0)
    private var at = 0
    private var number = 0L
    private var over = false

    private fun more(): Boolean {
        while (at == ready.size) {
            if (over) return false
            val block = ByteArray(size)
            var n = 0
            while (n < size) { val got = source.read(block, n, size - n); if (got < 0) break; n += got }
            if (n < size) over = true
            if (n == 0) return false
            ready = open(if (n == size) block else block.copyOf(n), number++)
            at = 0
        }
        return true
    }

    override fun read(): Int = if (more()) ready[at++].toInt() and 0xff else -1
    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        if (!more()) return -1
        val n = minOf(len, ready.size - at)
        System.arraycopy(ready, at, b, off, n)
        at += n
        return n
    }
    override fun available(): Int = ready.size - at
    override fun close() = source.close()
}

/** Gathers what is written into blocks of [size] and stores each as [seal] locks it, after [header]. */
internal class BlockOutput(
    private val target: OutputStream, private val size: Int, private val header: ByteArray, private val headerIfEmpty: Boolean, private val seal: (ByteArray, Long) -> ByteArray,
) : OutputStream(), app.strata.vfs.Abandonable {
    private val block = ByteArray(size)
    private var used = 0
    private var number = 0L
    private var begun = false
    private var closed = false

    private fun begin() { if (!begun) { begun = true; target.write(header) } }
    private fun send() { begin(); target.write(seal(if (used == size) block else block.copyOf(used), number++)); used = 0 }

    override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
    override fun write(b: ByteArray, off: Int, len: Int) {
        var from = off
        var left = len
        while (left > 0) {
            val n = minOf(left, size - used)
            System.arraycopy(b, from, block, used, n)
            used += n; from += n; left -= n
            if (used == size) send()
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        target.use { if (used > 0) send() else if (headerIfEmpty) begin(); it.flush() }
    }

    override fun abandon() {
        if (closed) return
        closed = true
        (target as? app.strata.vfs.Abandonable)?.abandon() ?: runCatching { target.close() }
    }
}

package app.strata.net

import org.bouncycastle.crypto.agreement.X25519Agreement
import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.generators.HKDFBytesGenerator
import org.bouncycastle.crypto.macs.HMac
import org.bouncycastle.crypto.modes.ChaCha20Poly1305
import org.bouncycastle.crypto.params.AEADParameters
import org.bouncycastle.crypto.params.HKDFParameters
import org.bouncycastle.crypto.params.KeyParameter
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters
import org.bouncycastle.crypto.params.X25519PublicKeyParameters
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** The file is fine but was not locked for this key. */
class NotForThisKey : IOException("This file wasn't locked for your key")

/**
 * Locks files for chosen people in the open "age" format (age-encryption.org/v1), so whoever gets one can open it with
 * any age program. Each person has a public key, "age1…", which may be known to all, and a secret one.
 */
object Age {
    const val ENDING = "age"
    private const val INTRO = "age-encryption.org/v1"
    private const val INFO = "age-encryption.org/v1/X25519"
    private const val PUBLIC = "age"
    private const val SECRET = "age-secret-key-"
    private const val CHUNK = 64 * 1024
    private const val TAG = 16
    private val random = SecureRandom()

    fun isLocked(name: String): Boolean = name.endsWith(".$ENDING", ignoreCase = true) && name.length > ENDING.length + 1
    fun openedName(name: String): String = if (isLocked(name)) name.dropLast(ENDING.length + 1) else "$name.opened"

    /** A new secret key, "AGE-SECRET-KEY-1…". */
    fun newSecret(): String = Bech32.encode(SECRET, X25519PrivateKeyParameters(random).encoded).uppercase()

    /** The public key that belongs to [secret], or null if that isn't a secret key. */
    fun publicOf(secret: String): String? = secretBytes(secret)?.let { Bech32.encode(PUBLIC, X25519PrivateKeyParameters(it, 0).generatePublicKey().encoded) }

    fun isPublic(text: String): Boolean = publicBytes(text) != null

    private fun publicBytes(text: String): ByteArray? = Bech32.decode(text.trim())?.takeIf { it.first == PUBLIC && it.second.size == 32 }?.second
    private fun secretBytes(text: String): ByteArray? = Bech32.decode(text.trim())?.takeIf { it.first == SECRET && it.second.size == 32 }?.second

    private fun hkdf(secret: ByteArray, salt: ByteArray, info: String): ByteArray = ByteArray(32).also { out ->
        HKDFBytesGenerator(SHA256Digest()).apply { init(HKDFParameters(secret, salt, info.toByteArray())) }.generateBytes(out, 0, 32)
    }

    private fun seal(key: ByteArray, nonce: ByteArray, data: ByteArray, size: Int, lock: Boolean): ByteArray {
        val cipher = ChaCha20Poly1305().apply { init(lock, AEADParameters(KeyParameter(key), TAG * 8, nonce)) }
        val out = ByteArray(cipher.getOutputSize(size))
        val n = cipher.processBytes(data, 0, size, out, 0)
        cipher.doFinal(out, n)
        return out
    }

    /** Null when the two don't make a safe secret, as with a key made up to weaken it. */
    private fun shared(mine: X25519PrivateKeyParameters, theirs: ByteArray): ByteArray? = try {
        ByteArray(32).also { X25519Agreement().apply { init(mine) }.calculateAgreement(X25519PublicKeyParameters(theirs, 0), it, 0) }.takeIf { s -> s.any { it != 0.toByte() } }
    } catch (_: IllegalStateException) { null }

    private fun mac(fileKey: ByteArray, header: ByteArray): ByteArray = HMac(SHA256Digest()).run {
        init(KeyParameter(hkdf(fileKey, ByteArray(0), "header")))
        update(header, 0, header.size)
        ByteArray(32).also { doFinal(it, 0) }
    }

    private fun b64(bytes: ByteArray) = Base64.getEncoder().withoutPadding().encodeToString(bytes)
    private fun unb64(text: String): ByteArray? = if ('=' in text) null else runCatching { Base64.getDecoder().decode(text) }.getOrNull()?.takeIf { b64(it) == text }

    /** Locks [input] so that only the owners of the [people]'s keys can open it. */
    fun encrypt(input: InputStream, output: OutputStream, people: List<String>, isCancelled: () -> Boolean = { false }, onBytes: (Long) -> Unit = {}) {
        require(people.isNotEmpty()) { "Choose somebody first" }
        val fileKey = ByteArray(16).also(random::nextBytes)
        val header = StringBuilder(INTRO).append('\n')
        for (person in people.map { it.trim().lowercase() }.distinct()) {
            val theirs = requireNotNull(publicBytes(person)) { "That isn't an age key" }
            val once = X25519PrivateKeyParameters(random)
            val share = once.generatePublicKey().encoded
            val secret = requireNotNull(shared(once, theirs)) { "That key can't be used" }
            header.append("-> X25519 ").append(b64(share)).append('\n').append(b64(seal(hkdf(secret, share + theirs, INFO), ByteArray(12), fileKey, 16, true))).append('\n')
        }
        header.append("---")
        output.write(header.toString().toByteArray())
        output.write((" " + b64(mac(fileKey, header.toString().toByteArray())) + "\n").toByteArray())
        val nonce = ByteArray(16).also(random::nextBytes)
        output.write(nonce)
        val key = hkdf(fileKey, nonce, "payload")
        var now = ByteArray(CHUNK)
        var next = ByteArray(CHUNK)
        var size = fill(input, now)
        var count = 0L
        var done = 0L
        while (true) {
            if (isCancelled()) throw IOException("Stopped")
            val after = if (size == CHUNK) fill(input, next) else 0
            output.write(seal(key, chunkNonce(count++, after == 0), now, size, true))
            done += size
            onBytes(done)
            if (after == 0) break
            now = next.also { next = now }
            size = after
        }
    }

    /** Opens a file locked for [secret]'s owner. Anything written before an exception must be thrown away. */
    fun decrypt(input: InputStream, output: OutputStream, secret: String, isCancelled: () -> Boolean = { false }, onBytes: (Long) -> Unit = {}) {
        val mine = X25519PrivateKeyParameters(requireNotNull(secretBytes(secret)) { "That isn't a secret key" }, 0)
        val public = mine.generatePublicKey().encoded
        if (line(input) != INTRO) throw IOException("This isn't an age file, or it is damaged")
        val header = StringBuilder(INTRO).append('\n')
        var fileKey: ByteArray? = null
        var kinds = 0
        var at = line(input)
        while (at.startsWith("-> ")) {
            if (++kinds > 1000) throw damaged()
            header.append(at).append('\n')
            val words = at.substring(3).split(' ')
            val body = StringBuilder()
            do {
                at = line(input)
                if (at.length > 64) throw damaged()
                header.append(at).append('\n'); body.append(at)
            } while (at.length == 64)
            if (words[0] == "X25519" && fileKey == null) {
                val share = words.getOrNull(1)?.let(::unb64)?.takeIf { it.size == 32 && words.size == 2 } ?: throw damaged()
                val sealed = unb64(body.toString())?.takeIf { it.size == 16 + TAG } ?: throw damaged()
                fileKey = shared(mine, share)?.let { s -> runCatching { seal(hkdf(s, share + public, INFO), ByteArray(12), sealed, sealed.size, false) }.getOrNull() }
            }
            at = line(input)
        }
        if (!at.startsWith("--- ")) throw damaged()
        header.append("---")
        val found = fileKey ?: throw NotForThisKey()
        if (!MessageDigest.isEqual(unb64(at.substring(4)) ?: throw damaged(), mac(found, header.toString().toByteArray()))) throw damaged()
        val nonce = ByteArray(16)
        if (fill(input, nonce) != 16) throw damaged()
        val key = hkdf(found, nonce, "payload")
        var now = ByteArray(CHUNK + TAG)
        var next = ByteArray(CHUNK + TAG)
        var size = fill(input, now)
        var count = 0L
        var done = 0L
        while (true) {
            if (isCancelled()) throw IOException("Stopped")
            val after = if (size == now.size) fill(input, next) else 0
            // Only an empty file ends in an empty part; a file cut short has no last part and is refused.
            if (size < TAG || size == TAG && count > 0) throw damaged()
            val plain = try { seal(key, chunkNonce(count++, after == 0), now, size, false) } catch (_: org.bouncycastle.crypto.InvalidCipherTextException) { throw damaged() }
            output.write(plain)
            done += plain.size
            onBytes(done)
            if (after == 0) break
            now = next.also { next = now }
            size = after
        }
    }

    private fun damaged() = IOException("This file is damaged or was cut short")

    private fun chunkNonce(count: Long, last: Boolean) = ByteArray(12).also { n ->
        for (i in 0 until 8) n[10 - i] = (count ushr (8 * i)).toByte()
        n[11] = if (last) 1 else 0
    }

    private fun fill(input: InputStream, into: ByteArray): Int {
        var n = 0
        while (n < into.size) { val got = input.read(into, n, into.size - n); if (got < 0) break; n += got }
        return n
    }

    private fun line(input: InputStream): String {
        val out = StringBuilder()
        while (true) {
            val c = input.read()
            if (c == '\n'.code) return out.toString()
            if (c !in 32..126 || out.length > 8192) throw IOException("This isn't an age file, or it is damaged")
            out.append(c.toChar())
        }
    }
}

/** The spelling of age's keys: letters and digits that are hard to mix up, with a check against typing mistakes. */
internal object Bech32 {
    private const val LETTERS = "qpzry9x8gf2tvdw0s3jn54khce6mua7l"

    private fun check(values: List<Int>): Int {
        var c = 1
        for (v in values) {
            val top = c ushr 25
            c = (c and 0x1ffffff shl 5) xor v
            intArrayOf(0x3b6a57b2, 0x26508e6d, 0x1ea119fa, 0x3d4233dd, 0x2a1462b3).forEachIndexed { i, g -> if (top shr i and 1 != 0) c = c xor g }
        }
        return c
    }

    private fun spread(prefix: String) = prefix.map { it.code shr 5 } + 0 + prefix.map { it.code and 31 }

    private fun regroup(data: List<Int>, from: Int, to: Int, pad: Boolean): List<Int>? {
        var held = 0; var bits = 0
        val out = ArrayList<Int>()
        for (v in data) {
            held = (held shl from or v) and 0xFFFF
            bits += from
            while (bits >= to) { bits -= to; out += held shr bits and (1 shl to) - 1 }
        }
        if (pad) { if (bits > 0) out += held shl to - bits and (1 shl to) - 1 } else if (bits >= from || held shl to - bits and (1 shl to) - 1 != 0) return null
        return out
    }

    fun encode(prefix: String, bytes: ByteArray): String {
        val data = regroup(bytes.map { it.toInt() and 0xFF }, 8, 5, true)!!
        val sum = check(spread(prefix) + data + List(6) { 0 }) xor 1
        return prefix + "1" + (data + List(6) { sum shr 5 * (5 - it) and 31 }).map { LETTERS[it] }.joinToString("")
    }

    fun decode(text: String): Pair<String, ByteArray>? {
        if (text != text.lowercase() && text != text.uppercase()) return null
        val low = text.lowercase()
        val split = low.lastIndexOf('1')
        if (split < 1 || low.length - split < 7 || low.length > 200 || low.any { it.code !in 33..126 }) return null
        val data = low.substring(split + 1).map { LETTERS.indexOf(it) }
        if (-1 in data || check(spread(low.substring(0, split)) + data) != 1) return null
        return low.substring(0, split) to (regroup(data.dropLast(6), 5, 8, false) ?: return null).map { it.toByte() }.toByteArray()
    }
}

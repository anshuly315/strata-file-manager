package app.strata.net

import app.strata.vfs.FileSystem
import app.strata.vfs.FileSystemException
import app.strata.vfs.Paths
import org.bouncycastle.crypto.generators.PKCS5S2ParametersGenerator
import org.bouncycastle.crypto.params.KeyParameter
import java.io.InputStream
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/** An EncFS folder (version 6 settings, made by EncFS 1.5 or later), to look through and copy out of. */
internal class EncfsFolder(config: NetConfig, under: FileSystem) : LockedFileSystem(config, under) {
    /** [iv] carries the names passed on the way here, which lock the names inside when names are chained. */
    class At(real: String, val iv: Long) : Dir(real)

    private inner class Volume(
        val cipher: Coder, val names: String, val blockSize: Int, val ownIv: Boolean, val chained: Boolean, val external: Boolean, val mac: Int, val macRandom: Int, val holes: Boolean,
    )

    private val volume by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { unlockVolume() }

    private fun unlockVolume(): Volume {
        val xml = readReal(Paths.join(top, ".encfs6.xml")).decodeToString()
        fun tag(name: String, within: String = xml) = Regex("<$name(?:\\s[^>]*)?>(.*?)</$name>", RegexOption.DOT_MATCHES_ALL).find(within)?.groupValues?.get(1)?.trim()
        fun number(name: String) = tag(name)?.toIntOrNull() ?: throw Damaged("The folder's settings file is damaged")
        val algorithm = when (val a = tag("name", tag("cipherAlg").orEmpty())) { "ssl/aes" -> "AES"; "ssl/blowfish" -> "Blowfish"; else -> throw FileSystemException("This folder uses $a, which Strata doesn't know") }
        val names = tag("name", tag("nameAlg").orEmpty()).orEmpty()
        if (names !in setOf("nameio/block", "nameio/stream", "nameio/null")) throw FileSystemException("This folder uses $names, which Strata doesn't know")
        val rounds = number("kdfIterations")
        if (rounds !in 1..50_000_000) throw FileSystemException("This folder is from an EncFS too old for Strata")
        val keySize = number("keySize") / 8
        val ivSize = if (algorithm == "AES") 16 else 8
        fun bytes(name: String) = Base64.getMimeDecoder().decode(tag(name).orEmpty())
        val derived = PKCS5S2ParametersGenerator().run { init(config.password.toByteArray(), bytes("saltData"), rounds); (generateDerivedMacParameters((keySize + ivSize) * 8) as KeyParameter).key }
        val byPassword = Coder(algorithm, derived.copyOf(keySize), derived.copyOfRange(keySize, keySize + ivSize))
        val stored = bytes("encodedKeyData")
        if (stored.size != 4 + keySize + ivSize) throw Damaged("The folder's settings file is damaged")
        val sum = stored.take(4).fold(0L) { a, b -> (a shl 8) or (b.toLong() and 0xff) }
        val key = byPassword.stream(stored.copyOfRange(4, stored.size), sum)
        if (byPassword.mac32(key, null).first != sum) throw FileSystemException(LockedFolders.WRONG)
        return Volume(
            Coder(algorithm, key.copyOf(keySize), key.copyOfRange(keySize, keySize + ivSize)), names, number("blockSize").also { if (it !in 64..1024 * 1024 || it % 16 != 0) throw Damaged("The folder's settings file is damaged") },
            ownIv = number("uniqueIV") == 1, chained = number("chainedNameIV") == 1, external = number("externalIVChaining") == 1,
            mac = number("blockMACBytes").coerceIn(0, 8), macRandom = number("blockMACRandBytes").coerceIn(0, 64), holes = tag("allowHoles") == "1",
        )
    }

    /** EncFS's own ways of using a cipher; everything runs off a number ("iv") mixed with the key. */
    private class Coder(private val algorithm: String, key: ByteArray, private val start: ByteArray) {
        private val key = SecretKeySpec(key, algorithm)
        private val signer = SecretKeySpec(key, "HmacSHA1")

        private fun hmac(vararg data: ByteArray) = Mac.getInstance("HmacSHA1").run { init(signer); data.forEach(::update); doFinal() }
        private fun little(v: Long) = ByteArray(8) { (v ushr (8 * it)).toByte() }
        private fun run(mode: String, data: ByteArray, seed: Long): ByteArray =
            Cipher.getInstance("$algorithm/$mode/NoPadding").run { init(Cipher.DECRYPT_MODE, key, IvParameterSpec(hmac(start, little(seed)).copyOf(start.size))); doFinal(data) }

        fun block(data: ByteArray, seed: Long) = run("CBC", data, seed)

        fun stream(data: ByteArray, seed: Long): ByteArray {
            fun unshuffle(b: ByteArray) { for (i in b.size - 1 downTo 1) b[i] = (b[i].toInt() xor b[i - 1].toInt()).toByte() }
            val once = run("CFB", data, seed + 1).also(::unshuffle)
            for (from in once.indices step 64) once.reverse(from, minOf(from + 64, once.size))
            return run("CFB", once, seed).also(::unshuffle)
        }

        fun mac64(data: ByteArray, chain: Long?): Long {
            val sum = if (chain == null) hmac(data) else hmac(data, little(chain))
            val h = ByteArray(8)
            for (i in 0 until 19) h[i % 8] = (h[i % 8].toInt() xor sum[i].toInt()).toByte()
            return h.fold(0L) { a, b -> (a shl 8) or (b.toLong() and 0xff) }
        }

        /** The short sum, and the full one, which is the chain for what comes next. */
        fun mac32(data: ByteArray, chain: Long?): Pair<Long, Long> = mac64(data, chain).let { ((it ushr 32) xor it) and 0xffffffffL to it }
        fun mac16(data: ByteArray, chain: Long?): Pair<Int, Long> = mac32(data, chain).let { (m, full) -> (((m ushr 16) xor m) and 0xffff).toInt() to full }
    }

    override fun openTop(): Dir { volume; return At(top, 0) }
    override fun enter(parent: Dir, item: Item): Dir = At(item.node, nameOf(parent as At, Paths.name(item.node))!!.second)

    /** The true name of [stored], and the chain that leads on from it. Null for anything EncFS didn't put there. */
    private fun nameOf(dir: At, stored: String): Pair<String, Long>? {
        val v = volume
        if (v.names == "nameio/null") return stored to 0
        return runCatching {
            val bin = ungroup(stored)
            require(bin.size > 2)
            val sum = ((bin[0].toInt() and 0xff) shl 8) or (bin[1].toInt() and 0xff)
            val chain = if (v.chained) dir.iv else null
            val seed = sum.toLong() xor (chain ?: 0)
            val body = bin.copyOfRange(2, bin.size)
            val plain = if (v.names == "nameio/block") v.cipher.block(body, seed) else v.cipher.stream(body, seed)
            val (check, next) = v.cipher.mac16(plain, chain)
            require(check == sum)
            val end = if (v.names == "nameio/block") plain.size - (plain.last().toInt() and 0xff) else plain.size
            plain.copyOf(end).decodeToString() to (if (v.chained) next else 0L)
        }.getOrNull()?.takeIf { it.first.isNotEmpty() && '/' !in it.first && it.first != "." && it.first != ".." }
    }

    /** EncFS's base 64: its own letters, and the bits taken from the low end first. */
    private fun ungroup(text: String): ByteArray {
        val out = ByteArray(text.length * 6 / 8)
        var held = 0
        var bits = 0
        var at = 0
        for (c in text) {
            val v = LETTERS.indexOf(c)
            require(v >= 0)
            held = held or (v shl bits)
            bits += 6
            if (bits >= 8 && at < out.size) { out[at++] = held.toByte(); held = held ushr 8; bits -= 8 }
        }
        return out
    }

    override fun items(dir: Dir): List<Item> = listReal(dir.real).mapNotNull { e ->
        if (dir.real == top && e.name.startsWith(".encfs")) return@mapNotNull null
        nameOf(dir as At, e.name)?.let { (name, _) -> Item(name, e.isDirectory, e.path, e.path, e.size, e.lastModified) }
    }

    override fun plainSize(stored: Long): Long {
        val v = volume
        val body = if (v.ownIv && stored > 0) stored - 8 else stored
        val extra = v.mac + v.macRandom
        return body - (body + v.blockSize - 1) / v.blockSize * extra
    }

    override fun unlock(item: Item, source: InputStream, dir: Dir): InputStream {
        val v = volume
        var seed = 0L
        if (v.ownIv) {
            val head = ByteArray(8)
            var n = 0
            while (n < 8) { val got = source.read(head, n, 8 - n); if (got < 0) break; n += got }
            if (n == 0) return source
            if (n < 8) throw Damaged()
            val path = if (v.external) nameOf(dir as At, Paths.name(item.node))!!.second else 0L
            seed = v.cipher.stream(head, path).fold(0L) { a, b -> (a shl 8) or (b.toLong() and 0xff) }
        }
        return BlockInput(source, v.blockSize) { block, i ->
            val extra = v.mac + v.macRandom
            if (v.holes && block.size == v.blockSize && block.all { it == 0.toByte() }) return@BlockInput ByteArray(block.size - extra)
            val plain = if (block.size == v.blockSize) v.cipher.block(block, i xor seed) else v.cipher.stream(block, i xor seed)
            if (extra == 0) return@BlockInput plain
            if (plain.size < extra) throw Damaged()
            var sum = v.cipher.mac64(plain.copyOfRange(v.mac, plain.size), null)
            for (k in 0 until v.mac) { if (plain[k] != sum.toByte()) throw Damaged(); sum = sum ushr 8 }
            plain.copyOfRange(extra, plain.size)
        }
    }

    private companion object { const val LETTERS = ",-0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz" }
}

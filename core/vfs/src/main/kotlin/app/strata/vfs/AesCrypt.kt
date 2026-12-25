package app.strata.vfs

import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/** The password doesn't open this file. */
class WrongPasswordException : Exception("That password doesn't open this file")

/** The file isn't an AES Crypt file, or it was cut short or changed after it was locked. */
class DamagedFileException(message: String) : Exception(message)

/**
 * Locks and opens files with a password, in the open AES Crypt file format (version 2, ".aes"):
 * AES-256 in CBC mode with HMAC-SHA256 checks. Files made here open in other programs that
 * know the format, and theirs open here.
 *
 * Layout: "AES", version, a reserved byte, extension blocks, a 16-byte IV, the file's own IV and
 * key encrypted with the password's key (48 bytes) and their HMAC (32), the encrypted data,
 * one byte saying how much of the last block is real, and the HMAC of the encrypted data (32).
 */
object AesCrypt {
    const val ENDING = "aes"
    private const val BLOCK = 16
    private const val TAIL = 1 + 32
    private const val KEY_ROUNDS = 8192
    private const val CREATED_BY = "Strata"

    fun isLocked(name: String): Boolean = name.endsWith(".$ENDING", ignoreCase = true) && name.length > ENDING.length + 1

    /** The name a locked file gets back when it is opened. */
    fun openedName(name: String): String = if (isLocked(name)) name.dropLast(ENDING.length + 1) else "$name.opened"

    /** Stretches the password into a key the way the format lays down: 8192 rounds of SHA-256 over IV and password. */
    private fun passwordKey(iv: ByteArray, password: String): ByteArray {
        val secret = password.toByteArray(Charsets.UTF_16LE)
        val sha = MessageDigest.getInstance("SHA-256")
        var digest = iv.copyOf(32)
        repeat(KEY_ROUNDS) {
            sha.update(digest)
            sha.update(secret)
            digest = sha.digest()
        }
        return digest
    }

    private fun cbc(mode: Int, key: ByteArray, iv: ByteArray): Cipher =
        Cipher.getInstance("AES/CBC/NoPadding").apply { init(mode, SecretKeySpec(key, "AES"), IvParameterSpec(iv)) }

    private fun hmac(key: ByteArray): Mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }

    /**
     * Reads [input] to its end and writes it locked with [password] to [output]. Neither stream is closed.
     * [onBytes] hears how many bytes of [input] are done so far.
     */
    fun encrypt(
        input: InputStream,
        output: OutputStream,
        password: String,
        random: SecureRandom = SecureRandom(),
        isCancelled: () -> Boolean = { false },
        onBytes: (Long) -> Unit = {},
    ) {
        val outerIv = ByteArray(BLOCK).also(random::nextBytes)
        val innerIv = ByteArray(BLOCK).also(random::nextBytes)
        val innerKey = ByteArray(32).also(random::nextBytes)
        val outerKey = passwordKey(outerIv, password)

        output.write(byteArrayOf('A'.code.toByte(), 'E'.code.toByte(), 'S'.code.toByte(), 2, 0))
        val tag = "CREATED_BY".toByteArray() + 0 + CREATED_BY.toByteArray()
        output.write(byteArrayOf((tag.size shr 8).toByte(), tag.size.toByte()))
        output.write(tag)
        // An empty 128-byte block, which the format recommends so tags can be added later without rewriting the file.
        output.write(byteArrayOf(0, 128.toByte()))
        output.write(ByteArray(128))
        output.write(byteArrayOf(0, 0))
        output.write(outerIv)
        val sealed = cbc(Cipher.ENCRYPT_MODE, outerKey, outerIv).doFinal(innerIv + innerKey)
        output.write(sealed)
        output.write(hmac(outerKey).doFinal(sealed))

        val cipher = cbc(Cipher.ENCRYPT_MODE, innerKey, innerIv)
        val check = hmac(innerKey)
        val buffer = ByteArray(64 * 1024)
        var held = 0
        var done = 0L
        while (true) {
            if (isCancelled()) throw InterruptedException("Cancelled")
            // Fill the buffer completely, so only the very last piece can be shorter than a block.
            val n = input.read(buffer, held, buffer.size - held)
            if (n < 0) break
            held += n
            done += n
            if (held == buffer.size) {
                val out = cipher.update(buffer, 0, held)
                check.update(out)
                output.write(out)
                held = 0
                onBytes(done)
            }
        }
        val last = held % BLOCK
        if (last != 0) {
            val pad = BLOCK - last
            for (i in 0 until pad) buffer[held + i] = pad.toByte()
            held += pad
        }
        if (held > 0) {
            val out = cipher.update(buffer, 0, held)
            check.update(out)
            output.write(out)
        }
        output.write(last)
        output.write(check.doFinal())
        onBytes(done)
    }

    /** Opens the locked [input] from start to end, keeping nothing, and says how many bytes are inside. Throws as [decrypt] does. */
    fun lengthInside(input: InputStream, password: String, isCancelled: () -> Boolean = { false }): Long {
        var length = 0L
        // OutputStream.nullOutputStream() is only there from Android 13.
        val counter = object : OutputStream() {
            override fun write(b: Int) { length++ }
            override fun write(b: ByteArray, off: Int, len: Int) { length += len }
        }
        decrypt(input, counter, password, isCancelled)
        return length
    }

    /**
     * Reads a locked file from [input] and writes what it holds to [output]. Neither stream is closed.
     * Throws [WrongPasswordException] before anything is written if the password is wrong, and
     * [DamagedFileException] if the file isn't in this format or fails its check at the end;
     * what was written by then should be thrown away.
     */
    fun decrypt(
        input: InputStream,
        output: OutputStream,
        password: String,
        isCancelled: () -> Boolean = { false },
        onBytes: (Long) -> Unit = {},
    ) {
        val head = input.exactly(5, "This isn't an AES Crypt file")
        if (head[0] != 'A'.code.toByte() || head[1] != 'E'.code.toByte() || head[2] != 'S'.code.toByte()) {
            throw DamagedFileException("This isn't an AES Crypt file")
        }
        if (head[3].toInt() != 2) throw DamagedFileException("This file uses version ${head[3]} of the AES Crypt format, which Strata can't open")
        while (true) {
            val size = input.exactly(2, "The file is cut short")
            val length = ((size[0].toInt() and 0xFF) shl 8) or (size[1].toInt() and 0xFF)
            if (length == 0) break
            input.exactly(length, "The file is cut short")
        }
        val outerIv = input.exactly(BLOCK, "The file is cut short")
        val sealed = input.exactly(48, "The file is cut short")
        val sealedCheck = input.exactly(32, "The file is cut short")
        val outerKey = passwordKey(outerIv, password)
        if (!MessageDigest.isEqual(hmac(outerKey).doFinal(sealed), sealedCheck)) throw WrongPasswordException()
        val opened = cbc(Cipher.DECRYPT_MODE, outerKey, outerIv).doFinal(sealed)
        val innerIv = opened.copyOfRange(0, BLOCK)
        val innerKey = opened.copyOfRange(BLOCK, 48)

        val cipher = cbc(Cipher.DECRYPT_MODE, innerKey, innerIv)
        val check = hmac(innerKey)
        // The last block and the 33 bytes after it are kept back until the end of the file is known.
        val keep = BLOCK + TAIL
        val buffer = ByteArray(64 * 1024 + keep)
        var held = 0
        var done = 0L
        while (true) {
            if (isCancelled()) throw InterruptedException("Cancelled")
            val n = input.read(buffer, held, buffer.size - held)
            if (n < 0) break
            held += n
            val ready = ((held - keep) / BLOCK) * BLOCK
            if (ready > 0) {
                check.update(buffer, 0, ready)
                output.write(cipher.update(buffer, 0, ready))
                System.arraycopy(buffer, ready, buffer, 0, held - ready)
                held -= ready
                done += ready
                onBytes(done)
            }
        }
        if (held < TAIL || (held - TAIL) % BLOCK != 0) throw DamagedFileException("The file is cut short")
        val body = held - TAIL
        val real = buffer[body].toInt() and 0xFF
        if (real >= BLOCK) throw DamagedFileException("The file is damaged")
        check.update(buffer, 0, body)
        if (!MessageDigest.isEqual(check.doFinal(), buffer.copyOfRange(body + 1, held))) {
            throw DamagedFileException("The file was changed or damaged after it was locked")
        }
        if (body > 0) {
            val plain = cipher.update(buffer, 0, body)
            val drop = if (real == 0) 0 else BLOCK - real
            output.write(plain, 0, plain.size - drop)
            onBytes(done + body)
        } else if (real != 0) {
            throw DamagedFileException("The file is damaged")
        }
    }

    private fun InputStream.exactly(count: Int, problem: String): ByteArray {
        val bytes = ByteArray(count)
        var got = 0
        while (got < count) {
            val n = try {
                read(bytes, got, count - got)
            } catch (_: EOFException) {
                -1
            }
            if (n < 0) throw DamagedFileException(problem)
            got += n
        }
        return bytes
    }
}

/** Cuts a file into numbered parts (".001", ".002", ...) and puts such parts together again. */
object FileParts {
    private val partEnding = Regex("\\.(\\d{3})$")

    fun isFirstPart(name: String): Boolean = name.endsWith(".001")

    /** "movie.mkv.001" gives "movie.mkv". */
    fun joinedName(name: String): String = name.replace(partEnding, "")

    /** The name of part [number] (from 1) of [name]. */
    fun partName(name: String, number: Int): String = "$name.${number.toString().padStart(3, '0')}"

    fun partCount(size: Long, partBytes: Long): Int = if (size <= 0) 1 else ((size + partBytes - 1) / partBytes).toInt()

    /**
     * Reads [input] and writes it as parts of [partBytes] each. [open] gives the stream for a part number (from 1).
     * Returns how many parts were written.
     */
    fun split(input: InputStream, partBytes: Long, isCancelled: () -> Boolean = { false }, onBytes: (Long) -> Unit = {}, open: (Int) -> OutputStream): Int {
        require(partBytes > 0)
        val buffer = ByteArray(256 * 1024)
        var part = 0
        var room = 0L
        var out: OutputStream? = null
        var done = 0L
        try {
            while (true) {
                if (isCancelled()) throw InterruptedException("Cancelled")
                if (room == 0L) {
                    // Look ahead one byte, so a file that ends exactly on a boundary gets no empty last part.
                    val first = input.read()
                    if (first < 0) break
                    out?.close()
                    part++
                    out = open(part)
                    out.write(first)
                    room = partBytes - 1
                    done++
                    continue
                }
                val n = input.read(buffer, 0, minOf(buffer.size.toLong(), room).toInt())
                if (n < 0) break
                out!!.write(buffer, 0, n)
                room -= n
                done += n
                onBytes(done)
            }
        } finally {
            out?.close()
        }
        if (part == 0) {
            // An empty file still becomes one (empty) part.
            open(1).close()
            part = 1
        }
        return part
    }

    /**
     * A stream that writes what it is given as parts of [partBytes] each, opening part n (from 1) with
     * [open] only when there is something to put in it. [parts] says how many were written.
     */
    class Output(private val partBytes: Long, private val open: (Int) -> OutputStream) : OutputStream() {
        init { require(partBytes > 0) }
        var parts = 0
            private set
        private var out: OutputStream? = null
        private var room = 0L

        private fun ready() {
            if (room > 0 && out != null) return
            out?.close()
            parts++
            out = open(parts)
            room = partBytes
        }

        override fun write(b: Int) {
            ready()
            out!!.write(b)
            room--
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            var at = off
            var left = len
            while (left > 0) {
                ready()
                val n = minOf(left.toLong(), room).toInt()
                out!!.write(b, at, n)
                room -= n
                at += n
                left -= n
            }
        }

        override fun flush() { out?.flush() }

        private var closed = false

        override fun close() {
            // Writers often close what they were given, and the caller closes it again: only the first counts.
            if (closed) return
            closed = true
            // Nothing written still makes one empty part, so the archive is never missing.
            if (out == null) { parts = 1; open(1).close(); return }
            out?.close()
            out = null
        }
    }

    /** Writes the parts given by [open] (null when there are no more), in order, to [output]. Returns how many there were. */
    fun join(output: OutputStream, isCancelled: () -> Boolean = { false }, onBytes: (Long) -> Unit = {}, open: (Int) -> InputStream?): Int {
        val buffer = ByteArray(256 * 1024)
        var part = 0
        var done = 0L
        while (true) {
            val input = open(part + 1) ?: break
            part++
            input.use {
                while (true) {
                    if (isCancelled()) throw InterruptedException("Cancelled")
                    val n = it.read(buffer)
                    if (n < 0) break
                    output.write(buffer, 0, n)
                    done += n
                    onBytes(done)
                }
            }
        }
        return part
    }
}

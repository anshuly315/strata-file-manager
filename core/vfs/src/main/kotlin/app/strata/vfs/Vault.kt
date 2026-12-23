package app.strata.vfs

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

/** One file kept in the vault. Its name and where it came from are stored locked too. */
data class VaultItem(
    val id: String,
    val name: String,
    /** The folder it was taken from, to put it back. */
    val from: String,
    val size: Long,
    val modified: Long,
    val added: Long,
)

/**
 * A folder of files locked with one password (AES Crypt format, AES-256): their contents, their names and where they
 * came from. Without the password nothing in it can be read, so a forgotten password means the files are gone.
 * The idea of a vault comes from RippleFiles (github.com/GokulSB/RippleFiles-FileManager, MIT licence); unlike that one,
 * Strata's locks the files rather than only hiding them.
 */
class Vault(val dir: File) {
    private val check = File(dir, "vault.check")
    private val index = File(dir, "index.aes")
    private val lock = Any()

    /** True once a password has been chosen. */
    val exists: Boolean get() = check.isFile

    /** Sets the vault up with [password]. Refuses when one exists already. */
    fun create(password: String) = synchronized(lock) {
        require(password.isNotEmpty()) { "The password is empty" }
        check(!exists) { "There is a vault here already" }
        dir.mkdirs()
        // Keeps gallery and music apps out.
        File(dir, ".nomedia").createNewFile()
        writeLocked(check, MAGIC.toByteArray(), password)
        writeIndex(emptyList(), password)
    }

    /** True when [password] opens this vault. */
    fun opens(password: String): Boolean = try {
        String(readLocked(check, password)) == MAGIC
    } catch (_: Exception) {
        false
    }

    fun items(password: String): List<VaultItem> = synchronized(lock) { readIndex(password) }

    /**
     * Locks what [input] gives into the vault under [name]. The locked copy is read back and checked before this
     * returns, so the original can then be deleted safely.
     */
    fun add(password: String, name: String, from: String, size: Long, modified: Long, input: InputStream,
            isCancelled: () -> Boolean = { false }, onBytes: (Long) -> Unit = {}): VaultItem {
        if (!opens(password)) throw WrongPasswordException()
        val id = UUID.randomUUID().toString()
        val target = File(dir, "$id.aes")
        try {
            target.outputStream().buffered().use { out -> AesCrypt.encrypt(input, out, password, isCancelled = isCancelled, onBytes = onBytes) }
            // Reads it all back: a damaged copy must never take the original's place.
            target.inputStream().buffered().use { AesCrypt.decrypt(it, OutputStream.nullOutputStream(), password, isCancelled = isCancelled) }
        } catch (e: Exception) {
            target.delete()
            throw e
        }
        val item = VaultItem(id, name, from, size, modified, System.currentTimeMillis())
        synchronized(lock) { writeIndex(readIndex(password) + item, password) }
        return item
    }

    /** Writes the unlocked contents of [item] to [output]. */
    fun open(password: String, item: VaultItem, output: OutputStream, isCancelled: () -> Boolean = { false }, onBytes: (Long) -> Unit = {}) {
        File(dir, "${item.id}.aes").inputStream().buffered().use { AesCrypt.decrypt(it, output, password, isCancelled, onBytes) }
    }

    /** Forgets [items] and deletes their locked copies. */
    fun remove(password: String, items: Collection<VaultItem>) = synchronized(lock) {
        val ids = items.map { it.id }.toSet()
        writeIndex(readIndex(password).filter { it.id !in ids }, password)
        for (id in ids) File(dir, "$id.aes").delete()
    }

    /** Locks everything again with [new]. */
    fun changePassword(old: String, new: String) = synchronized(lock) {
        require(new.isNotEmpty()) { "The password is empty" }
        val list = readIndex(old)
        for (item in list) {
            val file = File(dir, "${item.id}.aes")
            val next = File(dir, "${item.id}.aes.new")
            next.outputStream().buffered().use { out ->
                val plain = File(dir, "${item.id}.tmp")
                try {
                    plain.outputStream().buffered().use { tmp -> file.inputStream().buffered().use { AesCrypt.decrypt(it, tmp, old) } }
                    plain.inputStream().buffered().use { AesCrypt.encrypt(it, out, new) }
                } finally {
                    plain.delete()
                }
            }
            if (!file.delete() || !next.renameTo(file)) throw java.io.IOException("Couldn't relock ${item.name}")
        }
        writeIndex(list, new)
        writeLocked(check, MAGIC.toByteArray(), new)
    }

    /**
     * Writes the whole vault to [output] as one file. Everything in it stays locked with [password], exactly as it is
     * kept here; only the number of files and their sizes can be seen from outside.
     */
    fun backUp(password: String, output: OutputStream, isCancelled: () -> Boolean = { false }, onBytes: (Long) -> Unit = {}): Int = synchronized(lock) {
        if (!opens(password)) throw WrongPasswordException()
        val items = readIndex(password)
        var sent = 0L
        val zip = java.util.zip.ZipOutputStream(output.buffered())
        // Locked files don't shrink, so no time is spent trying.
        zip.setLevel(0)
        for (file in listOf(check, index) + items.map { File(dir, "${it.id}.aes") }) {
            zip.putNextEntry(java.util.zip.ZipEntry(file.name))
            file.inputStream().use { input ->
                val buffer = ByteArray(256 * 1024)
                while (true) {
                    if (isCancelled()) throw java.util.concurrent.CancellationException()
                    val n = input.read(buffer)
                    if (n < 0) break
                    zip.write(buffer, 0, n)
                    sent += n
                    onBytes(sent)
                }
            }
            zip.closeEntry()
        }
        zip.finish()
        zip.flush()
        items.size
    }

    /**
     * Brings the files of a backup into this vault, which must be open with [password]; [theirs] is the password the
     * backup was made with. Files already here are left out. Each one is checked before it counts. Returns how many
     * were added and how many were here already.
     */
    fun bringBack(input: InputStream, theirs: String, password: String, isCancelled: () -> Boolean = { false }, onFile: (Int, Int) -> Unit = { _, _ -> }): Pair<Int, Int> {
        if (!opens(password)) throw WrongPasswordException()
        val room = File(dir, "incoming-" + UUID.randomUUID())
        try {
            room.mkdirs()
            val zip = java.util.zip.ZipInputStream(input.buffered())
            while (true) {
                val entry = zip.nextEntry ?: break
                // Only names a backup has: nothing may be written anywhere else.
                if (!BACKUP_NAME.matches(entry.name)) continue
                if (isCancelled()) throw java.util.concurrent.CancellationException()
                File(room, entry.name).outputStream().use { zip.copyTo(it, 256 * 1024) }
            }
            val other = Vault(room)
            if (!other.exists) throw java.io.IOException("This isn't a backup of a Strata vault")
            if (!other.opens(theirs)) throw WrongPasswordException()
            val coming = other.items(theirs)
            fun mark(i: VaultItem) = listOf(i.name, i.from, i.size, i.modified)
            val here = synchronized(lock) { readIndex(password) }.map(::mark).toSet()
            var added = 0
            var known = 0
            coming.forEachIndexed { n, item ->
                if (isCancelled()) throw java.util.concurrent.CancellationException()
                onFile(n, coming.size)
                if (mark(item) in here) { known++; return@forEachIndexed }
                val id = UUID.randomUUID().toString()
                val target = File(dir, "$id.aes")
                val locked = File(room, "${item.id}.aes")
                try {
                    if (theirs == password) {
                        locked.inputStream().buffered().use { AesCrypt.decrypt(it, OutputStream.nullOutputStream(), password, isCancelled = isCancelled) }
                        if (!locked.renameTo(target)) locked.copyTo(target)
                    } else relock(locked, theirs, target, password, isCancelled)
                } catch (e: Exception) {
                    target.delete()
                    throw e
                }
                synchronized(lock) { writeIndex(readIndex(password) + item.copy(id = id), password) }
                added++
            }
            return added to known
        } finally {
            room.deleteRecursively()
        }
    }

    /** Locks what is in [from] again with another password. The open contents pass through memory only, never the disk. */
    private fun relock(from: File, old: String, to: File, new: String, isCancelled: () -> Boolean) {
        val input = java.io.PipedInputStream(256 * 1024)
        val output = java.io.PipedOutputStream(input)
        var problem: Throwable? = null
        val reader = Thread {
            try { output.use { out -> from.inputStream().buffered().use { AesCrypt.decrypt(it, out, old, isCancelled = isCancelled) } } } catch (e: Throwable) { problem = e }
        }.apply { start() }
        try {
            input.use { source -> to.outputStream().buffered().use { AesCrypt.encrypt(source, it, new, isCancelled = isCancelled) } }
        } finally {
            reader.join()
        }
        problem?.let { throw it }
        to.inputStream().buffered().use { AesCrypt.decrypt(it, OutputStream.nullOutputStream(), new, isCancelled = isCancelled) }
    }

    private fun readIndex(password: String): List<VaultItem> {
        if (!index.isFile) return emptyList()
        val text = String(readLocked(index, password), Charsets.UTF_8)
        return text.split('\n').filter { it.isNotBlank() }.mapNotNull { line ->
            val f = line.split('\t').map(::unescape)
            if (f.size < 6) null else VaultItem(f[0], f[1], f[2], f[3].toLongOrNull() ?: 0, f[4].toLongOrNull() ?: 0, f[5].toLongOrNull() ?: 0)
        }
    }

    private fun writeIndex(items: List<VaultItem>, password: String) {
        val text = items.joinToString("\n") { i ->
            listOf(i.id, i.name, i.from, i.size.toString(), i.modified.toString(), i.added.toString()).joinToString("\t", transform = ::escape)
        }
        writeLocked(index, text.toByteArray(Charsets.UTF_8), password)
    }

    private fun writeLocked(file: File, data: ByteArray, password: String) {
        val next = File(file.parentFile, file.name + ".new")
        next.outputStream().use { AesCrypt.encrypt(ByteArrayInputStream(data), it, password) }
        if (file.exists() && !file.delete()) throw java.io.IOException("Couldn't update ${file.name}")
        if (!next.renameTo(file)) throw java.io.IOException("Couldn't update ${file.name}")
    }

    private fun readLocked(file: File, password: String): ByteArray {
        val out = ByteArrayOutputStream()
        file.inputStream().use { AesCrypt.decrypt(it, out, password) }
        return out.toByteArray()
    }

    private companion object {
        const val MAGIC = "strata-vault-1"
        val BACKUP_NAME = Regex("vault\\.check|index\\.aes|[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}\\.aes")
        fun escape(s: String) = s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n")
        fun unescape(s: String): String {
            val sb = StringBuilder()
            var i = 0
            while (i < s.length) {
                val c = s[i]
                if (c == '\\' && i + 1 < s.length) {
                    sb.append(when (s[i + 1]) { 't' -> '\t'; 'n' -> '\n'; else -> s[i + 1] })
                    i += 2
                } else {
                    sb.append(c)
                    i++
                }
            }
            return sb.toString()
        }
    }
}

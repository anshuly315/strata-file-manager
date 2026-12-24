package app.strata.net

import app.strata.vfs.FileSystem
import app.strata.vfs.FileSystemException
import app.strata.vfs.Paths
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.Base64

/** A gocryptfs folder, as versions from 0.7 on make them. The tree keeps its shape; names and contents are locked. */
internal class GocryptFolder(config: NetConfig, under: FileSystem) : LockedFileSystem(config, under) {
    class At(real: String, val iv: ByteArray) : Dir(real)

    private class Keys(val blocks: BlockLock, val names: Eme?, val ownIv: Boolean, val raw: Boolean, val longNames: Boolean, val longest: Int) {
        val encoder: Base64.Encoder = Base64.getUrlEncoder().let { if (raw) it.withoutPadding() else it }
        val extra = blocks.nonceSize + 16
    }

    private val keys by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { unlockKeys() }

    private fun unlockKeys(): Keys {
        val conf = Json.parseToJsonElement(readReal(Paths.join(top, CONF)).decodeToString()).jsonObject
        val flags = (conf["FeatureFlags"] as? kotlinx.serialization.json.JsonArray)?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty().toSet()
        val version = conf.getValue("Version").jsonPrimitive.int
        if (version != 2 || "PlaintextNames" !in flags && "EMENames" !in flags || "GCMIV128" !in flags && "XChaCha20Poly1305" !in flags) throw FileSystemException("This folder is from a very old gocryptfs that Strata doesn't read")
        if ("FIDO2" in flags) throw FileSystemException("This folder is opened with a security key, not a password")
        (flags - KNOWN).firstOrNull()?.let { throw FileSystemException("This folder uses $it, which Strata doesn't know") }
        val s = conf.getValue("ScryptObject").jsonObject
        fun num(name: String) = s.getValue(name).jsonPrimitive.long
        val hkdf = "HKDF" in flags
        val by = scrypt(config.password.toByteArray(), Base64.getDecoder().decode(s.getValue("Salt").jsonPrimitive.content), num("N"), num("R").toInt(), num("P").toInt(), 32)
        val sealed = Base64.getDecoder().decode(conf.getValue("EncryptedKey").jsonPrimitive.content)
        val nonce = if (hkdf) 16 else 12
        val master = try {
            LongNonceGcm(if (hkdf) hkdf(by, GCM, 32) else by).open(sealed.copyOf(nonce), sealed.copyOfRange(nonce, sealed.size), ByteArray(8))
        } catch (_: Damaged) { throw FileSystemException(LockedFolders.WRONG) }
        val blocks = when {
            "AESSIV" in flags -> SivBlocks(if (hkdf) hkdf(master, "AES-SIV file content encryption", 64) else MessageDigest.getInstance("SHA-512").digest(master))
            "XChaCha20Poly1305" in flags -> XChaCha(hkdf(master, "XChaCha20-Poly1305 file content encryption", 32))
            else -> LongNonceGcm(if (hkdf) hkdf(master, GCM, 32) else master)
        }
        return Keys(
            blocks, if ("PlaintextNames" in flags) null else Eme(if (hkdf) hkdf(master, "EME filename encryption", 32) else master),
            ownIv = "DirIV" in flags, raw = "Raw64" in flags, longNames = "LongNames" in flags, longest = conf["LongNameMax"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()?.takeIf { it > 0 } ?: 255,
        )
    }

    // ---- Folders and names ----

    private fun at(real: String): At {
        if (keys.names == null || !keys.ownIv) return At(real, ByteArray(16))
        val iv = readReal(Paths.join(real, IV), 100)
        if (iv.size != 16 || iv.all { it == 0.toByte() }) throw Damaged("The file $IV of this folder is damaged")
        return At(real, iv)
    }

    override fun openTop(): Dir = at(top)
    override fun enter(parent: Dir, item: Item): Dir = at(item.node)

    private fun nameIn(dir: At, name: String): String {
        val eme = keys.names ?: return name
        val plain = name.toByteArray()
        if (plain.size > 255) throw FileSystemException("That name is too long")
        val pad = 16 - plain.size % 16
        return keys.encoder.encodeToString(eme.run(true, dir.iv, plain + ByteArray(pad) { pad.toByte() }))
    }

    /** The name something has on the storage: hashed when it would be too long for one. */
    private fun shortened(stored: String) = if (keys.names == null || !keys.longNames || stored.length <= keys.longest) stored
    else LONG + keys.encoder.encodeToString(MessageDigest.getInstance("SHA-256").digest(stored.toByteArray()))

    private fun nameOf(dir: At, stored: String): String? = runCatching {
        val bin = keys.names!!.run(false, dir.iv, Base64.getUrlDecoder().decode(stored))
        val pad = bin.last().toInt()
        require(pad in 1..16 && pad < bin.size && (bin.size - pad until bin.size).all { bin[it].toInt() == pad })
        bin.copyOf(bin.size - pad).decodeToString()
    }.getOrNull()?.takeIf { it.isNotEmpty() && '/' !in it && '\u0000' !in it && it != "." && it != ".." }

    override fun items(dir: Dir): List<Item> {
        dir as At
        return listReal(dir.real).mapNotNull { e ->
            if (e.name == IV || (dir.real == top && (e.name == CONF || e.name == "$CONF.tmp"))) return@mapNotNull null
            val name = when {
                keys.names == null -> e.name
                e.name.startsWith(LONG) && e.name.endsWith(NAME) -> null
                e.name.startsWith(LONG) -> runCatching { readReal(e.path + NAME, 1000).decodeToString() }.getOrNull()?.let { nameOf(dir, it) }
                else -> nameOf(dir, e.name)
            }
            name?.let { Item(it, e.isDirectory, e.path, e.path, e.size, e.lastModified) }
        }
    }

    override fun find(dir: Dir, name: String): Item? {
        if (keys.names == null && dir.real == top && name == CONF) return null
        val e = statReal(Paths.join(dir.real, shortened(nameIn(dir as At, name)))) ?: return null
        return Item(name, e.isDirectory, e.path, e.path, e.size, e.lastModified)
    }

    // ---- Contents ----

    override fun plainSize(stored: Long): Long {
        val body = stored - HEAD
        val whole = BLOCK + keys.extra
        return if (body <= 0) 0 else body / whole * BLOCK + (body % whole).let { if (it > keys.extra) it - keys.extra else 0 }
    }

    override fun unlock(item: Item, source: InputStream, dir: Dir): InputStream {
        val k = keys
        val head = ByteArray(HEAD)
        var n = 0
        while (n < HEAD) { val got = source.read(head, n, HEAD - n); if (got < 0) break; n += got }
        if (n == 0) return source
        if (n < HEAD || head[0].toInt() != 0 || head[1].toInt() != 2) throw Damaged()
        val id = head.copyOfRange(2, HEAD)
        return BlockInput(source, BLOCK + k.extra) { block, i ->
            // A hole in the file: never written, so read as zeros.
            if (block.size == BLOCK + k.extra && block.all { it == 0.toByte() }) ByteArray(BLOCK)
            else if (block.size < k.extra) throw Damaged()
            else k.blocks.open(block.copyOf(k.blocks.nonceSize), block.copyOfRange(k.blocks.nonceSize, block.size), i.bigEndian() + id)
        }
    }

    // ---- Changes ----

    /** Where [name] goes, with its name file written when it is a long one. */
    private fun placeFor(dir: At, name: String): String {
        if (keys.names == null && dir.real == top && name == CONF) throw FileSystemException("$name is taken by gocryptfs itself")
        val stored = nameIn(dir, name)
        val short = shortened(stored)
        val path = Paths.join(dir.real, short)
        if (short != stored) writeReal(path + NAME, stored.toByteArray())
        return path
    }

    override fun lock(dir: Dir, name: String): OutputStream {
        val k = keys
        val id = randomBytes(16)
        return BlockOutput(under.openOutput(placeFor(dir as At, name)), BLOCK, byteArrayOf(0, 2) + id, headerIfEmpty = false) { data, i ->
            val nonce = randomBytes(k.blocks.nonceSize)
            nonce + k.blocks.seal(nonce, data, i.bigEndian() + id)
        }
    }

    override fun makeDir(dir: Dir, name: String) {
        val path = placeFor(dir as At, name)
        makeReal(path)
        if (keys.names != null && keys.ownIv) writeReal(Paths.join(path, IV), randomBytes(16))
    }

    override fun relocate(from: Dir, item: Item, to: Dir, name: String): Boolean {
        val path = placeFor(to as At, name)
        val moved = moveReal(item.node, path)
        val left = if (moved) item.node else path
        if (Paths.name(left).startsWith(LONG)) runCatching { deleteReal(left + NAME) }
        return moved
    }

    override fun remove(dir: Dir, item: Item) {
        deleteReal(item.node)
        if (keys.names != null && Paths.name(item.node).startsWith(LONG)) runCatching { deleteReal(item.node + NAME) }
    }

    private companion object {
        const val CONF = "gocryptfs.conf"
        const val IV = "gocryptfs.diriv"
        const val LONG = "gocryptfs.longname."
        const val NAME = ".name"
        const val HEAD = 18
        const val BLOCK = 4096
        const val GCM = "AES-GCM file content encryption"
        val KNOWN = setOf("GCMIV128", "HKDF", "DirIV", "EMENames", "LongNames", "LongNameMax", "Raw64", "AESSIV", "PlaintextNames", "XChaCha20Poly1305")
    }
}

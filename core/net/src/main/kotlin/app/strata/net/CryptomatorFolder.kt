package app.strata.net

import app.strata.vfs.FileSystem
import app.strata.vfs.FileSystemException
import app.strata.vfs.Paths
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.text.Normalizer
import java.util.Base64
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.runBlocking

/**
 * A Cryptomator vault, format 7 or 8. Every folder has an id of its own and its contents lie in a folder under "d"
 * named after that id, so the real tree shows nothing of the true one.
 */
internal class CryptomatorFolder(config: NetConfig, under: FileSystem) : LockedFileSystem(config, under) {
    class At(val id: String, real: String) : Dir(real)

    private val vault by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { unlockVault() }

    private class Vault(val lockKey: ByteArray, val macKey: ByteArray, val gcm: Boolean, val longest: Int) {
        val names = AesSiv(macKey, lockKey)
        val headerSize = if (gcm) 12 + 40 + 16 else 16 + 40 + 32
        val extra = if (gcm) 12 + 16 else 16 + 32
    }

    private fun unlockVault(): Vault {
        val key = Json.parseToJsonElement(readReal(Paths.join(top, MASTERKEY)).decodeToString().trimStart('\uFEFF')).jsonObject
        fun bytes(name: String) = Base64.getDecoder().decode(key.getValue(name).jsonPrimitive.content)
        val typed = config.password
        var keys: Pair<ByteArray, ByteArray>? = null
        for (password in listOf(typed, Normalizer.normalize(typed, Normalizer.Form.NFC)).distinct()) {
            val by = scrypt(password.toByteArray(), bytes("scryptSalt"), key.getValue("scryptCostParam").jsonPrimitive.long, key.getValue("scryptBlockSize").jsonPrimitive.int, 1, 32)
            keys = runCatching { unwrap(by, bytes("primaryMasterKey")) to unwrap(by, bytes("hmacMasterKey")) }.getOrNull() ?: continue
            break
        }
        val (lockKey, macKey) = keys ?: throw FileSystemException(LockedFolders.WRONG)
        val settings = Paths.join(top, SETTINGS)
        if (statReal(settings) == null) {
            val version = key.getValue("version").jsonPrimitive.int
            if (version != 7) throw FileSystemException("This vault is from an older Cryptomator (format $version). Open it once in Cryptomator, which brings it up to date.")
            if (!MessageDigest.isEqual(versionMac(macKey, version), bytes("versionMac"))) throw Damaged("The vault's key file was changed")
            return Vault(lockKey, macKey, gcm = false, longest = 220)
        }
        val parts = readReal(settings).decodeToString().trim().split('.')
        if (parts.size != 3) throw Damaged("The vault's settings file is damaged")
        fun json(part: String): JsonObject = Json.parseToJsonElement(Base64.getUrlDecoder().decode(part).decodeToString()).jsonObject
        val head = json(parts[0])
        if (head["kid"]?.jsonPrimitive?.contentOrNull?.startsWith("masterkeyfile:") != true) throw FileSystemException("This vault is opened through a Cryptomator Hub, not a password")
        val alg = when (head["alg"]?.jsonPrimitive?.contentOrNull) { "HS256" -> "HmacSHA256"; "HS384" -> "HmacSHA384"; "HS512" -> "HmacSHA512"; else -> throw Damaged("The vault's settings file is damaged") }
        val signed = hmac(alg, lockKey + macKey, "${parts[0]}.${parts[1]}".toByteArray())
        if (!MessageDigest.isEqual(signed, Base64.getUrlDecoder().decode(parts[2]))) throw Damaged("The vault's settings file was changed")
        val body = json(parts[1])
        val format = body.getValue("format").jsonPrimitive.int
        if (format != 8) throw FileSystemException("This vault is in a newer format ($format) than Strata knows")
        val gcm = when (val combo = body.getValue("cipherCombo").jsonPrimitive.content) { "SIV_GCM" -> true; "SIV_CTRMAC" -> false; else -> throw FileSystemException("This vault uses $combo, which Strata doesn't know") }
        return Vault(lockKey, macKey, gcm, body["shorteningThreshold"]?.jsonPrimitive?.int ?: 220)
    }

    // ---- Folders and names ----

    private fun at(id: String): At = At(id, realOf(vault, top, id))

    override fun openTop(): Dir = at("").also { if (statReal(it.real) == null) throw Damaged("The vault's top folder is missing") }
    override fun enter(parent: Dir, item: Item): Dir = at(readReal(Paths.join(item.node, "dir.c9r"), 1000).decodeToString())

    private fun nameIn(dir: At, name: String): String =
        Base64.getUrlEncoder().encodeToString(vault.names.seal(Normalizer.normalize(name, Normalizer.Form.NFC).toByteArray(), dir.id.toByteArray())) + ".c9r"

    private fun shorten(long: String) = Base64.getUrlEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest(long.toByteArray())) + ".c9s"

    private fun nameOf(dir: At, stored: String): String? = runCatching {
        vault.names.open(Base64.getUrlDecoder().decode(stored.removeSuffix(".c9r")), dir.id.toByteArray()).decodeToString()
    }.getOrNull()?.takeIf { it.isNotEmpty() && '/' !in it && it != "." && it != ".." }

    override fun items(dir: Dir): List<Item> {
        dir as At
        // A folder whose contents never arrived, for example from a half-finished sync, is shown as empty.
        if (statReal(dir.real) == null) return emptyList()
        return listReal(dir.real).mapNotNull { e ->
            when {
                e.name.endsWith(".c9r") && !e.isDirectory -> nameOf(dir, e.name)?.let { Item(it, false, e.path, e.path, e.size, e.lastModified) }
                e.name.endsWith(".c9r") -> nameOf(dir, e.name)?.let { folderNode(it, e.path, e.lastModified) }
                e.name.endsWith(".c9s") && e.isDirectory -> runCatching { nameOf(dir, readReal(Paths.join(e.path, "name.c9s"), 20_000).decodeToString()) }.getOrNull()?.let { folderNode(it, e.path, e.lastModified) }
                else -> null
            }
        }
    }

    /** What the folder [node] stands for: a folder, a file with a long name, or neither (a link, which is passed over). */
    private fun folderNode(name: String, node: String, time: Long): Item? {
        if (statReal(Paths.join(node, "dir.c9r")) != null) return Item(name, true, node, node, 0, time)
        val file = statReal(Paths.join(node, "contents.c9r")) ?: return null
        return Item(name, false, node, file.path, file.size, file.lastModified)
    }

    override fun find(dir: Dir, name: String): Item? {
        val stored = nameIn(dir as At, name)
        val e = statReal(Paths.join(dir.real, if (stored.length > vault.longest) shorten(stored) else stored)) ?: return null
        return if (e.isDirectory) folderNode(name, e.path, e.lastModified) else Item(name, false, e.path, e.path, e.size, e.lastModified)
    }

    // ---- Contents ----

    override fun plainSize(stored: Long): Long {
        val body = stored - vault.headerSize
        val whole = CHUNK + vault.extra
        return if (body <= 0) 0 else body / whole * CHUNK + (body % whole).let { if (it > vault.extra) it - vault.extra else 0 }
    }

    override fun unlock(item: Item, source: InputStream, dir: Dir): InputStream {
        val v = vault
        val head = ByteArray(v.headerSize)
        var n = 0
        while (n < head.size) { val got = source.read(head, n, head.size - n); if (got < 0) throw Damaged(); n += got }
        val nonce = head.copyOf(if (v.gcm) 12 else 16)
        val inside = if (v.gcm) gcm(false, v.lockKey, nonce, head.copyOfRange(12, head.size), null) else {
            if (!MessageDigest.isEqual(hmac("HmacSHA256", v.macKey, head.copyOf(56)), head.copyOfRange(56, 88))) throw Damaged()
            ctr(v.lockKey, nonce, head.copyOfRange(16, 56))
        }
        val key = inside.copyOfRange(8, 40)
        return BlockInput(source, CHUNK + v.extra) { block, i -> openChunk(v, key, nonce, block, i) }
    }

    private fun openChunk(v: Vault, key: ByteArray, headerNonce: ByteArray, block: ByteArray, i: Long): ByteArray {
        if (block.size < v.extra) throw Damaged()
        if (v.gcm) return gcm(false, key, block.copyOf(12), block.copyOfRange(12, block.size), i.bigEndian() + headerNonce)
        val signed = block.size - 32
        if (!MessageDigest.isEqual(hmac("HmacSHA256", v.macKey, headerNonce, i.bigEndian(), block.copyOf(signed)), block.copyOfRange(signed, block.size))) throw Damaged()
        return ctr(key, block.copyOf(16), block.copyOfRange(16, signed))
    }

    private fun sealing(target: OutputStream): OutputStream = sealing(vault, target)

    // ---- Changes ----

    /** Where something called [name] goes; a long name gets its folder and name file made ready. */
    private fun placeFor(dir: At, name: String, folder: Boolean): String {
        val stored = nameIn(dir, name)
        makeReal(dir.real)
        if (stored.length <= vault.longest) return Paths.join(dir.real, stored).also { if (folder) makeReal(it) }
        val node = Paths.join(dir.real, shorten(stored))
        makeReal(node)
        writeReal(Paths.join(node, "name.c9s"), stored.toByteArray())
        return if (folder) node else Paths.join(node, "contents.c9r")
    }

    override fun lock(dir: Dir, name: String): OutputStream = sealing(under.openOutput(placeFor(dir as At, name, folder = false)))

    override fun makeDir(dir: Dir, name: String) {
        val made = at(UUID.randomUUID().toString())
        makeReal(made.real)
        sealing(under.openOutput(Paths.join(made.real, "dirid.c9r"))).use { it.write(made.id.toByteArray()) }
        // The entry comes last, so that a stop half way leaves nothing that points nowhere.
        writeReal(Paths.join(placeFor(dir as At, name, folder = true), "dir.c9r"), made.id.toByteArray())
    }

    override fun relocate(from: Dir, item: Item, to: Dir, name: String): Boolean {
        to as At
        makeReal(to.real)
        val stored = nameIn(to, name)
        val long = stored.length > vault.longest
        val node = Paths.join(to.real, if (long) shorten(stored) else stored)
        val wasLong = item.node.endsWith(".c9s")
        if (item.isDir || (long && wasLong)) {
            if (!moveReal(item.node, node)) return false
            if (long) writeReal(Paths.join(node, "name.c9s"), stored.toByteArray())
            else if (wasLong) deleteReal(Paths.join(node, "name.c9s"))
            return true
        }
        if (long) {
            makeReal(node)
            writeReal(Paths.join(node, "name.c9s"), stored.toByteArray())
            if (!moveReal(item.content, Paths.join(node, "contents.c9r"))) { deleteReal(node); return false }
        } else {
            if (!moveReal(item.content, node)) return false
            if (wasLong) deleteReal(item.node)
        }
        return true
    }

    override fun remove(dir: Dir, item: Item) {
        val inside = ArrayList<String>()
        fun gather(folder: Dir) {
            for (child in items(folder)) if (child.isDir) gather(enter(folder, child))
            inside += folder.real
        }
        if (item.isDir) gather(enter(dir, item))
        // The entry goes first: what is left after a stop half way is out of sight rather than broken.
        deleteReal(item.node)
        for (real in inside) if (statReal(real) != null) deleteReal(real)
    }

    companion object {
        private const val MASTERKEY = "masterkey.cryptomator"
        private const val SETTINGS = "vault.cryptomator"
        private const val CHUNK = 32 * 1024
        private const val BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

        /** Makes the empty folder [folder] into a new vault, just as Cryptomator would. */
        fun create(under: FileSystem, folder: String, password: String) {
            val vault = Vault(randomBytes(32), randomBytes(32), gcm = true, longest = 220)
            val salt = randomBytes(8)
            val by = scrypt(password.toByteArray(), salt, 32768, 8, 1, 32)
            fun b64(b: ByteArray) = Base64.getEncoder().encodeToString(b)
            fun url(b: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(b)
            val key = buildJsonObject {
                put("version", 999); put("scryptSalt", b64(salt)); put("scryptCostParam", 32768); put("scryptBlockSize", 8)
                put("primaryMasterKey", b64(wrap(by, vault.lockKey))); put("hmacMasterKey", b64(wrap(by, vault.macKey))); put("versionMac", b64(versionMac(vault.macKey, 999)))
            }
            val head = buildJsonObject { put("kid", "masterkeyfile:$MASTERKEY"); put("typ", "JWT"); put("alg", "HS256") }
            val body = buildJsonObject { put("jti", UUID.randomUUID().toString()); put("format", 8); put("cipherCombo", "SIV_GCM"); put("shorteningThreshold", 220) }
            val said = url(head.toString().toByteArray()) + "." + url(body.toString().toByteArray())
            fun write(name: String, text: String) = under.openOutput(Paths.join(folder, name)).use { it.write(text.toByteArray()) }
            var real = folder
            for (part in realOf(vault, "/", "").trim('/').split('/')) { runBlocking { under.createDirectory(real, part) }; real = Paths.join(real, part) }
            sealing(vault, under.openOutput(Paths.join(real, "dirid.c9r"))).close()
            write(SETTINGS, said + "." + url(hmac("HmacSHA256", vault.lockKey + vault.macKey, said.toByteArray())))
            write(MASTERKEY, key.toString())
        }

        private fun realOf(vault: Vault, top: String, id: String): String {
            val hash = MessageDigest.getInstance("SHA-1").digest(vault.names.seal(id.toByteArray()))
            val name = StringBuilder()
            var bits = 0
            var held = 0
            for (b in hash) { held = (held shl 8) or (b.toInt() and 0xff); bits += 8; while (bits >= 5) { bits -= 5; name.append(BASE32[(held shr bits) and 31]) }; held = held and ((1 shl bits) - 1) }
            return Paths.join(Paths.join(Paths.join(top, "d"), name.substring(0, 2)), name.substring(2))
        }

        private fun sealing(v: Vault, target: OutputStream): OutputStream {
            val key = randomBytes(32)
            val inside = ByteArray(8) { -1 } + key
            val nonce = randomBytes(if (v.gcm) 12 else 16)
            val head = if (v.gcm) nonce + gcm(true, v.lockKey, nonce, inside, null) else (nonce + ctr(v.lockKey, nonce, inside)).let { it + hmac("HmacSHA256", v.macKey, it) }
            return BlockOutput(target, CHUNK, head, headerIfEmpty = true) { data, i ->
                val own = randomBytes(if (v.gcm) 12 else 16)
                if (v.gcm) own + gcm(true, key, own, data, i.bigEndian() + nonce)
                else (own + ctr(key, own, data)).let { it + hmac("HmacSHA256", v.macKey, nonce, i.bigEndian(), it) }
            }
        }

        private fun versionMac(key: ByteArray, version: Int) = hmac("HmacSHA256", key, ByteBuffer.allocate(4).putInt(version).array())
        private fun hmac(name: String, key: ByteArray, vararg data: ByteArray): ByteArray = Mac.getInstance(name).run { init(SecretKeySpec(key, name)); data.forEach(::update); doFinal() }
        private fun ctr(key: ByteArray, iv: ByteArray, data: ByteArray): ByteArray = Cipher.getInstance("AES/CTR/NoPadding").run { init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv)); doFinal(data) }
        private fun gcm(lock: Boolean, key: ByteArray, nonce: ByteArray, data: ByteArray, about: ByteArray?): ByteArray = try {
            Cipher.getInstance("AES/GCM/NoPadding").run { init(if (lock) Cipher.ENCRYPT_MODE else Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce)); about?.let(::updateAAD); doFinal(data) }
        } catch (_: javax.crypto.BadPaddingException) { throw Damaged() }
        private fun wrap(by: ByteArray, key: ByteArray) = org.bouncycastle.crypto.engines.AESWrapEngine().run { init(true, org.bouncycastle.crypto.params.KeyParameter(by)); wrap(key, 0, key.size) }
        private fun unwrap(by: ByteArray, key: ByteArray) = org.bouncycastle.crypto.engines.AESWrapEngine().run { init(false, org.bouncycastle.crypto.params.KeyParameter(by)); unwrap(key, 0, key.size) }
    }
}

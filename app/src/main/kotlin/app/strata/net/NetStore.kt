package app.strata.net

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Saved connections and sharing settings. They hold passwords, so the file is encrypted
 * with a key that lives in the phone's keystore and never leaves it.
 */
class NetStore(context: Context) {
    private val file = File(context.filesDir, "network.bin")
    private val _data = MutableStateFlow(load())
    val data: StateFlow<NetData> = _data.asStateFlow()

    val connections: List<NetConfig> get() = _data.value.connections

    /** Adds or replaces a connection and returns it as saved (its name may have been made unique). */
    fun save(config: NetConfig): NetConfig {
        update { it.with(config) }
        return connections.first { it.id == config.id }
    }

    fun remove(id: String) = update { it.without(id) }

    fun setHostKey(id: String, key: String) = update { data ->
        data.copy(connections = data.connections.map { if (it.id == id) it.copy(hostKey = key) else it })
    }

    /** A cloud service replaced a sign-in's refresh token. */
    fun setSecret(id: String, secret: String) = update { data ->
        data.copy(connections = data.connections.map { if (it.id == id) it.copy(password = secret) else it })
    }

    fun setShare(setup: ShareSetup) = update { it.copy(share = setup) }

    @Synchronized
    private fun update(change: (NetData) -> NetData) {
        val next = change(_data.value)
        if (next == _data.value) return
        _data.value = next
        try {
            val part = File(file.path + ".part")
            part.writeBytes(Vault.seal(next.encode().toByteArray()))
            if (!part.renameTo(file)) {
                file.delete()
                part.renameTo(file)
            }
        } catch (_: Exception) {
            // Still in memory for this run; the Network screen keeps working.
        }
    }

    private fun load(): NetData {
        val aside = File(file.path + ".unreadable")
        fun read(from: File): NetData? = if (!from.isFile) null else runCatching { NetData.decode(Vault.open(from.readBytes()).decodeToString()) }.getOrNull()
        // Android's key store now and then fails once and works the next moment.
        val got = read(file) ?: file.takeIf { it.isFile }?.let { Thread.sleep(150); read(it) }
        if (got != null) {
            aside.delete()
            return got
        }
        // The key is gone for good (for example after restoring a backup onto another phone), or only for now. The
        // file is kept aside instead of being written over by the next change, and tried again the next time.
        if (file.isFile) runCatching { file.copyTo(aside, overwrite = true); file.delete() }
        return read(aside) ?: NetData()
    }
}

/** AES-GCM with a key kept in the Android keystore. */
internal object Vault {
    private const val ALIAS = "strata-network"
    private const val STORE = "AndroidKeyStore"
    private const val TRANSFORM = "AES/GCM/NoPadding"

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(STORE).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE)
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    fun seal(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val iv = cipher.iv
        return byteArrayOf(iv.size.toByte()) + iv + cipher.doFinal(plain)
    }

    fun open(sealed: ByteArray): ByteArray {
        val ivSize = sealed[0].toInt()
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, sealed, 1, ivSize))
        return cipher.doFinal(sealed, 1 + ivSize, sealed.size - 1 - ivSize)
    }
}

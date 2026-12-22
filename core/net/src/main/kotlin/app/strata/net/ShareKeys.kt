package app.strata.net

import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.File
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.Date

/**
 * The keys the phone's own servers identify themselves with: made once, kept in the app's private
 * files, so a computer that has seen the phone before recognises it next time.
 */
object ShareKeys {
    const val STORE_PASSWORD = "strata-share"
    private const val ALIAS = "strata"

    /** The SSH host key in [file], made on first use. */
    @Synchronized
    fun sshKey(file: File): KeyPair {
        read(file)?.let { return it }
        val pair = newPair()
        file.parentFile?.mkdirs()
        val encoder = Base64.getEncoder()
        val part = File(file.path + ".part")
        part.writeText(encoder.encodeToString(pair.private.encoded) + "\n" + encoder.encodeToString(pair.public.encoded) + "\n")
        if (!part.renameTo(file)) {
            file.delete()
            part.renameTo(file)
        }
        return pair
    }

    private fun read(file: File): KeyPair? = try {
        val lines = file.readLines().filter { it.isNotBlank() }
        val decoder = Base64.getDecoder()
        val factory = KeyFactory.getInstance("RSA")
        KeyPair(
            factory.generatePublic(X509EncodedKeySpec(decoder.decode(lines[1]))),
            factory.generatePrivate(PKCS8EncodedKeySpec(decoder.decode(lines[0]))),
        )
    } catch (_: Exception) {
        null
    }

    /**
     * A key store holding the certificate FTPS shows, made on first use. The certificate is signed
     * by the phone itself, so programs ask once whether to trust it; [tlsPrint] is what to compare.
     */
    @Synchronized
    fun tlsStore(file: File): File {
        if (certificate(file) != null) return file
        val pair = newPair()
        val name = X500Name("CN=Strata on this phone")
        val from = Date(System.currentTimeMillis() - DAY)
        val until = Date(System.currentTimeMillis() + 3650 * DAY)
        val builder = JcaX509v3CertificateBuilder(name, BigInteger(64, SecureRandom()).abs().add(BigInteger.ONE), from, until, name, pair.public)
        val signed = builder.build(JcaContentSignerBuilder("SHA256withRSA").build(pair.private))
        val cert = JcaX509CertificateConverter().getCertificate(signed)
        val store = KeyStore.getInstance("PKCS12")
        store.load(null, null)
        store.setKeyEntry(ALIAS, pair.private, STORE_PASSWORD.toCharArray(), arrayOf(cert))
        file.parentFile?.mkdirs()
        val part = File(file.path + ".part")
        part.outputStream().use { store.store(it, STORE_PASSWORD.toCharArray()) }
        if (!part.renameTo(file)) {
            file.delete()
            part.renameTo(file)
        }
        return file
    }

    private fun certificate(file: File): X509Certificate? = try {
        if (!file.isFile) {
            null
        } else {
            val store = KeyStore.getInstance("PKCS12")
            file.inputStream().use { store.load(it, STORE_PASSWORD.toCharArray()) }
            store.getCertificate(ALIAS) as? X509Certificate
        }
    } catch (_: Exception) {
        null
    }

    /** The certificate's SHA-256 fingerprint as programs show it, or null before one is made. */
    fun tlsPrint(file: File): String? = certificate(file)?.let { cert ->
        MessageDigest.getInstance("SHA-256").digest(cert.encoded).joinToString(":") { "%02X".format(it) }
    }

    /** The SSH key's fingerprint the way ssh and SFTP programs show it. */
    fun sshPrint(pair: KeyPair): String {
        val key = pair.public as java.security.interfaces.RSAPublicKey
        val out = java.io.ByteArrayOutputStream()
        fun put(bytes: ByteArray) {
            out.write(byteArrayOf((bytes.size ushr 24).toByte(), (bytes.size ushr 16).toByte(), (bytes.size ushr 8).toByte(), bytes.size.toByte()))
            out.write(bytes)
        }
        put("ssh-rsa".toByteArray())
        put(key.publicExponent.toByteArray())
        put(key.modulus.toByteArray())
        val digest = MessageDigest.getInstance("SHA-256").digest(out.toByteArray())
        return "SHA256:" + Base64.getEncoder().withoutPadding().encodeToString(digest)
    }

    private fun newPair(): KeyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(3072) }.generateKeyPair()

    private const val DAY = 24L * 60 * 60 * 1000
}

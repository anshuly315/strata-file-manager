package app.strata.signing

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.sun.security.x509.AlgorithmId
import android.sun.security.x509.CertificateAlgorithmId
import android.sun.security.x509.CertificateExtensions
import android.sun.security.x509.CertificateIssuerName
import android.sun.security.x509.CertificateSerialNumber
import android.sun.security.x509.CertificateSubjectName
import android.sun.security.x509.CertificateValidity
import android.sun.security.x509.CertificateVersion
import android.sun.security.x509.CertificateX509Key
import android.sun.security.x509.KeyIdentifier
import android.sun.security.x509.SubjectKeyIdentifierExtension
import android.sun.security.x509.X500Name
import android.sun.security.x509.X509CertImpl
import android.sun.security.x509.X509CertInfo
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.android.apksig.ApkSigner
import com.android.apksig.ApkVerifier
import java.io.ByteArrayInputStream
import java.io.File
import java.io.OutputStream
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.interfaces.RSAKey
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** A signing key Strata keeps, as the key manager lists it. */
class SigningKey(
    val id: String,
    val name: String,
    /** Who the certificate names, such as "CN=Ansh, O=Home". */
    val subject: String,
    /** SHA-256 of the certificate, as Android and the Play Store show it. */
    val sha256: String,
    val validUntil: Long,
    val algorithm: String,
    val bits: Int,
)

/** What apksig found when checking an APK's signature. */
class SignatureCheck(
    val verified: Boolean,
    val schemes: List<String>,
    val signers: List<X509Certificate>,
    val errors: List<String>,
    val warnings: List<String>,
)

/**
 * Strata's own signing keys, kept in one PKCS#12 file in its private storage. That file's password is
 * random and sealed by a key in the phone's secure hardware, so a copy of the file alone can't be
 * opened. Keys leave only when the person exports one with a password of their own.
 */
object SigningKeys {
    private const val PREFS = "signing"
    private const val SEAL = "strata-signing-seal"
    private const val FILE = "signing/keys.p12"
    private const val SIGNATURE = "SHA256withRSA"

    var keys by mutableStateOf(listOf<SigningKey>())
        private set

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun file(context: Context) = File(context.filesDir, FILE)

    // ---- The sealed password ----

    private fun sealKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(SEAL, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(SEAL, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private fun password(context: Context): CharArray {
        val p = prefs(context)
        val sealed = p.getString("sealed", null)
        val iv = p.getString("iv", null)
        if (sealed != null && iv != null) {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, sealKey(), GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
            return String(cipher.doFinal(Base64.decode(sealed, Base64.NO_WRAP)), Charsets.UTF_8).toCharArray()
        }
        val fresh = ByteArray(32).also { SecureRandom().nextBytes(it) }.let { Base64.encodeToString(it, Base64.NO_WRAP) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, sealKey()) }
        val out = cipher.doFinal(fresh.toByteArray(Charsets.UTF_8))
        p.edit()
            .putString("sealed", Base64.encodeToString(out, Base64.NO_WRAP))
            .putString("iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .commit()
        return fresh.toCharArray()
    }

    private fun open(context: Context): KeyStore {
        val ks = KeyStore.getInstance("PKCS12")
        val f = file(context)
        if (f.exists()) f.inputStream().use { ks.load(it, password(context)) } else ks.load(null, null)
        return ks
    }

    private fun save(context: Context, ks: KeyStore) {
        val f = file(context)
        f.parentFile?.mkdirs()
        // Written beside, then moved over, so a crash never leaves half a key file.
        val part = File(f.path + ".part")
        part.outputStream().use { ks.store(it, password(context)) }
        if (!part.renameTo(f)) { f.delete(); part.renameTo(f) }
    }

    // ---- Listing ----

    fun load(context: Context) {
        keys = runCatching {
            val ks = open(context)
            ks.aliases().toList().mapNotNull { alias ->
                val cert = ks.getCertificate(alias) as? X509Certificate ?: return@mapNotNull null
                describe(alias, prefs(context).getString("name.$alias", null) ?: alias, cert)
            }.sortedBy { it.name.lowercase() }
        }.getOrDefault(emptyList())
    }

    private fun describe(id: String, name: String, cert: X509Certificate) = SigningKey(
        id = id,
        name = name,
        subject = cert.subjectX500Principal.name,
        sha256 = fingerprint(cert),
        validUntil = cert.notAfter.time,
        algorithm = cert.publicKey.algorithm,
        bits = (cert.publicKey as? RSAKey)?.modulus?.bitLength() ?: 0,
    )

    fun fingerprint(cert: X509Certificate): String =
        MessageDigest.getInstance("SHA-256").digest(cert.encoded).joinToString(":") { "%02X".format(it) }

    private fun newId() = ByteArray(8).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }

    private fun add(context: Context, name: String, key: PrivateKey, chain: List<X509Certificate>): String {
        val id = newId()
        val ks = open(context)
        ks.setKeyEntry(id, key, password(context), chain.toTypedArray())
        save(context, ks)
        prefs(context).edit().putString("name.$id", name.trim().ifEmpty { "Key" }).apply()
        load(context)
        return id
    }

    // ---- Making, bringing in, taking out ----

    /** Escapes a value for a certificate name (commas, plus signs and the like). */
    private fun escape(value: String) = value.trim().replace(Regex("([\\\\,+\"<>;=#])"), "\\\\$1")

    /** Makes a new RSA key with a certificate that names [commonName] (and [organisation]). */
    fun generate(context: Context, name: String, commonName: String, organisation: String, years: Int, bits: Int = 4096): String {
        val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(bits, SecureRandom()) }.generateKeyPair()
        val dn = buildList {
            add("CN=" + escape(commonName.ifBlank { name }))
            if (organisation.isNotBlank()) add("O=" + escape(organisation))
        }.joinToString(", ")
        val subject = X500Name(dn)
        val from = Date()
        val until = Date(from.time + years * 365L * 24 * 3600 * 1000)
        val extensions = CertificateExtensions()
        extensions.set("SubjectKeyIdentifier", SubjectKeyIdentifierExtension(KeyIdentifier(pair.public).identifier))
        val info = X509CertInfo()
        info.set("version", CertificateVersion(2))
        info.set("serialNumber", CertificateSerialNumber(BigInteger(63, SecureRandom())))
        info.set("algorithmID", CertificateAlgorithmId(AlgorithmId.get(SIGNATURE)))
        info.set("subject", CertificateSubjectName(subject))
        info.set("key", CertificateX509Key(pair.public))
        info.set("validity", CertificateValidity(from, until))
        info.set("issuer", CertificateIssuerName(subject))
        info.set("extensions", extensions)
        val made = X509CertImpl(info).apply { sign(pair.private, SIGNATURE) }
        // Through the standard factory, so apksig gets an ordinary certificate object.
        val cert = CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(made.encoded)) as X509Certificate
        return add(context, name, pair.private, listOf(cert))
    }

    /**
     * Brings in every key from a keystore file (.p12, .pfx, .bks, or a .jks saved as PKCS#12).
     * [keyPassword] is only needed when a key has a password of its own. Returns how many came in.
     */
    fun importKeystore(context: Context, bytes: ByteArray, storePassword: CharArray, keyPassword: CharArray?, name: String): Int {
        val source = listOf("PKCS12", "BKS").firstNotNullOfOrNull { type ->
            runCatching { KeyStore.getInstance(type).apply { load(ByteArrayInputStream(bytes), storePassword) } }.getOrNull()
        } ?: throw IllegalArgumentException(
            "Couldn't open it. Check the password. A Java .jks file must first be converted to PKCS#12 (keytool -importkeystore).",
        )
        var count = 0
        val aliases = source.aliases().toList().filter { source.isKeyEntry(it) }
        for (alias in aliases) {
            val key = (runCatching { source.getKey(alias, keyPassword ?: storePassword) }.getOrNull()
                ?: runCatching { source.getKey(alias, storePassword) }.getOrNull()) as? PrivateKey
                ?: throw IllegalArgumentException("The key \"$alias\" has a password of its own: enter it as the key password")
            val chain = source.getCertificateChain(alias)?.map { it as X509Certificate }.orEmpty()
            if (chain.isEmpty()) continue
            add(context, if (aliases.size == 1) name else "$name ($alias)", key, chain)
            count++
        }
        if (count == 0) throw IllegalArgumentException("There are no signing keys in this file")
        return count
    }

    /** Brings in a key kept as two files, as Android's own test keys are: a .pk8 key and a .pem or .der certificate. */
    fun importPair(context: Context, pk8: ByteArray, certificate: ByteArray, name: String) {
        val spec = PKCS8EncodedKeySpec(pk8)
        val key = listOf("RSA", "EC", "DSA").firstNotNullOfOrNull { runCatching { KeyFactory.getInstance(it).generatePrivate(spec) }.getOrNull() }
            ?: throw IllegalArgumentException("The .pk8 file isn't a key Strata can read (it must not have a password)")
        val certs = CertificateFactory.getInstance("X.509").generateCertificates(ByteArrayInputStream(certificate)).map { it as X509Certificate }
        if (certs.isEmpty()) throw IllegalArgumentException("The certificate file has no certificate in it")
        add(context, name, key, certs)
    }

    /** Writes one key as a PKCS#12 file protected by [password], for keeping safe or using elsewhere. */
    fun export(context: Context, id: String, password: CharArray, out: OutputStream) {
        val (key, chain) = signer(context, id)
        val ks = KeyStore.getInstance("PKCS12").apply { load(null, null) }
        val alias = keys.firstOrNull { it.id == id }?.name?.lowercase()?.replace(Regex("[^a-z0-9_-]+"), "_")?.ifEmpty { "key" } ?: "key"
        ks.setKeyEntry(alias, key, password, chain.toTypedArray())
        ks.store(out, password)
    }

    fun rename(context: Context, id: String, name: String) {
        prefs(context).edit().putString("name.$id", name.trim().ifEmpty { "Key" }).apply()
        load(context)
    }

    fun delete(context: Context, id: String) {
        val ks = open(context)
        ks.deleteEntry(id)
        save(context, ks)
        prefs(context).edit().remove("name.$id").apply()
        load(context)
    }

    fun signer(context: Context, id: String): Pair<PrivateKey, List<X509Certificate>> {
        val ks = open(context)
        val key = ks.getKey(id, password(context)) as? PrivateKey ?: throw IllegalStateException("That key is gone")
        val chain = ks.getCertificateChain(id).map { it as X509Certificate }
        return key to chain
    }

    // ---- Signing and checking ----

    /** Signs [input] into [output] with the key [id], using the chosen schemes. */
    fun sign(context: Context, id: String, input: File, output: File, v1: Boolean, v2: Boolean, v3: Boolean) {
        val (key, chain) = signer(context, id)
        val config = ApkSigner.SignerConfig.Builder("CERT", key, chain).build()
        val part = File(output.path + ".part")
        try {
            ApkSigner.Builder(listOf(config))
                .setInputApk(input)
                .setOutputApk(part)
                .setV1SigningEnabled(v1)
                .setV2SigningEnabled(v2)
                .setV3SigningEnabled(v3)
                .setCreatedBy("Strata")
                .build()
                .sign()
            output.delete()
            if (!part.renameTo(output)) { part.copyTo(output, overwrite = true); part.delete() }
        } finally {
            part.delete()
        }
    }

    /** Checks an APK's signatures the way Android does when installing it. */
    fun check(file: File): SignatureCheck {
        val result = ApkVerifier.Builder(file).build().verify()
        val schemes = buildList {
            if (result.isVerifiedUsingV1Scheme) add("v1 (JAR)")
            if (result.isVerifiedUsingV2Scheme) add("v2")
            if (result.isVerifiedUsingV3Scheme) add("v3")
            if (result.isVerifiedUsingV31Scheme) add("v3.1")
            if (result.isVerifiedUsingV4Scheme) add("v4")
        }
        return SignatureCheck(
            verified = result.isVerified,
            schemes = schemes,
            signers = result.signerCertificates.orEmpty(),
            errors = result.allErrors.map { it.toString() },
            warnings = result.warnings.map { it.toString() } + result.v1SchemeSigners.flatMap { s -> s.warnings.map { it.toString() } },
        )
    }
}

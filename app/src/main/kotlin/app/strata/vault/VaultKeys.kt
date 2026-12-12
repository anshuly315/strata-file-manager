package app.strata.vault

import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Keeps the vault's password locked by a key in the phone's secure hardware that only works after a fingerprint
 * (or face, where the phone counts it as strong). The password itself never leaves the phone and is never stored in
 * the clear. Uses Android's own fingerprint prompt (Android 9 and later).
 */
object VaultKeys {
    private const val KEY = "strata-vault-fingerprint"
    private const val PREFS = "vault"
    private const val SEALED = "sealed"
    private const val IV = "iv"

    /** True when this phone has a fingerprint (or strong face unlock) set up. */
    fun canUse(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val manager = context.getSystemService(BiometricManager::class.java) ?: return false
            manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val manager = context.getSystemService(BiometricManager::class.java) ?: return false
            @Suppress("DEPRECATION")
            manager.canAuthenticate() == BiometricManager.BIOMETRIC_SUCCESS
        } else {
            context.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_FINGERPRINT)
        }
    }

    /** True when the password has been sealed for fingerprint unlock. */
    fun isOn(context: Context): Boolean = prefs(context).contains(SEALED)

    fun turnOff(context: Context) {
        prefs(context).edit().clear().apply()
        runCatching { keyStore().deleteEntry(KEY) }
    }

    /** Asks for a fingerprint and seals [password] with it, so later a fingerprint opens the vault. */
    fun turnOn(context: Context, password: String, onDone: (String?) -> Unit) {
        val cipher = try {
            Cipher.getInstance(TRANSFORM).apply { init(Cipher.ENCRYPT_MODE, newKey()) }
        } catch (e: Exception) {
            return onDone("This phone's secure storage said no: ${e.message}")
        }
        prompt(context, "Use your fingerprint for the vault", cipher) { ready, problem ->
            if (ready == null) return@prompt onDone(problem)
            try {
                val sealed = ready.doFinal(password.toByteArray(Charsets.UTF_8))
                prefs(context).edit()
                    .putString(SEALED, Base64.encodeToString(sealed, Base64.NO_WRAP))
                    .putString(IV, Base64.encodeToString(ready.iv, Base64.NO_WRAP))
                    .apply()
                onDone(null)
            } catch (e: Exception) {
                onDone("Couldn't keep the password: ${e.message}")
            }
        }
    }

    /** Asks for a fingerprint and gives back the vault's password, or null and why not. */
    fun unlock(context: Context, onDone: (password: String?, problem: String?) -> Unit) {
        val p = prefs(context)
        val sealed = p.getString(SEALED, null)?.let { Base64.decode(it, Base64.NO_WRAP) }
        val iv = p.getString(IV, null)?.let { Base64.decode(it, Base64.NO_WRAP) }
        if (sealed == null || iv == null) return onDone(null, "Fingerprint unlock isn't set up")
        val cipher = try {
            val key = keyStore().getKey(KEY, null) as? SecretKey ?: throw KeyPermanentlyInvalidatedException()
            Cipher.getInstance(TRANSFORM).apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv)) }
        } catch (_: KeyPermanentlyInvalidatedException) {
            // A fingerprint was added or removed since: the phone throws the key away. The password still works.
            turnOff(context)
            return onDone(null, "The fingerprints on this phone changed, so use the password once and turn fingerprint unlock on again.")
        } catch (e: Exception) {
            return onDone(null, "This phone's secure storage said no: ${e.message}")
        }
        prompt(context, "Open the vault", cipher) { ready, problem ->
            if (ready == null) return@prompt onDone(null, problem)
            try {
                onDone(String(ready.doFinal(sealed), Charsets.UTF_8), null)
            } catch (e: Exception) {
                onDone(null, "Couldn't read the kept password: ${e.message}")
            }
        }
    }

    private fun prompt(context: Context, title: String, cipher: Cipher, onDone: (Cipher?, String?) -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return onDone(null, "Fingerprint unlock needs Android 9 or later")
        val executor = context.mainExecutor
        val builder = BiometricPrompt.Builder(context)
            .setTitle(title)
            .setSubtitle("Strata vault")
            .setNegativeButton("Use password", executor) { _, _ -> onDone(null, null) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) builder.setConfirmationRequired(false)
        builder.build().authenticate(
            BiometricPrompt.CryptoObject(cipher),
            CancellationSignal(),
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onDone(result.cryptoObject?.cipher, null)
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    val cancelled = errorCode == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED || errorCode == BiometricPrompt.BIOMETRIC_ERROR_CANCELED
                    onDone(null, if (cancelled) null else errString.toString())
                }
            },
        )
    }

    private const val TRANSFORM = "AES/GCM/NoPadding"

    private fun keyStore(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun newKey(): SecretKey {
        runCatching { keyStore().deleteEntry(KEY) }
        val spec = KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)
            .apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
                }
            }
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(spec) }.generateKey()
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

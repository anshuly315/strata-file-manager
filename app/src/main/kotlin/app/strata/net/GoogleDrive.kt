package app.strata.net

import android.content.Context
import android.content.pm.PackageManager
import app.strata.vfs.FileSystemException
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Google Drive sign-in through Google Play services on the phone. Google only lets Strata in once its owner has
 * registered it (an Android client for dev.anshul.strata and the signing key's SHA-1 in a Google Cloud project with
 * the Drive API on; see docs/BUILDING.md). Access tokens last about an hour; one is kept and fetched again when it runs out.
 */
object GoogleDrive {
    /** Everything in the account's Drive, as a file manager needs. */
    const val SCOPE = "https://www.googleapis.com/auth/drive"

    private var token: String? = null
    private var since = 0L

    fun request(): AuthorizationRequest = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(SCOPE))).build()

    /** Keeps a token got from the sign-in screen. */
    @Synchronized
    fun remember(fresh: String) {
        token = fresh
        since = System.currentTimeMillis()
    }

    /** A current access token. Blocks, so never on the main thread. */
    @Synchronized
    fun token(context: Context): String {
        token?.takeIf { System.currentTimeMillis() - since < 45 * 60_000L }?.let { return it }
        val result = try {
            Tasks.await(Identity.getAuthorizationClient(context).authorize(request()), 30, TimeUnit.SECONDS)
        } catch (e: Exception) {
            throw FileSystemException(explain(context, e.cause ?: e), e)
        }
        if (result.hasResolution()) throw FileSystemException("Sign in to Google Drive again: open Network and tap Google Drive")
        val fresh = result.accessToken ?: throw FileSystemException("Google didn't give Strata access to Drive")
        remember(fresh)
        return fresh
    }

    /** Drive turned [old] down: forget it here and in Google's own store, so the next one is new. */
    fun rejected(context: Context, old: String) {
        synchronized(this) { if (token == old) token = null }
        runCatching {
            Tasks.await(Identity.getAuthorizationClient(context).clearToken(ClearTokenRequest.builder().setToken(old).build()), 10, TimeUnit.SECONDS)
        }
    }

    /** Plain words for a failed sign-in, including the usual set-up mistake. */
    fun explain(context: Context, e: Throwable): String {
        val code = (e as? ApiException)?.statusCode
        return when (code) {
            CommonStatusCodes.DEVELOPER_ERROR -> unknownToGoogle(context.packageName, signedWith(context))
            CommonStatusCodes.NETWORK_ERROR -> "No connection to Google. Check the internet and try again."
            CommonStatusCodes.CANCELED -> "Signing in was cancelled"
            else -> e.message?.takeIf { it.isNotBlank() } ?: "Google sign-in didn't work"
        }
    }

    /**
     * What to register when Google turns this copy of Strata away. It is read from the installed app, as every build may
     * be signed with another key. A build whose key was handed over from an older one has both, newest first: Android
     * shows apps that ask the old way the oldest key, so Google may know Strata by either.
     */
    internal fun unknownToGoogle(packageName: String, sha1: List<String>): String =
        "Google doesn't know this copy of Strata yet. In Google Cloud, turn on the Drive API and add an Android client for " +
            "the package $packageName with " + when (sha1.size) {
                0 -> "the SHA-1 of the key it is signed with."
                1 -> "the SHA-1 ${sha1[0]}."
                else -> "the SHA-1 ${sha1[0]}, and another with ${sha1.drop(1).joinToString(" and ")}."
            }

    /** The SHA-1 fingerprints of the keys this copy of Strata was signed with, newest first. */
    private fun signedWith(context: Context): List<String> = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo
        // Oldest first, and the one in use last.
        info?.signingCertificateHistory.orEmpty().reversed().map { fingerprint(it.toByteArray()) }
    }.getOrDefault(emptyList())

    internal fun fingerprint(certificate: ByteArray): String =
        MessageDigest.getInstance("SHA-1").digest(certificate).joinToString(":") { "%02X".format(it) }
}

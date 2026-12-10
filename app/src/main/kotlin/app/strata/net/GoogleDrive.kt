package app.strata.net

import android.content.Context
import app.strata.vfs.FileSystemException
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import java.util.concurrent.TimeUnit

/**
 * Google Drive sign-in through Google Play services on the phone. Google only lets Strata in once its owner has
 * registered it (an Android client for dev.anshul.strata and the signing key's SHA-1 in a Google Cloud project with
 * the Drive API on). Access tokens last about an hour; one is kept and fetched again when it runs out.
 */
object GoogleDrive {
    /** Everything in the account's Drive, as a file manager needs. */
    const val SCOPE = "https://www.googleapis.com/auth/drive"

    /** The signing key's fingerprint, to name in Google Cloud. All Strata builds use the repository's key. */
    const val SHA1 = "3E:38:AD:25:97:C3:A6:35:2F:59:F6:3C:34:FC:83:93:F5:5F:C9:A4"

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
            throw FileSystemException(explain(e.cause ?: e), e)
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
    fun explain(e: Throwable): String {
        val code = (e as? ApiException)?.statusCode
        return when (code) {
            CommonStatusCodes.DEVELOPER_ERROR ->
                "Google doesn't know Strata yet. In Google Cloud, the Android client needs the package dev.anshul.strata and the SHA-1 $SHA1, and the Drive API must be on."
            CommonStatusCodes.NETWORK_ERROR -> "No connection to Google. Check the internet and try again."
            CommonStatusCodes.CANCELED -> "Signing in was cancelled"
            else -> e.message?.takeIf { it.isNotBlank() } ?: "Google sign-in didn't work"
        }
    }
}

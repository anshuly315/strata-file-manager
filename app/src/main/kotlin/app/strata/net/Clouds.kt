package app.strata.net

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import app.strata.vfs.FileSystemException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.concurrent.thread
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Google Drive, Dropbox and OneDrive: signing in on the service's own page in the browser, and keeping each saved sign-in's
 * tokens fresh. Each service only lets Strata in once its owner has registered it there; the ids below are those
 * registrations. They are not secrets: apps without a server sign in with PKCE instead. For Google Drive each person
 * brings a [GoogleKey] of their own, kept with the connection.
 */
object Clouds {
    /** The app key of "Strata File Manager" in Dropbox's App Console (redirect http://localhost:53682/, files and account scopes). */
    const val DROPBOX_KEY = "f1jcqih2kujdiqe"

    /** The application (client) id of "Strata" in Microsoft Entra (any directory + personal accounts; public client, redirect http://localhost:53682/). */
    const val ONEDRIVE_CLIENT = "1cc4c5eb-681a-421e-a8a7-ad1bbf023237"

    fun ready(kind: NetKind): Boolean = when (kind) {
        NetKind.DROPBOX -> DROPBOX_KEY.isNotEmpty()
        NetKind.ONEDRIVE -> ONEDRIVE_CLIENT.isNotEmpty()
        else -> false
    }

    private fun app(config: NetConfig): OAuthApp =
        if (config.kind == NetKind.GDRIVE) googleApp(GoogleKey.of(config) ?: throw FileSystemException(NEEDS_KEY)) else app(config.kind)

    /** A Drive saved by a version that signed in through Google's own library, before 27 December 2026. */
    const val NEEDS_KEY = "Google Drive now needs a key of your own. Open Network and tap Add Google Drive: the steps are there"

    private fun app(kind: NetKind): OAuthApp = when (kind) {
        NetKind.DROPBOX -> dropboxApp(DROPBOX_KEY)
        NetKind.ONEDRIVE -> oneDriveApp(ONEDRIVE_CLIENT)
        else -> error("$kind isn't signed in through the browser")
    }

    private val keepers = HashMap<String, TokenKeeper>()

    /** The token keeper for a saved connection; a refresh token the service replaces is saved straight away. */
    fun keeper(config: NetConfig, store: () -> NetStore?): TokenKeeper = synchronized(keepers) {
        keepers.getOrPut(config.id) {
            TokenKeeper(app(config), config.password, onNewRefresh = { store()?.setSecret(config.id, it) })
        }
    }

    fun forget(configId: String) {
        synchronized(keepers) { keepers.remove(configId) }
    }

    fun open(config: NetConfig, store: () -> NetStore?): RemoteFileSystem {
        val keeper = keeper(config, store)
        return when (config.kind) {
            NetKind.GDRIVE -> DriveFileSystem(config, token = keeper::get, onRejected = keeper::rejected)
            NetKind.DROPBOX -> DropboxFileSystem(config, token = keeper::get, onRejected = keeper::rejected)
            NetKind.ONEDRIVE -> OneDriveFileSystem(config, token = keeper::get, onRejected = keeper::rejected)
            else -> error("${config.kind} isn't a browser sign-in")
        }
    }

    /** The shared drives of a saved Google account: id and name. */
    suspend fun sharedDrives(account: NetConfig): List<Pair<String, String>> {
        val fs = open(account) { Net.store } as DriveFileSystem
        return try { fs.sharedDrives() } finally { fs.close() }
    }

    /**
     * Signs in to [kind] in the browser and returns the new connection, not yet saved. Waits up to ten minutes
     * for the browser to come back; cancelling the coroutine stops the wait. Google Drive needs the person's [google] key.
     */
    suspend fun signIn(context: Context, kind: NetKind, taken: Set<String>, google: GoogleKey? = null): NetConfig {
        if (google == null && !ready(kind)) throw FileSystemException("${kind.label} isn't set up in this build of Strata yet")
        val app = if (google != null) googleApp(google) else app(kind)
        val receiver = withContext(Dispatchers.IO) { LoopbackReceiver() }
        try {
            val attempt = app.begin(receiver.redirect)
            withContext(Dispatchers.Main) {
                SignInService.start(context, kind.label)
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(attempt.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (_: ActivityNotFoundException) {
                    throw FileSystemException("There's no browser on this phone to sign in with")
                }
            }
            val code = suspendCancellableCoroutine { waiting ->
                val worker = thread(name = "sign-in-wait", isDaemon = true) {
                    try {
                        waiting.resume(receiver.await(attempt, kind.label))
                    } catch (e: Exception) {
                        if (waiting.isActive) waiting.resumeWithException(e)
                    }
                }
                waiting.invokeOnCancellation {
                    receiver.close()
                    worker.interrupt()
                }
            }
            return withContext(Dispatchers.IO) {
                val tokens = app.exchange(attempt, code)
                val refresh = tokens.refresh ?: throw FileSystemException("${kind.label} didn't let Strata stay signed in")
                val probe = NetConfig(id = UUID.randomUUID().toString(), name = kind.label, kind = kind, host = "", password = refresh, domain = google?.id.orEmpty(), privateKey = google?.secret.orEmpty())
                val fs = when (kind) {
                    NetKind.GDRIVE -> DriveFileSystem(probe, token = { tokens.access })
                    NetKind.DROPBOX -> DropboxFileSystem(probe, token = { tokens.access })
                    else -> OneDriveFileSystem(probe, token = { tokens.access })
                }
                val account = try {
                    when (fs) {
                        is DriveFileSystem -> fs.account()
                        is DropboxFileSystem -> fs.account()
                        is OneDriveFileSystem -> fs.account()
                        else -> ""
                    }
                } finally {
                    fs.close()
                }
                var name = kind.label
                var n = 2
                while (name in taken) name = "${kind.label} (${n++})"
                val config = probe.copy(name = name, user = account)
                // The first access token is good for an hour; no need to refresh at once.
                keeper(config) { null }.seed(tokens.access, tokens.expiresInSeconds)
                config
            }
        } finally {
            receiver.close()
            SignInService.stop(context)
        }
    }
}

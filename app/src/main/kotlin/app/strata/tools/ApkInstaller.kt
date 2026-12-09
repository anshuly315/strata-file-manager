package app.strata.tools

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import androidx.core.content.IntentCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

sealed interface InstallState {
    data object Idle : InstallState
    data class Working(val text: String) : InstallState
    data object Done : InstallState
    data class Failed(val reason: String) : InstallState
}

/**
 * Installs an app through Android's own installer session, which also takes apps that come as
 * several APK files. Android still shows its confirmation; Strata only hands the files over.
 */
object ApkInstaller {
    private val _state = MutableStateFlow<InstallState>(InstallState.Idle)
    val state: StateFlow<InstallState> = _state.asStateFlow()

    fun reset() {
        _state.value = InstallState.Idle
    }

    suspend fun install(context: Context, files: List<File>) {
        _state.value = InstallState.Working("Handing the app to Android…")
        try {
            withContext(Dispatchers.IO) {
                val installer = context.packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
                params.setSize(files.sumOf { it.length() })
                val id = installer.createSession(params)
                installer.openSession(id).use { session ->
                    for ((index, file) in files.withIndex()) {
                        session.openWrite("part$index.apk", 0, file.length()).use { out ->
                            file.inputStream().use { it.copyTo(out, 256 * 1024) }
                            session.fsync(out)
                        }
                    }
                    val intent = Intent(context, InstallReceiver::class.java).setAction(ACTION)
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                        (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
                    session.commit(PendingIntent.getBroadcast(context, id, intent, flags).intentSender)
                }
            }
            if (_state.value is InstallState.Working) _state.value = InstallState.Working("Waiting for Android to finish…")
        } catch (e: Exception) {
            _state.value = InstallState.Failed(e.message ?: "The installer refused the file")
        }
    }

    internal fun report(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                // Android wants to ask the person first: show its question.
                val ask = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                if (ask != null) {
                    try {
                        context.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        _state.value = InstallState.Working("Answer Android's question to go on")
                    } catch (e: Exception) {
                        _state.value = InstallState.Failed("Android's install question couldn't be shown")
                    }
                }
            }
            PackageInstaller.STATUS_SUCCESS -> _state.value = InstallState.Done
            PackageInstaller.STATUS_FAILURE_ABORTED -> _state.value = InstallState.Failed("The install was cancelled")
            else -> _state.value = InstallState.Failed(
                reason(intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)),
            )
        }
    }

    /** Android's reasons are codes; the common ones in plain words. */
    private fun reason(message: String?): String {
        val m = message.orEmpty()
        return when {
            "VERSION_DOWNGRADE" in m -> "A newer version is already installed. Android doesn't install an older one over it."
            "UPDATE_INCOMPATIBLE" in m || "signatures do not match" in m ->
                "The installed app was signed by someone else. Remove it first, then install this one."
            "INSUFFICIENT_STORAGE" in m -> "There isn't enough free space."
            "OLDER_SDK" in m -> "This app needs a newer Android than this phone has."
            "NO_MATCHING_ABIS" in m -> "This app is built for a different kind of processor."
            "MISSING_SPLIT" in m -> "Part of this app is missing: it needs all of its APK files."
            m.isEmpty() -> "Android didn't say why the install failed"
            else -> m
        }
    }

    private const val ACTION = "app.strata.INSTALL_STATUS"
}

class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = ApkInstaller.report(context, intent)
}

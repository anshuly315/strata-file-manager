package app.strata.settings

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.strata.skin.DialogClockColour
import app.strata.skin.LocalSkin
import app.strata.skin.SkinButton

/** How long Strata may stay in the background before it asks to be unlocked again. */
enum class LockDelay(val label: String, val millis: Long) {
    NOW("Straight away", 0),
    MINUTE("After 1 minute", 60_000),
    FIVE("After 5 minutes", 5 * 60_000),
}

/**
 * App lock, as Refile has it: Strata asks for the phone's own fingerprint, face or screen lock when it
 * opens, and again after it has been away longer than the chosen delay. It never sees or keeps the
 * PIN; Android checks it. Or it asks for a PIN of its own (see [PinLock]), for a phone whose PIN others know.
 */
object AppLock {
    private const val REQUEST = 4711

    var enabled by mutableStateOf(false)
        private set
    var delay by mutableStateOf(LockDelay.NOW)
        private set
    /** True when Strata's own PIN opens it instead of the phone's lock. */
    var ownPin by mutableStateOf(false)
        private set
    /** True while the lock screen covers the app. */
    var locked by mutableStateOf(false)
        private set
    /** When Strata last went to the background, or 0 before it has. */
    private var leftAt = 0L
    private var pending: ((Boolean) -> Unit)? = null

    private fun prefs(context: Context) = context.getSharedPreferences(AppSettings.PREFS, Context.MODE_PRIVATE)

    fun load(context: Context) {
        val p = prefs(context)
        ownPin = PinLock.isSet(context)
        enabled = p.getBoolean("appLock", false)
        delay = runCatching { LockDelay.valueOf(p.getString("lockDelay", null) ?: "NOW") }.getOrDefault(LockDelay.NOW)
    }

    /** True if the phone has a screen lock, which app lock relies on. */
    fun canLock(context: Context): Boolean =
        (context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).isDeviceSecure

    fun setDelay(context: Context, value: LockDelay) { delay = value; prefs(context).edit().putString("lockDelay", value.name).apply() }

    /** Turns the lock on or off, after the person proves they can unlock the phone. */
    fun setEnabled(activity: Activity, on: Boolean, onDone: (String) -> Unit) {
        if (!canLock(activity)) {
            if (on) onDone("Set up a screen lock on this phone first") else { keep(activity, false); onDone("App lock is off") }
            return
        }
        authenticate(activity, if (on) "Confirm to turn on app lock" else "Confirm to turn off app lock") { ok ->
            if (ok) {
                keep(activity, on)
                onDone(if (on) "App lock is on" else "App lock is off")
            }
        }
    }

    /** Sets Strata's own PIN and turns the lock on. Whoever calls this has proved they may. */
    fun usePin(activity: Activity, pin: String) { PinLock.set(activity, pin); ownPin = true; keep(activity, true) }

    /** Back to the phone's lock, or no lock at all. The PIN has been checked before this. */
    fun dropPin(activity: Activity, stayLocked: Boolean) { PinLock.clear(activity); ownPin = false; keep(activity, stayLocked && canLock(activity)) }

    /** Proves with the phone's lock that the lock may be changed. */
    fun prove(activity: Activity, title: String, onYes: () -> Unit) = authenticate(activity, title) { if (it) onYes() }

    private fun keep(activity: Activity, on: Boolean) {
        enabled = on
        prefs(activity).edit().putBoolean("appLock", on).apply()
        hideFromRecents(activity)
    }

    fun openedByPin() { locked = false }

    /** Called as Strata comes to the front: locks if it has been away long enough. */
    fun onStart(activity: Activity) {
        hideFromRecents(activity)
        if (!enabled) return
        // A phone that has lost its screen lock can't be asked, so only Strata's own PIN still locks there. Taking the
        // phone's lock away needs that lock, so nobody gets in this way who couldn't already.
        if (!ownPin && !canLock(activity)) { locked = false; return }
        val away = if (leftAt == 0L) Long.MAX_VALUE else SystemClock.elapsedRealtime() - leftAt
        if (away >= delay.millis) locked = true
    }

    fun onStop() { if (!locked) leftAt = SystemClock.elapsedRealtime() }

    fun unlock(activity: Activity) {
        authenticate(activity, "Unlock Strata") { ok -> if (ok) locked = false }
    }

    /** While app lock is on, the recent-apps screen shows no picture of Strata (Android 13 and later). */
    private fun hideFromRecents(activity: Activity) {
        if (Build.VERSION.SDK_INT >= 33) activity.setRecentsScreenshotEnabled(!enabled)
    }

    private fun authenticate(activity: Activity, title: String, onResult: (Boolean) -> Unit) {
        if (Build.VERSION.SDK_INT >= 30) {
            BiometricPrompt.Builder(activity)
                .setTitle(title)
                .setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL,
                )
                .build()
                .authenticate(
                    CancellationSignal(), activity.mainExecutor,
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onResult(true)
                        override fun onAuthenticationError(code: Int, message: CharSequence) = onResult(false)
                    },
                )
        } else {
            // Before Android 11 the screen-lock check is its own screen; its answer comes back through onResult.
            val keyguard = activity.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
            @Suppress("DEPRECATION")
            val intent = keyguard.createConfirmDeviceCredentialIntent(title, null)
            if (intent == null) { onResult(true); return }
            pending = onResult
            @Suppress("DEPRECATION")
            activity.startActivityForResult(intent, REQUEST)
        }
    }

    /** Passes the answer of the older screen-lock check on. Returns true if it was ours. */
    fun onActivityResult(requestCode: Int, resultCode: Int): Boolean {
        if (requestCode != REQUEST) return false
        pending?.invoke(resultCode == Activity.RESULT_OK)
        pending = null
        return true
    }
}

/** Draws nothing of what it is on while Strata is locked. The screens stay as they were, for after the unlocking. */
fun Modifier.hiddenWhileLocked(): Modifier = drawWithContent { if (!AppLock.locked) drawContent() }

/** Covers the whole app while it is locked, and asks to unlock as soon as it shows. */
@Composable
fun AppLockCover(activity: Activity) {
    if (!AppLock.locked) return
    val colors = LocalSkin.current.colors
    Dialog(
        onDismissRequest = { activity.moveTaskToBack(true) },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false, decorFitsSystemWindows = false),
    ) {
        DialogClockColour()
        LaunchedEffect(Unit) { if (!AppLock.ownPin) AppLock.unlock(activity) }
        Column(
            Modifier.fillMaxSize().background(colors.solidPage).imePadding().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(Icons.Filled.Lock, contentDescription = null, tint = colors.accent, modifier = Modifier.size(56.dp))
            Spacer(Modifier.height(16.dp))
            Text("Strata is locked", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, color = colors.text)
            Text(if (AppLock.ownPin) "Type Strata's PIN" else "Use your fingerprint, face or screen lock", style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
            Spacer(Modifier.height(24.dp))
            if (AppLock.ownPin) PinQuestion("Unlock") { AppLock.openedByPin() } else SkinButton(onClick = { AppLock.unlock(activity) }) { Text("Unlock") }
        }
    }
}

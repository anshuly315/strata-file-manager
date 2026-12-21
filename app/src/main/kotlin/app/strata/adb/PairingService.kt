package app.strata.adb

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat

/**
 * Keeps Strata awake while it waits for the phone's pairing screen. Some phones freeze apps that are not
 * on screen, which stops Strata from noticing the screen at all. It runs only during pairing (a minute or
 * so) and stops the moment pairing ends, is cancelled or times out. It shows the pairing notification.
 */
class PairingService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notice = PairingNotifier.waiting(this)
        if (notice == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            ServiceCompat.startForeground(
                this, PairingNotifier.NOTIFICATION_ID, notice,
                if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
            )
        } catch (_: Exception) {
            // Not allowed to run right now: pairing still works, the code just has to be typed with its port.
            stopSelf()
        }
        return START_NOT_STICKY
    }

    companion object {
        fun start(context: Context) {
            runCatching { context.startForegroundService(Intent(context, PairingService::class.java)) }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, PairingService::class.java)) }
        }
    }
}

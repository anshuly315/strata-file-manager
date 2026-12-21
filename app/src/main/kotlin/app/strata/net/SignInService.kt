package app.strata.net

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import app.strata.R

/**
 * Keeps Strata awake while a cloud's sign-in page is open in the browser. Without it, phones that freeze
 * apps in the background (Vivo, Xiaomi and Android's own freezer) leave the browser hanging after "Allow":
 * the page comes back to Strata, but nothing answers until Strata is opened again.
 */
class SignInService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val service = intent?.getStringExtra(EXTRA_SERVICE) ?: "the cloud"
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "Cloud sign-in", NotificationManager.IMPORTANCE_LOW))
        }
        val notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_strata)
            .setContentTitle("Waiting for $service")
            .setContentText("Finish signing in in the browser; Strata picks it up from there.")
            .setOngoing(true)
            .setSilent(true)
            .build()
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE)
            } else {
                startForeground(ID, notification)
            }
        } catch (_: Exception) {
            // Not allowed just now: the sign-in still works once Strata is opened again.
            stopSelf()
        }
        return START_NOT_STICKY
    }

    /** A short service gets about three minutes; after that the page waits for Strata to be opened. */
    override fun onTimeout(startId: Int) {
        stopSelf()
    }

    companion object {
        private const val CHANNEL = "sign_in"
        private const val ID = 4107
        private const val EXTRA_SERVICE = "service"

        fun start(context: Context, service: String) {
            runCatching { context.startService(Intent(context, SignInService::class.java).putExtra(EXTRA_SERVICE, service)) }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, SignInService::class.java)) }
        }
    }
}

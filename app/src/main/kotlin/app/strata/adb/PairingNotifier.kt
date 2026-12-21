package app.strata.adb

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import app.strata.R
import app.strata.elevated.Elevated

/**
 * The pairing code is shown by Settings and is only valid while that screen stays open,
 * so the code is typed into this notification instead of into Strata.
 */
internal object PairingNotifier {
    const val ACTION_CODE = "app.strata.adb.PAIRING_CODE"
    const val ACTION_CANCEL = "app.strata.adb.PAIRING_CANCEL"
    const val KEY_CODE = "code"
    private const val CHANNEL = "pairing"
    private const val ID = 4201
    const val NOTIFICATION_ID = ID
    private const val FINISHED_TIMEOUT_MS = 10_000L

    fun allowed(context: Context): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun show(context: Context, stage: AdbStage, problem: String? = null) {
        val builder = make(context, stage, problem)
        if (builder == null) cancel(context) else post(context, builder)
    }

    /** The "waiting for the pairing screen" notice, for the service that keeps Strata awake while pairing. */
    fun waiting(context: Context): android.app.Notification? = make(context, AdbStage.WAITING_FOR_CODE_SCREEN, null)?.build()

    private fun make(context: Context, stage: AdbStage, problem: String?): NotificationCompat.Builder? {
        val builder = base(context).setOngoing(true).setOnlyAlertOnce(problem == null && stage != AdbStage.CODE_NEEDED)
        when (stage) {
            AdbStage.WAITING_FOR_CODE_SCREEN -> builder
                .setContentTitle("Pairing Strata with this phone")
                .setContentText(problem ?: "In Wireless debugging, tap \"Pair device with pairing code\".")
                .setStyle(
                    NotificationCompat.BigTextStyle().bigText(
                        (problem ?: "In Wireless debugging, tap \"Pair device with pairing code\".") +
                            " If this message doesn't change once that screen is open, type the code, a space, " +
                            "then the port shown after the colon under \"IP address & Port\".",
                    ),
                )
                .addAction(replyAction(context, "Code, space, port", "Enter code and port"))
            AdbStage.CODE_NEEDED -> builder
                .setContentTitle("Enter the pairing code")
                .setContentText(problem ?: "Type the six-digit code that Settings is showing.")
                .addAction(replyAction(context, "Six-digit pairing code", "Enter code"))
            AdbStage.PAIRING -> builder.setContentTitle("Pairing…").setProgress(0, 0, true)
            else -> return null
        }
        val cancel = PendingIntent.getBroadcast(
            context, 2, Intent(context, PairingReceiver::class.java).setAction(ACTION_CANCEL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        builder.addAction(0, "Cancel", cancel)
        return builder
    }

    private fun replyAction(context: Context, hint: String, label: String): NotificationCompat.Action {
        val input = RemoteInput.Builder(KEY_CODE).setLabel(hint).build()
        val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val reply = PendingIntent.getBroadcast(
            context, 1, Intent(context, PairingReceiver::class.java).setAction(ACTION_CODE),
            PendingIntent.FLAG_UPDATE_CURRENT or mutable,
        )
        return NotificationCompat.Action.Builder(0, label, reply).addRemoteInput(input).build()
    }

    /** Replaces the pairing notification with a short final message that goes away by itself. */
    fun finish(context: Context, title: String, text: String) {
        post(context, base(context).setContentTitle(title).setContentText(text).setAutoCancel(true).setTimeoutAfter(FINISHED_TIMEOUT_MS))
    }

    fun cancel(context: Context) {
        NotificationManagerCompat.from(context).cancel(ID)
    }

    private fun base(context: Context): NotificationCompat.Builder {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "Wireless debugging pairing", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Asks for the pairing code while Settings is open"
                },
            )
        }
        return NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_strata)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
    }

    private fun post(context: Context, builder: NotificationCompat.Builder) {
        try {
            context.getSystemService(NotificationManager::class.java).notify(ID, builder.build())
        } catch (_: SecurityException) {
            // Notifications are switched off; the code can still be typed inside Strata in split screen.
        }
    }
}

/** Receives the code typed into the pairing notification, and its Cancel button. */
class PairingReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Elevated.init(context.applicationContext)
        when (intent.action) {
            PairingNotifier.ACTION_CODE -> {
                val typed = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(PairingNotifier.KEY_CODE)?.toString().orEmpty()
                // "123456" on its own, or "123456 41234" with the pairing screen's port after it.
                val parts = Regex("\\d+").findAll(typed).map { it.value }.toList()
                WirelessAdb.submitCode(parts.firstOrNull().orEmpty(), parts.getOrNull(1)?.toIntOrNull())
            }
            PairingNotifier.ACTION_CANCEL -> WirelessAdb.cancelPairing()
        }
    }
}

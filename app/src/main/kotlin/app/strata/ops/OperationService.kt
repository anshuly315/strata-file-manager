package app.strata.ops

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import app.strata.MainActivity
import app.strata.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** Keeps the app alive and shows progress while [Operations] has work to do. */
class OperationService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watching = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            Operations.cancelAll()
        }
        createChannel()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, build(Operations.active.value, Operations.conflict.value != null), type)
        } catch (_: Exception) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!watching) {
            watching = true
            scope.launch {
                combine(Operations.active, Operations.pending, Operations.conflict) { running, pending, conflict ->
                    Triple(running, pending, conflict != null)
                }.collect { (running, pending, waiting) ->
                    if (pending <= 0) {
                        // Let a queued operation that starts right away keep the service.
                        delay(400)
                        if (Operations.pending.value <= 0) {
                            ServiceCompat.stopForeground(this@OperationService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                            stopSelf()
                        }
                    } else {
                        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, build(running, waiting))
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun build(ops: List<RunningOperation>, waiting: Boolean): Notification {
        val op = ops.firstOrNull()
        val several = ops.size > 1
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val cancel = PendingIntent.getService(
            this, 1, Intent(this, OperationService::class.java).setAction(ACTION_CANCEL),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val p = if (several) null else op?.progress
        val builder = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_strata)
            .setContentTitle(if (several) "${ops.size} running at once" else op?.title ?: "Working…")
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .addAction(0, if (several) "Cancel all" else "Cancel", cancel)
        when {
            waiting -> builder.setContentText("Waiting for your answer. Tap to choose.").setProgress(0, 0, true)
            several -> {
                // One line per job; the bar is their bytes added up, when each knows its total.
                val style = NotificationCompat.InboxStyle()
                ops.forEach { o -> style.addLine(o.title + (o.progress?.takeIf { it.bytesTotal > 0 }?.let { "  ·  ${(it.fraction * 100).toInt()}%" } ?: "")) }
                val known = ops.mapNotNull { it.progress }.filter { it.bytesTotal > 0 }
                builder.setStyle(style).setContentText(ops.joinToString(", ") { it.title })
                if (known.size == ops.size) builder.setProgress(1000, (known.sumOf { it.bytesDone } * 1000 / known.sumOf { it.bytesTotal }.coerceAtLeast(1)).toInt(), false)
                else builder.setProgress(0, 0, true)
            }
            p == null || p.bytesTotal <= 0 -> builder.setProgress(0, 0, true)
            else -> builder
                .setContentText("${p.filesDone} of ${p.filesTotal}  ·  ${p.currentName}")
                .setProgress(1000, (p.fraction * 1000).toInt(), false)
        }
        return builder.build()
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "File operations", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Progress of copy, move and delete"
                },
            )
        }
    }

    private companion object {
        const val CHANNEL = "operations"
        const val NOTIFICATION_ID = 1
        const val ACTION_CANCEL = "app.strata.CANCEL_OPERATION"
    }
}

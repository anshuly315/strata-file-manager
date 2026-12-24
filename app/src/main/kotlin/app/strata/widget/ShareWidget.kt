package app.strata.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import app.strata.R
import app.strata.net.ShareKind
import app.strata.net.Shares

/**
 * A home-screen switch for sharing this phone: one tap starts the servers that ran last time
 * (web sharing the first time), another tap stops them. It shows the address to type while on.
 */
class ShareWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = draw(context, manager, ids)

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_TOGGLE) {
            if (Shares.state.value.any) Shares.stopAll(context) else Shares.startLast(context)
            return
        }
        super.onReceive(context, intent)
    }

    companion object {
        private const val ACTION_TOGGLE = "app.strata.widget.TOGGLE_SHARE"

        /** Redraws every copy of the widget; called whenever sharing changes. */
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = runCatching { manager.getAppWidgetIds(ComponentName(context, ShareWidget::class.java)) }.getOrNull() ?: return
            if (ids.isNotEmpty()) draw(context, manager, ids)
        }

        private fun draw(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val state = Shares.state.value
            val views = RemoteViews(context.packageName, R.layout.widget_share)
            views.setImageViewResource(R.id.widget_dot, if (state.any) R.drawable.widget_share_dot_on else R.drawable.widget_share_dot_off)
            views.setTextViewText(R.id.widget_title, if (state.any) "Sharing this phone" else "Share this phone")
            val detail = when {
                !state.any -> "Off. Tap to turn on"
                state.addresses.isEmpty() -> "On, but not on Wi-Fi. Tap to stop"
                else -> ShareKind.entries.mapNotNull { state.address(it) }.take(2).joinToString("\n")
            }
            views.setTextViewText(R.id.widget_detail, detail)
            val toggle = PendingIntent.getBroadcast(
                context, 0, Intent(context, ShareWidget::class.java).setAction(ACTION_TOGGLE),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            views.setOnClickPendingIntent(R.id.widget_root, toggle)
            for (id in ids) runCatching { manager.updateAppWidget(id, views) }
        }
    }
}

/** Starts the servers ticked "Start when the phone starts". */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) { runCatching { app.strata.ops.Arrivals.load(context) }; runCatching { Shares.startOnBoot(context) } }
    }
}

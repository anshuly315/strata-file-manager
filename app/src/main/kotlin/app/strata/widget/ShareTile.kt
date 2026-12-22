package app.strata.widget

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi
import app.strata.R
import app.strata.net.ShareKind
import app.strata.net.ShareState
import app.strata.net.Shares
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * The Quick Settings tile for sharing this phone. A tap starts the servers that ran last time (web sharing the
 * first time) or stops them; holding it opens the share page. A locked phone must be unlocked before sharing starts.
 */
class ShareTile : TileService() {
    private var scope: CoroutineScope? = null
    private var following: Job? = null

    override fun onStartListening() {
        val s = scope ?: MainScope().also { scope = it }
        following?.cancel()
        following = s.launch(Dispatchers.Main.immediate) { Shares.state.collect(::show) }
    }

    override fun onStopListening() {
        following?.cancel()
        following = null
    }

    override fun onDestroy() {
        scope?.cancel()
        scope = null
        super.onDestroy()
    }

    override fun onClick() {
        val state = Shares.state.value
        when {
            state.busy -> Unit
            // Stopping only takes access away, so it needs no unlocking.
            state.any -> Shares.stopAll(this)
            isLocked && isSecure -> unlockAndRun { Shares.startLast(this) }
            else -> Shares.startLast(this)
        }
    }

    private fun show(state: ShareState) {
        val tile = qsTile ?: return
        val detail = when {
            state.busy -> if (state.any) "Changing…" else "Starting…"
            state.error != null -> "Couldn't start"
            !state.any -> "Off"
            else -> ShareKind.entries.firstNotNullOfOrNull { state.address(it) }?.substringAfter("://") ?: if (state.addresses.isEmpty()) "On, no Wi-Fi" else "On, for TVs"
        }
        tile.icon = Icon.createWithResource(this, R.drawable.ic_tile_share)
        tile.label = "Share this phone"
        tile.state = if (state.any) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= 29) tile.subtitle = detail
        tile.contentDescription = "Share this phone, $detail"
        tile.updateTile()
    }

    companion object {
        /** Android 13 and later can offer to add the tile; before that it is dragged in by hand. */
        val canOffer: Boolean get() = Build.VERSION.SDK_INT >= 33

        @RequiresApi(33)
        fun offer(context: Context) {
            context.getSystemService(StatusBarManager::class.java)?.requestAddTileService(
                ComponentName(context, ShareTile::class.java), "Share this phone",
                Icon.createWithResource(context, R.drawable.ic_tile_share), context.mainExecutor,
            ) { result ->
                if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED) {
                    android.widget.Toast.makeText(context, "The tile is already in Quick Settings", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}

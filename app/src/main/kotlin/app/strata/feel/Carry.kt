package app.strata.feel

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import app.strata.vfs.Paths

/** Where files being carried by a finger can be let go. */
sealed interface DropSpot {
    /**
     * A folder: a folder row, a pane's own folder, a step of the path or a tab. [tabId] is the pane it is shown
     * in; with [opensOnHover] it opens in that pane when the finger rests on it, as in a desktop file manager.
     */
    data class Folder(val path: String, val label: String, val tabId: Long? = null, val opensOnHover: Boolean = false) : DropSpot
    data object Bin : DropSpot
    data object Share : DropSpot
    /** Hands the files over to another app open beside Strata (split screen or a floating window). */
    data object OtherApps : DropSpot
}

/** A part of the screen that takes drops. [resolve] gets the point inside the part and names the spot there. */
private class DropZone(val bounds: Rect, val resolve: (Offset) -> DropSpot?)

/**
 * Files picked up by a long press on something already selected and carried across the screen: onto a folder,
 * another pane, a step of the path, a tab, or the bin and share targets that show at the bottom.
 * Points are in the coordinates of the window's root.
 */
@Stable
class CarryState {
    var paths by mutableStateOf<List<String>>(emptyList())
        private set
    /** The folder the carried files are in. */
    var from by mutableStateOf("")
        private set
    var fromTab = -1L
        private set
    var point by mutableStateOf(Offset.Zero)
        private set
    /** Where the files would land if let go now; null where they can't. */
    var spot by mutableStateOf<DropSpot?>(null)
        private set
    val active: Boolean get() = paths.isNotEmpty()

    private val zones = HashMap<Any, DropZone>()

    internal fun zone(key: Any, bounds: Rect?, resolve: (Offset) -> DropSpot?) {
        if (bounds == null) zones.remove(key) else zones[key] = DropZone(bounds, resolve)
    }

    fun begin(paths: List<String>, from: String, tabId: Long, point: Offset) {
        this.from = Paths.normalize(from)
        fromTab = tabId
        this.paths = paths
        move(point)
    }

    fun move(point: Offset) {
        this.point = point
        spot = find(point)
    }

    /** Ends the carry and gives back what was carried and where it was let go. */
    fun end(): Pair<List<String>, DropSpot?> {
        val result = paths to spot
        paths = emptyList()
        spot = null
        return result
    }

    /** Drops nothing, as when the files are handed to another app part-way. */
    fun cancel() {
        paths = emptyList()
        spot = null
    }

    /** The smallest part under the point that names a spot the files can go to. */
    private fun find(point: Offset): DropSpot? =
        zones.values
            .filter { point.x >= it.bounds.left && point.x < it.bounds.right && point.y >= it.bounds.top && point.y < it.bounds.bottom }
            .sortedBy { it.bounds.width * it.bounds.height }
            .firstNotNullOfOrNull { zone -> zone.resolve(point - zone.bounds.topLeft)?.takeIf(::accepts) }

    private fun accepts(spot: DropSpot): Boolean = when (spot) {
        is DropSpot.Folder -> {
            val target = Paths.normalize(spot.path)
            // Not where they already are, and never into themselves.
            target != from && paths.none { Paths.isInside(target, it) }
        }
        else -> true
    }
}

val LocalCarry = staticCompositionLocalOf { CarryState() }

/** Makes this part of the screen take carried files. [resolve] gets a point inside the part. */
@Composable
fun Modifier.dropZone(resolve: (Offset) -> DropSpot?): Modifier {
    val carry = LocalCarry.current
    val key = remember { Any() }
    val resolveNow by rememberUpdatedState(resolve)
    DisposableEffect(carry, key) { onDispose { carry.zone(key, null) { null } } }
    return onGloballyPositioned { coordinates ->
        carry.zone(key, if (coordinates.isAttached) coordinates.boundsInRoot() else null) { resolveNow(it) }
    }
}

package app.strata.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker

/**
 * A foldable's fold as the window sees it. [vertical] folds run top to bottom (a book); others run side to side.
 * [halfOpen] is the phone bent part way, as a laptop or a book is held. [separating] means content should not sit
 * across it. [start] and [end] are where the fold begins and ends, in window pixels, across its own direction.
 */
data class Fold(val vertical: Boolean, val halfOpen: Boolean, val separating: Boolean, val start: Int, val end: Int) {
    /** Bent like a laptop: the top half a screen, the bottom half a desk. */
    val tabletop: Boolean get() = !vertical && halfOpen
}

/** The window's fold, or null on a phone or tablet without one (or a foldable shut or with nothing to report). */
@Composable
fun rememberFold(): Fold? {
    val activity = LocalActivity.current ?: return null
    val flow = remember(activity) { WindowInfoTracker.getOrCreate(activity).windowLayoutInfo(activity) }
    val info by flow.collectAsState(initial = null)
    val f = info?.displayFeatures?.filterIsInstance<FoldingFeature>()?.firstOrNull() ?: return null
    val vertical = f.orientation == FoldingFeature.Orientation.VERTICAL
    val b = f.bounds
    return Fold(
        vertical = vertical,
        halfOpen = f.state == FoldingFeature.State.HALF_OPENED,
        separating = f.isSeparating,
        start = if (vertical) b.left else b.top,
        end = if (vertical) b.right else b.bottom,
    )
}

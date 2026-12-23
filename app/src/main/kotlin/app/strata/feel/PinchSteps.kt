package app.strata.feel

/**
 * A pinch counted in steps, as Poweramp and MiXplorer have it: one step each time the fingers have parted by
 * 18% since the last one, or closed by as much. Each step is counted from where the last one happened, so
 * closing the fingers by the same amount undoes it.
 */
class PinchSteps {
    private var vertical = false
    // The spread at the last step, and the direction (+1, -1) that had no step left.
    private var mark = 1f
    private var stopped = 0

    fun start(vertical: Boolean) {
        this.vertical = vertical
        mark = 1f
        stopped = 0
    }

    /**
     * The fingers are [ratio] times as far apart as when they landed. [step] changes the size by +1 or -1 and
     * says whether it did. Returns how far the fingers are towards the next step: 1 at a step, more while
     * parting, less while closing.
     */
    fun move(ratio: Float, step: (Int, Boolean) -> Boolean): Float {
        if (ratio <= 0f) return 1f
        val since = ratio / mark
        val dir = when {
            since > STEP -> 1
            since < 1f / STEP -> -1
            else -> 0
        }
        if (dir == 0) {
            stopped = 0
        } else if (dir != stopped) {
            // At the end of the sizes the mark stays where it is, so bringing the fingers back changes nothing,
            // and the end is asked for once, not at every movement.
            if (step(dir, vertical)) mark = ratio else stopped = dir
        }
        return ratio / mark
    }

    companion object {
        const val STEP = 1.18f
    }
}

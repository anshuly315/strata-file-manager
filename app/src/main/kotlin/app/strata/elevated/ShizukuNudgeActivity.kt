package app.strata.elevated

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process

/**
 * An invisible screen that shows for an instant in a process of its own.
 *
 * Shizuku hands an app its connection when Shizuku starts, and again whenever it sees one of the
 * app's processes come to the screen for the first time. A Shizuku that was started while Strata
 * was already showing can miss Strata; this gives it a new process to notice. The connection then
 * arrives in the main process as usual.
 */
class ShizukuNudgeActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    override fun onResume() {
        super.onResume()
        handler.postDelayed({
            finish()
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }, SHOWN_MS)
    }

    override fun onDestroy() {
        super.onDestroy()
        // The next nudge has to come from a process Shizuku hasn't seen yet.
        handler.postDelayed({ Process.killProcess(Process.myPid()) }, LINGER_MS)
    }

    private companion object {
        const val SHOWN_MS = 300L
        const val LINGER_MS = 500L
    }
}

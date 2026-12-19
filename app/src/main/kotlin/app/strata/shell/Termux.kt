package app.strata.shell

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/**
 * Hands work to Termux through its RUN_COMMAND service: a new terminal in a folder, or a script run in
 * one. Termux must allow it (allow-external-apps=true in ~/.termux/termux.properties) and Strata needs
 * Termux's "Run commands in Termux environment" permission.
 */
object Termux {
    const val PACKAGE = "com.termux"
    const val PERMISSION = "com.termux.permission.RUN_COMMAND"
    private const val BASH = "/data/data/com.termux/files/usr/bin/bash"

    /** What to run once inside Termux to let other apps send it commands. */
    const val ALLOW = "mkdir -p ~/.termux && echo \"allow-external-apps=true\" >> ~/.termux/termux.properties && termux-reload-settings"

    fun installed(context: Context): Boolean =
        runCatching { context.packageManager.getPackageInfo(PACKAGE, 0) }.isSuccess

    fun permitted(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, PERMISSION) == PackageManager.PERMISSION_GRANTED

    /** Opens a new Termux terminal in [dir]. */
    fun openFolder(context: Context, dir: String) = send(context, BASH, emptyArray(), dir)

    /** Runs the shell script [path] in a new Termux terminal, in its own folder. */
    fun runScript(context: Context, path: String) =
        send(context, BASH, arrayOf(path), path.substringBeforeLast('/', "/"))

    private fun send(context: Context, executable: String, args: Array<String>, dir: String) {
        val intent = Intent("com.termux.RUN_COMMAND")
            .setClassName(PACKAGE, "com.termux.app.RunCommandService")
            .putExtra("com.termux.RUN_COMMAND_PATH", executable)
            .putExtra("com.termux.RUN_COMMAND_ARGUMENTS", args)
            .putExtra("com.termux.RUN_COMMAND_WORKDIR", dir)
            // A terminal the person can see and type in, rather than a hidden background run.
            .putExtra("com.termux.RUN_COMMAND_BACKGROUND", false)
            .putExtra("com.termux.RUN_COMMAND_SESSION_ACTION", "0")
        // Session action 0 brings Termux forward on the new terminal by itself.
        if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent) else context.startService(intent)
    }
}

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
    fun openFolder(context: Context, dir: String) {
        send(context, BASH, emptyArray(), dir)
        bringForward(context)
    }

    /** Runs the shell script [path] in a new Termux terminal, in its own folder. */
    fun runScript(context: Context, path: String) =
        send(context, BASH, arrayOf(path), path.substringBeforeLast('/', "/"))

    /** Script types Strata offers to run, and the command each usually runs with. */
    private val RUNNERS = mapOf(
        "sh" to "bash", "bash" to "bash", "zsh" to "zsh", "py" to "python", "js" to "node", "mjs" to "node",
        "rb" to "ruby", "pl" to "perl", "lua" to "lua", "php" to "php", "go" to "go run", "kt" to "kotlinc -script",
    )

    fun canRun(name: String): Boolean = name.substringAfterLast('.', "").lowercase() in RUNNERS

    /** The command remembered for [path], or the usual one for its type. {file} stands for the file. */
    fun commandFor(context: Context, path: String): String =
        runs(context).getString(path, null)
            ?: "${RUNNERS[path.substringAfterLast('.', "").lowercase()] ?: "bash"} {file}"

    fun remember(context: Context, path: String, command: String) {
        runs(context).edit().putString(path, command).apply()
    }

    private fun runs(context: Context) = context.getSharedPreferences("termux_runs", Context.MODE_PRIVATE)

    /** [command] with {file} filled in, quoted for the shell. */
    fun fill(command: String, path: String): String = command.replace("{file}", "'" + path.replace("'", "'\\''") + "'")

    /** Runs [command] in a new Termux terminal the person can see, in the file's folder. */
    fun runInTerminal(context: Context, command: String, path: String) {
        send(context, BASH, arrayOf("-c", fill(command, path) + "; echo; read -p 'Done. Press Enter to close.'"), path.substringBeforeLast('/', "/"))
        bringForward(context)
    }

    /**
     * Opens Termux on its newest terminal. Termux can't come forward by itself unless it may draw over
     * other apps, but Strata, being in front, can open it.
     */
    fun bringForward(context: Context) {
        context.packageManager.getLaunchIntentForPackage(PACKAGE)?.let { launch ->
            runCatching { context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }

    /** What a hidden run printed, and how it ended. */
    data class Result(val output: String, val errors: String, val exitCode: Int, val problem: String?)

    /**
     * Runs [command] hidden in Termux and waits for what it printed. Termux hands the result back
     * through a broadcast; it keeps only the first 100 KB or so of each stream.
     */
    suspend fun runHere(context: Context, command: String, path: String): Result = kotlinx.coroutines.suspendCancellableCoroutine { done ->
        val action = "app.strata.TERMUX_RESULT." + System.nanoTime()
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                runCatching { context.unregisterReceiver(this) }
                val bundle = intent.getBundleExtra("result")
                val result = Result(
                    output = bundle?.getString("stdout").orEmpty(),
                    errors = bundle?.getString("stderr").orEmpty(),
                    exitCode = bundle?.getInt("exitCode", -1) ?: -1,
                    problem = bundle?.getString("errmsg")?.takeIf { (bundle.getInt("err", -1)) > 0 && it.isNotBlank() },
                )
                if (done.isActive) done.resumeWith(kotlin.Result.success(result))
            }
        }
        ContextCompat.registerReceiver(context, receiver, android.content.IntentFilter(action), ContextCompat.RECEIVER_EXPORTED)
        done.invokeOnCancellation { runCatching { context.unregisterReceiver(receiver) } }
        // Termux fills in the result, so the intent must stay open to it.
        val flags = android.app.PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) android.app.PendingIntent.FLAG_MUTABLE else 0)
        val reply = android.app.PendingIntent.getBroadcast(context, 0, Intent(action).setPackage(context.packageName), flags)
        try {
            send(context, BASH, arrayOf("-c", fill(command, path)), path.substringBeforeLast('/', "/"), background = true, reply = reply)
        } catch (e: Exception) {
            runCatching { context.unregisterReceiver(receiver) }
            if (done.isActive) done.resumeWith(kotlin.Result.failure(e))
        }
    }

    private fun send(context: Context, executable: String, args: Array<String>, dir: String, background: Boolean = false, reply: android.app.PendingIntent? = null) {
        val intent = Intent("com.termux.RUN_COMMAND")
            .setClassName(PACKAGE, "com.termux.app.RunCommandService")
            .putExtra("com.termux.RUN_COMMAND_PATH", executable)
            .putExtra("com.termux.RUN_COMMAND_ARGUMENTS", args)
            .putExtra("com.termux.RUN_COMMAND_WORKDIR", dir)
            // A terminal the person can see and type in, rather than a hidden background run.
            .putExtra("com.termux.RUN_COMMAND_BACKGROUND", background)
            .putExtra("com.termux.RUN_COMMAND_SESSION_ACTION", "0")
        if (reply != null) intent.putExtra("com.termux.RUN_COMMAND_PENDING_INTENT", reply)
        // Session action 0 brings Termux forward on the new terminal by itself.
        if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent) else context.startService(intent)
    }
}

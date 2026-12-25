package app.strata.elevated

import android.content.AttributionSource
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import android.system.Os
import android.util.Log
import java.io.File
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/** The shell command that starts [HelperMain] as a process of its own, detached from adb. */
object HelperCommand {
    const val PROCESS_NAME = "strata_helper"
    const val LOG_FILE = "/data/local/tmp/strata_helper.log"

    /**
     * Stops an older helper, then starts a new one from the app's installed APK. On Android 17 the process is not
     * listed under its own name for pkill any more, so it is also looked up by the name it was started with.
     */
    fun start(apkPath: String, packageName: String, userId: Int): String =
        "pkill -x $PROCESS_NAME 2>/dev/null; kill \$(pidof $PROCESS_NAME) 2>/dev/null; " + launch("'$apkPath'", packageName, userId)

    /** Finds the app's current APK and starts the helper from it. Does nothing if the app is gone. */
    fun restart(packageName: String, userId: Int): String =
        "P=\$(pm path --user $userId $packageName | head -n 1 | cut -d: -f2); [ -n \"\$P\" ] && { " +
            launch("\"\$P\"", packageName, userId) + "; }"

    // The line waits a moment after starting the helper: once it ends, adb clears away everything it started that has
    // not cut itself loose (setsid) yet. On Android 17 that was faster, and the helper never came up.
    private fun launch(quotedApk: String, packageName: String, userId: Int): String =
        "S=\$(command -v setsid); CLASSPATH=$quotedApk nohup \$S app_process /system/bin --nice-name=$PROCESS_NAME " +
            "${HelperMain::class.java.name} $packageName $userId >$LOG_FILE 2>&1 </dev/null & sleep 2"
}

/**
 * Entry point of the helper when Strata starts it itself through wireless debugging:
 * `app_process` runs this class as the shell user. It hands [FileHelperImpl] to the app
 * through the app's [HelperProvider], and does so again whenever the app comes back.
 */
object HelperMain {
    private const val TAG = "StrataHelper"
    private const val SHELL_PACKAGE = "com.android.shell"
    private const val CHECK_EVERY_MS = 2_000L

    @JvmStatic
    fun main(args: Array<String>) {
        val packageName = args.getOrNull(0) ?: return
        val userId = args.getOrNull(1)?.toIntOrNull() ?: 0
        val apk = System.getenv("CLASSPATH").orEmpty()
        if (Looper.getMainLooper() == null) Looper.prepareMainLooper()
        val helper = FileHelperImpl()

        thread(name = "announce", isDaemon = true) {
            while (true) {
                try {
                    if (apk.isNotEmpty() && !File(apk).exists()) {
                        // The app was updated or removed. Carry on from the new install, if there is one.
                        Runtime.getRuntime().exec(arrayOf("sh", "-c", HelperCommand.restart(packageName, userId))).waitFor()
                        exitProcess(0)
                    }
                    if (!helper.hasClient() && appRunning(packageName)) announce(packageName, userId, helper)
                } catch (e: Throwable) {
                    Log.w(TAG, "announce failed", e)
                    System.err.println("announce failed: $e")
                }
                Thread.sleep(CHECK_EVERY_MS)
            }
        }
        Looper.loop()
    }

    /** True if the app's main process exists. The shell user may read every process's command line. */
    private fun appRunning(packageName: String): Boolean {
        val pids = File("/proc").list() ?: return false
        return pids.any { pid ->
            pid.isNotEmpty() && pid[0].isDigit() && try {
                File("/proc/$pid/cmdline").readText().substringBefore('\u0000') == packageName
            } catch (_: Exception) {
                false
            }
        }
    }

    /**
     * Calls the app's provider with the helper's binder. A plain process has no Context, so this
     * goes through the activity manager's binder interface directly, the way `content call` does.
     */
    private fun announce(packageName: String, userId: Int, helper: IBinder) {
        val authority = "$packageName.${HelperProvider.AUTHORITY_SUFFIX}"
        val serviceManager = Class.forName("android.os.ServiceManager")
        val activityBinder = serviceManager.getMethod("getService", String::class.java).invoke(null, "activity") as IBinder
        val activityManager = Class.forName("android.app.IActivityManager\$Stub")
            .getMethod("asInterface", IBinder::class.java).invoke(null, activityBinder)!!
        val managerClass = Class.forName("android.app.IActivityManager")

        val holder = managerClass
            .getMethod("getContentProviderExternal", String::class.java, Int::class.javaPrimitiveType, IBinder::class.java, String::class.java)
            .invoke(activityManager, authority, userId, null, TAG)
            ?: throw IllegalStateException("provider $authority not found")
        try {
            val provider = holder.javaClass.getField("provider").get(holder)
                ?: throw IllegalStateException("provider $authority has no binder")
            val extras = Bundle().apply { putBinder(HelperProvider.KEY_HELPER, helper) }
            callProvider(provider, authority, extras)
        } finally {
            try {
                managerClass
                    .getMethod("removeContentProviderExternalAsUser", String::class.java, IBinder::class.java, Int::class.javaPrimitiveType)
                    .invoke(activityManager, authority, null, userId)
            } catch (_: Throwable) {
                // Only tidies up the system's bookkeeping.
            }
        }
    }

    /** IContentProvider.call changed shape between Android versions; use whichever this one has. */
    private fun callProvider(provider: Any, authority: String, extras: Bundle) {
        val method = HelperProvider.METHOD_ATTACH
        // Look the method up on the public interface: the proxy class behind it isn't accessible.
        for (candidate in Class.forName("android.content.IContentProvider").methods) {
            if (candidate.name != "call") continue
            val types = candidate.parameterTypes
            val args: Array<Any?> = when {
                // Android 12 and newer: (AttributionSource, authority, method, arg, extras)
                types.size == 5 && types[0].name == "android.content.AttributionSource" ->
                    arrayOf(attribution(), authority, method, null, extras)
                // Android 11: (callingPackage, attributionTag, authority, method, arg, extras)
                types.size == 6 && types[0] == String::class.java ->
                    arrayOf(SHELL_PACKAGE, null, authority, method, null, extras)
                // Android 10: (callingPackage, authority, method, arg, extras)
                types.size == 5 && types[0] == String::class.java ->
                    arrayOf(SHELL_PACKAGE, authority, method, null, extras)
                else -> continue
            }
            candidate.invoke(provider, *args)
            return
        }
        throw IllegalStateException("no usable IContentProvider.call on Android ${Build.VERSION.SDK_INT}")
    }

    // Only reached when this Android's own method asks for an AttributionSource, which is Android 12 and newer.
    @android.annotation.SuppressLint("NewApi")
    private fun attribution(): Any = AttributionSource.Builder(Os.getuid()).setPackageName(SHELL_PACKAGE).build()
}

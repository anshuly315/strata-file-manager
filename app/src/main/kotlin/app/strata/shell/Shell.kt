package app.strata.shell

import android.os.ParcelFileDescriptor
import android.system.Os
import app.strata.elevated.Elevated
import app.strata.elevated.ShellRunner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.util.concurrent.atomic.AtomicLong

/** A command that has been started: what it prints, and how to wait for or stop it. */
interface Running {
    val output: InputStream
    /** Waits for the command to end; its exit code, -1 if stopped. */
    suspend fun exitCode(): Int
    fun stop()
}

/**
 * Runs commands, reads SELinux labels and makes links: through the root or Shizuku helper when one is
 * connected, otherwise in Strata's own process with an app's ordinary rights.
 */
object Shell {
    private val ids = AtomicLong(1)

    /** Who commands run as right now, for people. */
    val who: String
        get() {
            val state = Elevated.state.value
            return when {
                Elevated.fileSystem == null -> "Strata (app rights)"
                state.helperUid == 0 -> "root"
                else -> "shell (Shizuku or wireless debugging)"
            }
        }

    /** True when commands run with more than the app's own rights. */
    val elevated: Boolean get() = Elevated.fileSystem != null

    suspend fun start(command: String, workDir: String): Running = withContext(Dispatchers.IO) {
        val helper = Elevated.fileSystem?.helper
        if (helper != null) {
            val id = ids.getAndIncrement()
            val pipe = try {
                helper.run(command, workDir, id)
            } catch (e: Exception) {
                throw IllegalStateException(oldHelper(e))
            }
            object : Running {
                override val output: InputStream = ParcelFileDescriptor.AutoCloseInputStream(pipe)
                override suspend fun exitCode(): Int = withContext(Dispatchers.IO) { runCatching { helper.waitFor(id) }.getOrDefault(-1) }
                override fun stop() { runCatching { helper.stop(id) } }
            }
        } else {
            val (process, pipe) = ShellRunner.start(command, workDir)
            object : Running {
                override val output: InputStream = ParcelFileDescriptor.AutoCloseInputStream(pipe)
                override suspend fun exitCode(): Int = withContext(Dispatchers.IO) { runCatching { process.waitFor() }.getOrDefault(-1) }
                override fun stop() = ShellRunner.stop(process)
            }
        }
    }

    /** The SELinux label of [path], or "" when it can't be read. */
    suspend fun label(path: String): String = withContext(Dispatchers.IO) {
        ShellRunner.label(path).ifEmpty {
            Elevated.fileSystem?.helper?.let { runCatching { it.context(path) }.getOrDefault("") } ?: ""
        }
    }

    /** Makes a link at [link] pointing to [target]. Tries Strata's own rights first, then the helper. */
    suspend fun symlink(target: String, link: String): Unit = withContext(Dispatchers.IO) {
        val own = runCatching { Os.symlink(target, link) }
        if (own.isSuccess) return@withContext
        val helper = Elevated.fileSystem?.helper
            ?: throw IllegalStateException("Couldn't make the link: ${ShellRunner.reason(own.exceptionOrNull() as Exception)}")
        try {
            helper.symlink(target, link)
        } catch (e: IllegalStateException) {
            throw e
        } catch (e: Exception) {
            throw IllegalStateException(oldHelper(e))
        }
    }

    private fun oldHelper(e: Exception): String =
        "The root or Shizuku helper is from an older Strata. Turn elevated access off and on again in Elevated access. (${e.message})"
}

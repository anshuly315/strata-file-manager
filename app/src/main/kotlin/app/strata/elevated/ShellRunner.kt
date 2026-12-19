package app.strata.elevated

import android.os.ParcelFileDescriptor
import android.system.ErrnoException
import android.system.Os
import java.io.File
import kotlin.concurrent.thread

/**
 * Runs shell commands and reads file labels. Used both inside the helper (as root or shell) and in
 * Strata's own process (with the app's ordinary rights), so it must not need a Context.
 */
object ShellRunner {
    /** Starts `sh -c command` in [workDir]; returns the process and a pipe carrying everything it prints. */
    fun start(command: String, workDir: String): Pair<Process, ParcelFileDescriptor> {
        val dir = File(workDir).takeIf { it.isDirectory } ?: File("/")
        val process = ProcessBuilder("sh", "-c", command).directory(dir).redirectErrorStream(true).start()
        // Nothing is typed into a command; closing its input stops it from waiting for some.
        runCatching { process.outputStream.close() }
        val (read, write) = ParcelFileDescriptor.createPipe()
        thread(name = "shell-out") {
            try {
                process.inputStream.use { src -> ParcelFileDescriptor.AutoCloseOutputStream(write).use { src.copyTo(it, 8 * 1024) } }
            } catch (_: Exception) {
                // The reader went away (the screen closed); the command is stopped separately.
            }
        }
        return process to read
    }

    fun stop(process: Process) {
        runCatching { process.destroy() }
        thread(name = "shell-stop") {
            Thread.sleep(400)
            if (process.isAlive) runCatching { process.destroyForcibly() }
        }
    }

    /** The SELinux label of [path], or "" if it can't be read. */
    fun label(path: String): String = try {
        String(Os.getxattr(path, "security.selinux")).trimEnd('\u0000', '\n', ' ')
    } catch (_: Exception) {
        ""
    }

    /** A short reason for a failed system call, such as "not allowed here" for EPERM. */
    fun reason(e: Exception): String = when ((e as? ErrnoException)?.errno) {
        android.system.OsConstants.EEXIST -> "something with that name is already there"
        android.system.OsConstants.EPERM, android.system.OsConstants.EACCES -> "this storage doesn't allow links here"
        android.system.OsConstants.ENOENT -> "the folder is missing"
        else -> e.message ?: "unknown error"
    }
}

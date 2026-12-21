package app.strata.shell

import app.strata.elevated.Elevated
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import app.strata.vfs.Mount
import app.strata.vfs.MountTable
import java.io.File

/**
 * Reads where folders are mounted, from the phone's own mount table, and with root attaches a read-only
 * one again as writable (or back), as MiXplorer's "Mount R/W" does.
 */
object Mounts {
    suspend fun of(path: String): Mount? = withContext(Dispatchers.IO) {
        val table = runCatching { File("/proc/self/mounts").readText() }.getOrNull() ?: return@withContext null
        MountTable.of(path, MountTable.parse(table))
    }

    /** True when the helper runs as root, the only rights that can remount. */
    val canRemount: Boolean get() = Elevated.fileSystem != null && Elevated.state.value.helperUid == 0

    /** Attaches [mount] again, writable or read-only. Null when it worked, else what went wrong. */
    suspend fun remount(mount: Mount, writable: Boolean): String? {
        if (!canRemount) return "Needs root"
        val point = "'" + mount.point.replace("'", "'\\''") + "'"
        val run = Shell.start("mount -o remount,${if (writable) "rw" else "ro"} $point 2>&1", "/")
        val said = withContext(Dispatchers.IO) { runCatching { run.output.bufferedReader().readText().trim() }.getOrDefault("") }
        val code = run.exitCode()
        if (code != 0) return said.ifEmpty { "mount ended with code $code" }
        // Some phones report success yet keep it read-only (verified boot): read the table again to be sure.
        val now = of(mount.point)
        return if (now != null && now.readOnly == writable) {
            "Android kept it ${if (writable) "read-only" else "writable"}. On many phones verified boot must be turned off first."
        } else {
            null
        }
    }
}

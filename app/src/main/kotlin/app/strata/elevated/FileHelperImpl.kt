package app.strata.elevated

import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import android.system.StructStat
import androidx.annotation.Keep
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/**
 * The helper side of [IFileHelper]. It runs in its own process as root or shell, so it
 * must not use the app's Context or anything that needs the app's own process.
 */
@Keep
class FileHelperImpl @Keep constructor() : IFileHelper.Stub() {
    init {
        // Started by some root managers and by adb, a process makes files that every app may change. The usual rule
        // instead: others may read what is made, only its owner may change it.
        runCatching { Os.umask(0b000_010_010) }
    }

    private class Transfer(val worker: Thread) {
        @Volatile var error: String? = null
    }

    private val transfers = ConcurrentHashMap<Long, Transfer>()
    private val commands = ConcurrentHashMap<Long, Process>()

    @Volatile
    private var client: IBinder? = null

    /** True while the app process that last attached is still alive. */
    fun hasClient(): Boolean = client?.isBinderAlive == true

    override fun attachClient(token: IBinder) {
        client = token
        try {
            token.linkToDeath({ if (client === token) client = null }, 0)
        } catch (_: Exception) {
            client = null
        }
    }

    override fun uid(): Int = Os.getuid()

    override fun list(path: String): ParcelFileDescriptor {
        val dir = File(path)
        val names = dir.list() ?: fail(if (!dir.exists()) "$path does not exist" else "Can't open $path: access denied")
        val (read, write) = ParcelFileDescriptor.createPipe()
        thread(name = "list") {
            try {
                ParcelFileDescriptor.AutoCloseOutputStream(write).bufferedWriter().use { out ->
                    for (name in names) {
                        val line = describe(File(dir, name).path, name) ?: continue
                        out.write(line)
                        out.write("\n")
                    }
                }
            } catch (_: Exception) {
                // The reader went away; nothing to do.
            }
        }
        return read
    }

    override fun stat(path: String): String = describe(path, File(path).name) ?: ""

    override fun run(command: String, workDir: String, id: Long): ParcelFileDescriptor {
        val (process, read) = ShellRunner.start(command, workDir)
        commands[id] = process
        return read
    }

    override fun waitFor(id: Long): Int {
        val process = commands[id] ?: return -1
        return try {
            process.waitFor()
        } finally {
            commands.remove(id)
        }
    }

    override fun stop(id: Long) {
        commands.remove(id)?.let { ShellRunner.stop(it) }
    }

    override fun symlink(target: String, link: String) {
        try {
            Os.symlink(target, link)
        } catch (e: Exception) {
            fail("Couldn't make the link ${File(link).name}: ${ShellRunner.reason(e)}")
        }
    }

    override fun context(path: String): String = ShellRunner.label(path)

    override fun createDirectory(path: String) {
        val f = File(path)
        if (f.exists()) fail("${f.name} already exists")
        if (!f.mkdir()) fail("Couldn't create ${f.name}")
    }

    override fun createFile(path: String) {
        val f = File(path)
        val created = try {
            f.createNewFile()
        } catch (e: Exception) {
            fail("Couldn't create ${f.name}: ${e.message}")
        }
        if (!created) fail("${f.name} already exists")
    }

    override fun rename(from: String, to: String): Boolean = try {
        Os.rename(from, to)
        true
    } catch (_: Exception) {
        false
    }

    override fun delete(path: String) {
        val f = File(path)
        if (!deleteTree(f)) fail("Couldn't delete ${f.name}")
    }

    override fun openRead(path: String, id: Long): ParcelFileDescriptor {
        val input = try {
            FileInputStream(path)
        } catch (e: Exception) {
            fail("Can't read ${File(path).name}: ${e.message}")
        }
        val (read, write) = ParcelFileDescriptor.createPipe()
        lateinit var transfer: Transfer
        transfer = Transfer(
            thread(start = false, name = "read-$id") {
                try {
                    input.use { src -> ParcelFileDescriptor.AutoCloseOutputStream(write).use { src.copyTo(it, BUFFER) } }
                } catch (e: Exception) {
                    transfer.error = e.message ?: "Read failed"
                }
            },
        )
        transfers[id] = transfer
        transfer.worker.start()
        return read
    }

    override fun openWrite(path: String, id: Long): ParcelFileDescriptor {
        val output = try {
            FileOutputStream(path)
        } catch (e: Exception) {
            fail("Can't write ${File(path).name}: ${e.message}")
        }
        val (read, write) = ParcelFileDescriptor.createPipe()
        lateinit var transfer: Transfer
        transfer = Transfer(
            thread(start = false, name = "write-$id") {
                try {
                    output.use { dst ->
                        ParcelFileDescriptor.AutoCloseInputStream(read).use { it.copyTo(dst, BUFFER) }
                        dst.fd.sync()
                    }
                } catch (e: Exception) {
                    transfer.error = e.message ?: "Write failed"
                }
            },
        )
        transfers[id] = transfer
        transfer.worker.start()
        return write
    }

    override fun finish(id: Long): String {
        val transfer = transfers.remove(id) ?: return ""
        transfer.worker.join()
        return transfer.error ?: ""
    }

    override fun setLastModified(path: String, millis: Long) {
        File(path).setLastModified(millis)
    }

    override fun chmod(path: String, mode: Int) {
        try {
            Os.chmod(path, mode)
        } catch (e: Exception) {
            fail("Couldn't change permissions: ${e.message}")
        }
    }

    override fun chown(path: String, uid: Int, gid: Int) {
        try {
            Os.chown(path, uid, gid)
        } catch (e: Exception) {
            fail("Couldn't change owner: ${e.message}")
        }
    }

    override fun destroy() {
        exitProcess(0)
    }

    private fun deleteTree(f: File): Boolean {
        val link = try {
            OsConstants.S_ISLNK(Os.lstat(f.path).st_mode)
        } catch (_: Exception) {
            false
        }
        if (!link && f.isDirectory) {
            f.listFiles()?.forEach { if (!deleteTree(it)) return false }
        }
        return f.delete() || !existsNoFollow(f.path)
    }

    private fun existsNoFollow(path: String): Boolean = try {
        Os.lstat(path)
        true
    } catch (_: Exception) {
        false
    }

    private fun describe(path: String, name: String): String? {
        val own: StructStat = try {
            Os.lstat(path)
        } catch (_: Exception) {
            return null
        }
        val link = OsConstants.S_ISLNK(own.st_mode)
        val target: StructStat? = if (!link) own else try {
            Os.stat(path)
        } catch (_: Exception) {
            null
        }
        val isDir = target != null && OsConstants.S_ISDIR(target.st_mode)
        val type = (if (link) "l" else "") + (if (isDir) "d" else "f")
        val size = if (isDir) 0 else (target ?: own).st_size
        val modified = (target ?: own).st_mtime * 1000
        val mode = Integer.toOctalString(own.st_mode and 0xFFF)
        return "$type\t$size\t$modified\t$mode\t${escape(name)}"
    }

    private fun fail(message: String): Nothing = throw IllegalStateException(message)

    companion object {
        private const val BUFFER = 256 * 1024

        fun escape(name: String): String =
            name.replace("\\", "\\\\").replace("\n", "\\n").replace("\t", "\\t")

        fun unescape(text: String): String {
            if ('\\' !in text) return text
            val out = StringBuilder(text.length)
            var i = 0
            while (i < text.length) {
                val c = text[i]
                if (c == '\\' && i + 1 < text.length) {
                    when (text[i + 1]) {
                        'n' -> out.append('\n')
                        't' -> out.append('\t')
                        else -> out.append(text[i + 1])
                    }
                    i += 2
                } else {
                    out.append(c)
                    i++
                }
            }
            return out.toString()
        }
    }
}

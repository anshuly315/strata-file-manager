package app.strata.net

import app.strata.vfs.FileEntry
import app.strata.vfs.FileSystem
import app.strata.vfs.FileSystemException
import app.strata.vfs.Paths
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/** A [FileSystem] on another machine. "/" is the connection's start folder. */
abstract class RemoteFileSystem(protected val config: NetConfig) : FileSystem, Closeable {
    override val id: String = "net:${config.id}"

    /** The folder on the server that "/" stands for. */
    protected val base: String = NetConfig.cleanPath(config.path)

    /** A path inside this file system as the server knows it. */
    protected fun remote(path: String): String {
        val p = Paths.normalize(path)
        return if (base == "/") p else if (p == "/") base else base + p
    }

    protected fun rootEntry(): FileEntry = FileEntry("/", "", isDirectory = true, size = 0, lastModified = 0)

    protected fun checkName(name: String) {
        if (name.isBlank() || name == "." || name == ".." || name.contains('/') || name.contains('\\') || name.contains('\u0000')) {
            throw FileSystemException("\"$name\" isn't a valid name")
        }
    }

    /** Runs blocking network work off the main thread and turns its failures into plain messages. */
    protected suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { guarded(block) }

    protected fun <T> guarded(block: () -> T): T = try {
        block()
    } catch (e: FileSystemException) {
        throw e
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        throw FileSystemException(explain(e), e)
    }

    /** Tries the connection and returns normally if signing in and opening the start folder work. */
    suspend fun test() {
        list("/")
    }

    protected open fun explain(e: Exception): String = explainNetwork(config, e)

    companion object {
        fun explainNetwork(config: NetConfig, e: Throwable): String {
            val where = "${config.host}:${config.effectivePort}"
            var cause: Throwable? = e
            repeat(6) {
                when (val c = cause) {
                    is UnknownHostException -> return "Can't find ${config.host}. Check the address and that you're on the same network."
                    is ConnectException, is NoRouteToHostException -> return "Can't reach $where. Check the address, the port and that the server is on."
                    is SocketTimeoutException -> return "$where took too long to answer. Check that it is on and awake, then try again."
                    is SSLException -> return "The secure connection to ${config.host} failed: ${c.message ?: "certificate not accepted"}"
                    null -> return@repeat
                    else -> cause = c.cause
                }
            }
            val text = e.message?.trim().orEmpty()
            return when {
                text.isNotEmpty() -> text
                e is IOException -> "The connection to ${config.host} was lost"
                else -> "Something went wrong talking to ${config.host}"
            }
        }
    }
}

package app.strata.adb

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.RequiresApi
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Watches for one kind of adb service that this phone itself is offering, and reports its port.
 *
 * Only the port is taken from the network answer. A service counts as this phone's own when
 * something on the phone is listening on that port, so the address the phone reports about itself
 * (which can be an IPv6 form that is awkward to compare) never matters; callers connect to 127.0.0.1.
 *
 * [onPort] runs on the main thread with the port, or -1 once the service is gone.
 */
internal class AdbFinder(
    context: Context,
    private val type: String,
    private val onPort: (Int) -> Unit,
) {
    private val nsd: NsdManager? = context.applicationContext.getSystemService(NsdManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val onMain = Executor { main.post(it) }
    private var checker: ExecutorService? = null

    // Everything below is only touched on the main thread.
    private var running = false
    private var discovering = false
    private val ports = LinkedHashMap<String, Int>()
    private val watches = HashMap<String, Any>()
    private var reported = -1

    private val listener = object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(serviceType: String) = Unit
        override fun onDiscoveryStopped(serviceType: String) = Unit
        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit

        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
            Log.w("StrataAdb", "discovery of $serviceType failed: $errorCode")
            main.post { discovering = false }
        }

        override fun onServiceFound(info: NsdServiceInfo) {
            Log.i("StrataAdb", "found $type: ${info.serviceName}")
            main.post { found(info) }
        }

        override fun onServiceLost(info: NsdServiceInfo) {
            main.post { lost(info.serviceName) }
        }
    }

    fun start() {
        main.post {
            if (running || nsd == null) return@post
            running = true
            checker = Executors.newSingleThreadExecutor()
            try {
                nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener)
                discovering = true
            } catch (_: Exception) {
                discovering = false
            }
        }
    }

    fun stop() {
        main.post {
            if (!running) return@post
            running = false
            if (discovering) {
                discovering = false
                runCatching { nsd?.stopServiceDiscovery(listener) }
            }
            if (Build.VERSION.SDK_INT >= 34) {
                watches.values.forEach { unwatch(it) }
            }
            watches.clear()
            ports.clear()
            reported = -1
            checker?.shutdownNow()
            checker = null
        }
    }

    private fun found(info: NsdServiceInfo) {
        if (!running) return
        val name = info.serviceName ?: return
        if (Build.VERSION.SDK_INT >= 34) {
            if (watches.containsKey(name)) return
            val watching = runCatching { watch(info, name) }.isSuccess
            // If the newer way stays silent, ask the older way as well.
            main.postDelayed({ if (running && !ports.containsKey(name)) resolve(info, 0) }, if (watching) FALLBACK_MS else 0L)
        } else {
            resolve(info, 0)
        }
    }

    @RequiresApi(34)
    private fun watch(info: NsdServiceInfo, name: String) {
        val callback = object : NsdManager.ServiceInfoCallback {
            override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {
                watches.remove(name)
                if (running) resolve(info, 0)
            }

            override fun onServiceUpdated(updated: NsdServiceInfo) = resolved(name, updated.port)

            override fun onServiceLost() = lost(name)

            override fun onServiceInfoCallbackUnregistered() = Unit
        }
        nsd?.registerServiceInfoCallback(info, onMain, callback)
        watches[name] = callback
    }

    @RequiresApi(34)
    private fun unwatch(callback: Any) {
        runCatching { nsd?.unregisterServiceInfoCallback(callback as NsdManager.ServiceInfoCallback) }
    }

    @Suppress("DEPRECATION")
    private fun resolve(info: NsdServiceInfo, attempt: Int) {
        if (!running) return
        val name = info.serviceName ?: return
        try {
            nsd?.resolveService(
                info,
                object : NsdManager.ResolveListener {
                    override fun onResolveFailed(failed: NsdServiceInfo, errorCode: Int) {
                        // Usually "another resolve is still running": wait a moment and ask again.
                        if (attempt < RETRIES) main.postDelayed({ resolve(info, attempt + 1) }, RETRY_MS)
                    }

                    override fun onServiceResolved(done: NsdServiceInfo) {
                        val port = done.port
                        main.post { resolved(name, port) }
                    }
                },
            )
        } catch (_: Exception) {
            if (attempt < RETRIES) main.postDelayed({ resolve(info, attempt + 1) }, RETRY_MS)
        }
    }

    private fun resolved(name: String, port: Int) {
        if (!running || port <= 0 || ports[name] == port) return
        val worker = checker ?: return
        runCatching {
            worker.execute {
                // Another phone on the same Wi-Fi can offer the same kind of service; only ours is listening here.
                val ours = portBusy(port)
                Log.i("StrataAdb", "resolved $name on port $port, ours=$ours")
                main.post {
                    if (running && ours) {
                        ports[name] = port
                        report()
                    }
                }
            }
        }
    }

    private fun lost(name: String) {
        if (!running) return
        if (Build.VERSION.SDK_INT >= 34) watches.remove(name)?.let { unwatch(it) }
        if (ports.remove(name) != null) report()
    }

    private fun report() {
        val now = ports.values.lastOrNull() ?: -1
        if (now != reported) {
            reported = now
            onPort(now)
        }
    }

    companion object {
        const val PAIRING = "_adb-tls-pairing._tcp"
        const val CONNECT = "_adb-tls-connect._tcp"
        private const val RETRIES = 5
        private const val RETRY_MS = 400L
        private const val FALLBACK_MS = 3_000L

        /** True if something on this phone is already listening on [port]. */
        fun portBusy(port: Int): Boolean = try {
            ServerSocket().use { it.bind(InetSocketAddress("127.0.0.1", port), 1) }
            false
        } catch (_: IOException) {
            true
        } catch (_: Exception) {
            false
        }
    }
}

package app.strata.net

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * The door every server on the phone lets a device through. With [askFirst] on, a device that has
 * not been seen before waits here until the phone's owner says yes or no. It also knows whether
 * anything is connected, so sharing can turn itself off when nobody has used it for a while.
 */
class ShareGate(private val askFirst: Boolean = false, private val waitMillis: Long = 25_000) {
    private val allowed = ConcurrentHashMap.newKeySet<String>()
    private val refused = ConcurrentHashMap.newKeySet<String>()
    private val lock = Object()
    private val open = AtomicInteger(0)

    private val _waiting = MutableStateFlow<List<String>>(emptyList())

    /** Addresses of devices waiting for an answer, oldest first. */
    val waiting: StateFlow<List<String>> = _waiting.asStateFlow()

    /** When a device last connected or left. */
    @Volatile
    var lastUsed: Long = System.currentTimeMillis()
        private set

    /** How many connections are open right now. */
    val connections: Int get() = open.get()

    /** Devices let in since sharing started. */
    val known: Set<String> get() = allowed.toSet()

    /**
     * Whether the device at [address] may connect. Blocks while the owner is being asked; no
     * answer in time counts as no, but the question stays up so a later yes lets the next try in.
     */
    fun admit(address: String): Boolean {
        lastUsed = System.currentTimeMillis()
        if (!askFirst || isThisPhone(address)) return true
        if (address in allowed) return true
        if (address in refused) return false
        val until = System.currentTimeMillis() + waitMillis
        synchronized(lock) {
            if (address !in _waiting.value) _waiting.value = _waiting.value + address
            while (address !in allowed && address !in refused) {
                val left = until - System.currentTimeMillis()
                if (left <= 0) return false
                try {
                    lock.wait(left)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return false
                }
            }
        }
        return address in allowed
    }

    /** The owner's answer for a waiting device. */
    fun answer(address: String, allow: Boolean) {
        synchronized(lock) {
            if (allow) {
                refused -= address
                allowed += address
            } else {
                allowed -= address
                refused += address
            }
            _waiting.value = _waiting.value - address
            lock.notifyAll()
        }
    }

    /** A connection opened. Pair with [left]. */
    fun entered() {
        open.incrementAndGet()
        lastUsed = System.currentTimeMillis()
    }

    fun left() {
        if (open.decrementAndGet() < 0) open.set(0)
        lastUsed = System.currentTimeMillis()
    }

    /** True once nothing is connected and nothing has been for [millis]. */
    fun idleFor(millis: Long): Boolean = open.get() == 0 && System.currentTimeMillis() - lastUsed >= millis

    private fun isThisPhone(address: String) = address == "127.0.0.1" || address == "::1" || address == "0:0:0:0:0:0:0:1"
}

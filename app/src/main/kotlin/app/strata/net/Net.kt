package app.strata.net

import android.content.Context

/** The app's network storage: saved connections, and the file system that shows them under [ROOT]. */
object Net {
    /** Every connection is a folder under this path, e.g. "/net/Home NAS". */
    const val ROOT = "/net"

    @Volatile
    private var saved: NetStore? = null

    val store: NetStore get() = saved ?: error("Net.init has not run")

    val mounts: NetMounts = NetMounts(
        prefix = ROOT,
        configs = { saved?.connections ?: emptyList() },
        open = { config -> Remotes.open(config) { c, key -> saved?.setHostKey(c.id, key) } },
    )

    fun init(context: Context) {
        if (saved != null) return
        synchronized(this) {
            if (saved == null) {
                // Android ships a cut-down set of ciphers; SSH needs the full one.
                runCatching { Remotes.useFullCrypto() }
                saved = NetStore(context.applicationContext)
            }
        }
    }

    fun isRemote(path: String): Boolean = mounts.contains(path)

    fun folderOf(config: NetConfig): String = "$ROOT/${config.name}"
}

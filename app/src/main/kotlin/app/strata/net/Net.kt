package app.strata.net

import android.content.Context

/** The app's network storage: saved connections, and the file system that shows them under [ROOT]. */
object Net {
    /** A cloud tile on Home asked for this service's sign-in; the Network screen starts it on opening. */
    val pendingSignIn = kotlinx.coroutines.flow.MutableStateFlow<NetKind?>(null)

    /** Tools asked for "Share this phone": the Network screen opens straight on that page. */
    val pendingShare = kotlinx.coroutines.flow.MutableStateFlow(false)

    /** Every connection is a folder under this path, e.g. "/net/Home NAS". */
    const val ROOT = "/net"

    @Volatile
    private var saved: NetStore? = null

    val store: NetStore get() = saved ?: error("Net.init has not run")

    @Volatile
    private var context: Context? = null

    val mounts: NetMounts = NetMounts(
        prefix = ROOT,
        configs = { saved?.connections.orEmpty() + Unlocked.open },
        open = { config ->
            val context = context
            if (config.kind == NetKind.LOCKED) {
                // The encrypted folder may itself be on a server, so it is read through everything Strata reaches.
                LockedFolders.open(config, app.strata.ops.Operations.fs)
            } else if (config.kind == NetKind.DOCUMENTS && context != null) {
                SharedFolderFileSystem(context, config)
            } else if (config.kind == NetKind.BLUETOOTH && context != null) {
                BluetoothFileSystem(context, config)
            } else if (config.kind == NetKind.MTP && context != null) {
                MtpFileSystem(context, config)
            } else if (config.kind == NetKind.USBDRIVE && context != null) {
                UsbDriveFileSystem(context, config)
            } else if (config.kind == NetKind.GDRIVE && context != null) {
                DriveFileSystem(config, token = { GoogleDrive.token(context) }, onRejected = { GoogleDrive.rejected(context, it) })
            } else if (config.kind == NetKind.DROPBOX || config.kind == NetKind.ONEDRIVE) {
                Clouds.open(config) { saved }
            } else {
                Remotes.open(config) { c, key -> saved?.setHostKey(c.id, key) }
            }
        },
    )

    fun init(context: Context) {
        if (saved != null) return
        synchronized(this) {
            if (saved == null) {
                // Android ships a cut-down set of ciphers; SSH needs the full one.
                runCatching { Remotes.useFullCrypto() }
                this.context = context.applicationContext
                OfflineFiles.load(context.applicationContext)
                saved = NetStore(context.applicationContext)
            }
        }
    }

    fun isRemote(path: String): Boolean = mounts.contains(path)

    fun folderOf(config: NetConfig): String = "$ROOT/${config.name}"
}

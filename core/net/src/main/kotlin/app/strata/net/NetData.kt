package app.strata.net

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** How the phone shares its own files with other devices. */
@Serializable
data class ShareSetup(
    /** The folder to share; empty means the phone's main storage. */
    val folder: String = "",
    /** Further folders to share beside [folder]; each then shows under its own name. */
    val more: List<String> = emptyList(),
    val ftpPort: Int = 2121,
    val httpPort: Int = 8080,
    /** Empty means anyone on the network may connect. */
    val user: String = "",
    val password: String = "",
    val readOnly: Boolean = false,
    val sftpPort: Int = 2222,
    /** The port for FTP that only speaks encrypted. */
    val ftpsPort: Int = 2990,
    /** Ask on the phone before a device that hasn't connected before gets in. */
    val askFirst: Boolean = false,
    /** Stop sharing when nothing has connected for half an hour. */
    val autoOff: Boolean = false,
    /** Which servers to start again when the phone restarts: any of "web", "ftp", "sftp", "smb", "ftps", "dlna". */
    val onBoot: Set<String> = emptySet(),
    /** The port televisions fetch media from. */
    val dlnaPort: Int = 8200,
    /** Web sharing sends everything encrypted, with this phone's own certificate. */
    val webSecure: Boolean = false,
    /** The port for Windows sharing. Windows' own, 445, is out of reach for apps. */
    val smbPort: Int = 4450,
    /** With root: also answer on port 445, so that Windows finds the phone without being told a port. */
    val smbUsual: Boolean = false,
) {
    val ports: List<Int> get() = listOf(ftpPort, httpPort, sftpPort, ftpsPort, dlnaPort, smbPort)

    fun problem(): String? = when {
        ports.any { it !in 1024..65535 } -> "Ports must be between 1024 and 65535"
        ports.distinct().size != ports.size -> "Each server needs its own port"
        user.isNotEmpty() && password.isEmpty() -> "Set a password for $user, or clear the user name to let anyone in"
        else -> null
    }
}

/** Everything the Network screen keeps between launches. */
@Serializable
data class NetData(
    val connections: List<NetConfig> = emptyList(),
    val share: ShareSetup = ShareSetup(),
) {
    /** Adds or replaces a connection, keeping names unique because a name is also a folder. */
    fun with(config: NetConfig): NetData {
        val others = connections.filter { it.id != config.id }
        var name = config.name.trim()
        var n = 2
        while (others.any { it.name.equals(name, ignoreCase = true) }) name = "${config.name.trim()} (${n++})"
        val saved = config.copy(name = name)
        val at = connections.indexOfFirst { it.id == config.id }
        return copy(connections = if (at < 0) connections + saved else connections.toMutableList().also { it[at] = saved })
    }

    /** These connections and those of [older] that aren't among them; a name in use gets a number. */
    fun joinedWith(older: NetData): NetData {
        val have = connections.map { it.id }.toSet()
        val all = older.connections.filter { it.id !in have }.fold(this) { data, c -> data.with(c) }
        return if (share == ShareSetup()) all.copy(share = older.share) else all
    }

    fun without(id: String): NetData = copy(connections = connections.filter { it.id != id })

    fun encode(): String = json.encodeToString(serializer(), this)

    companion object {
        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = false
        }

        /** Reads saved data; anything unreadable counts as nothing saved. */
        fun decode(text: String): NetData = try {
            json.decodeFromString(serializer(), text)
        } catch (_: Exception) {
            NetData()
        }
    }
}

package app.strata.net

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** How the phone shares its own files with other devices. */
@Serializable
data class ShareSetup(
    /** The folder to share; empty means the phone's main storage. */
    val folder: String = "",
    val ftpPort: Int = 2121,
    val httpPort: Int = 8080,
    /** Empty means anyone on the network may connect. */
    val user: String = "",
    val password: String = "",
    val readOnly: Boolean = false,
) {
    fun problem(): String? = when {
        ftpPort !in 1024..65535 || httpPort !in 1024..65535 -> "Ports must be between 1024 and 65535"
        ftpPort == httpPort -> "FTP and web sharing need different ports"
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

package app.strata.net

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

/**
 * A person's own key for Google Drive: an OAuth client of the type "Desktop app", made in their own Google Cloud project.
 * Google only lets an app into a whole Drive after a long review of whoever runs its key. With a key of their own,
 * each person is that somebody, and nobody else's use or review matters.
 *
 * It is saved with the connection, encrypted like every password: [NetConfig.domain] holds the id, privateKey the secret.
 */
data class GoogleKey(val id: String, val secret: String) {
    /** What is wrong with it, in words, or null when it can be tried. */
    fun problem(): String? = when {
        id.isBlank() || secret.isBlank() -> "Paste both the ID and the secret"
        !id.endsWith(ID_ENDING) -> "The client ID should end in $ID_ENDING"
        id.any { it.isWhitespace() } || secret.any { it.isWhitespace() } -> "There is a space in the middle of the ID or the secret. Copy it again"
        else -> null
    }

    companion object {
        const val ID_ENDING = ".apps.googleusercontent.com"

        fun of(config: NetConfig): GoogleKey? =
            if (config.kind == NetKind.GDRIVE && config.domain.isNotEmpty()) GoogleKey(config.domain, config.privateKey) else null

        /** The key in the file Google offers to download beside a new client, or null when [text] isn't one for a desktop app. */
        fun fromFile(text: String): GoogleKey? = runCatching {
            val o = Json.parseToJsonElement(text.trim()).jsonObject["installed"]!!.jsonObject
            fun part(name: String) = (o[name] as JsonPrimitive).contentOrNull!!.trim()
            GoogleKey(part("client_id"), part("client_secret"))
        }.getOrNull()
    }
}

/** The sign-in for Google Drive with the person's own [key]. */
fun googleApp(key: GoogleKey) = OAuthApp(
    service = "Google",
    authorizeUrl = "https://accounts.google.com/o/oauth2/v2/auth",
    tokenUrl = "https://oauth2.googleapis.com/token",
    clientId = key.id,
    // Everything in the account's Drive, as a file manager needs.
    scope = "https://www.googleapis.com/auth/drive",
    // Google hands out a lasting sign-in only when asked for one, and after the first time only when it asks the person again.
    extra = mapOf("access_type" to "offline", "prompt" to "consent"),
    // Google wants a desktop app's secret with every request, though it doesn't treat it as one.
    clientSecret = key.secret,
    expired = "Google ended this sign-in. Open Network, tap Add Google Drive and sign in again. If it happens every week, " +
        "your Google project is still in Testing: on its Audience page, tap Publish app",
)

/**
 * The saved places this new sign-in belongs to, with its key and sign-in put in: the same account's My Drive and its
 * shared drives. Empty when the account is new here (or Google didn't say whose it is).
 */
fun NetConfig.renews(saved: List<NetConfig>): List<NetConfig> =
    if (kind != NetKind.GDRIVE || user.isEmpty()) emptyList()
    else saved.filter { it.kind == kind && it.user.equals(user, ignoreCase = true) }
        .sortedBy { it.share.isNotEmpty() }
        .map { it.copy(password = password, domain = domain, privateKey = privateKey) }

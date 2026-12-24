package app.strata.net

import android.content.Context
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Somebody files can be locked for. Their key is public; nothing here is secret. */
data class Person(val name: String, val key: String)

/** This phone's own age key, sealed by Android's key store, and the public keys of others. Neither is in the settings backup. */
object PeopleKeys {
    var people by mutableStateOf(emptyList<Person>())
        private set

    private fun prefs(context: Context) = context.getSharedPreferences("peoplekeys", Context.MODE_PRIVATE)

    fun load(context: Context) {
        people = prefs(context).getString("people", "").orEmpty().split('\n').mapNotNull { line ->
            line.split('\t').takeIf { it.size == 2 && Age.isPublic(it[1]) }?.let { Person(it[0], it[1]) }
        }
    }

    fun hasOwn(context: Context): Boolean = prefs(context).contains("own")

    /** My secret key, made the first time. Throws if Android can no longer open the one kept here. */
    @Synchronized
    fun secret(context: Context): String {
        prefs(context).getString("own", null)?.let { kept ->
            return runCatching { String(Vault.open(Base64.decode(kept, Base64.NO_WRAP))) }.getOrNull()?.takeIf { Age.publicOf(it) != null }
                ?: throw java.io.IOException("Android can't open your key any more. Bring it back from your copy.")
        }
        return Age.newSecret().also { keep(context, it) }
    }

    private fun keep(context: Context, secret: String) {
        prefs(context).edit().putString("own", Base64.encodeToString(Vault.seal(secret.toByteArray()), Base64.NO_WRAP)).commit()
    }

    /** Takes over a key from a copy: the first line in [text] that is one. */
    fun bringBack(context: Context, text: String): Boolean {
        val secret = text.lines().map { it.trim() }.firstOrNull { Age.publicOf(it) != null } ?: return false
        keep(context, secret)
        return true
    }

    /** Says what is wrong, or null once [name] is added. */
    fun add(context: Context, name: String, key: String): String? {
        val tidy = name.trim().replace(Regex("\\s+"), " ").take(60)
        val public = key.trim().lowercase()
        return when {
            tidy.isEmpty() -> "Give them a name"
            Age.publicOf(key.trim()) != null -> "That is a secret key. Ask them for the one that starts with age1, and tell them to make a new key."
            !Age.isPublic(public) -> "That isn't a key. It should start with age1."
            people.any { it.name.equals(tidy, ignoreCase = true) } -> "There is already somebody with that name"
            else -> { store(context, people + Person(tidy, public)); null }
        }
    }

    fun remove(context: Context, person: Person) = store(context, people - person)

    private fun store(context: Context, list: List<Person>) {
        people = list.sortedBy { it.name.lowercase() }
        prefs(context).edit().putString("people", people.joinToString("\n") { "${it.name}\t${it.key}" }).apply()
    }
}

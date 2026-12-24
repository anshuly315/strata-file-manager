package app.strata.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Asks for the Terminal, Logcat or Licences screen from anywhere; StrataActivity opens it and clears the ask. */
object ShellNav {
    enum class Kind { TERMINAL, LOGCAT, LICENCES, SSH }
    data class Ask(val kind: Kind, val dir: String? = null)

    var ask by mutableStateOf<Ask?>(null)

    fun terminal(dir: String? = null) { ask = Ask(Kind.TERMINAL, dir) }
    /** A command line on the saved server with this id. */
    fun ssh(id: String) { ask = Ask(Kind.SSH, id) }
    fun logcat() { ask = Ask(Kind.LOGCAT) }
    fun licences() { ask = Ask(Kind.LICENCES) }
}

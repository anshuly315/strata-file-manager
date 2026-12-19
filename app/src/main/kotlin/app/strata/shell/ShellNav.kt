package app.strata.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Asks for the Terminal, Logcat or Licences screen from anywhere; MainActivity opens it and clears the ask. */
object ShellNav {
    enum class Kind { TERMINAL, LOGCAT, LICENCES }
    data class Ask(val kind: Kind, val dir: String? = null)

    var ask by mutableStateOf<Ask?>(null)

    fun terminal(dir: String? = null) { ask = Ask(Kind.TERMINAL, dir) }
    fun logcat() { ask = Ask(Kind.LOGCAT) }
    fun licences() { ask = Ask(Kind.LICENCES) }
}

package app.strata.skin

import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Folder colours the person chose: one for every folder, and one each for single folders.
 * [set] stores a colour ("#RRGGBB", or null to clear) for the given folder paths.
 */
@Stable
class FolderColors(
    val all: Color? = null,
    val byPath: Map<String, Color> = emptyMap(),
    /** The same single-folder colours as text, for showing which one is chosen. */
    val hexes: Map<String, String> = emptyMap(),
    val set: (paths: List<String>, hex: String?) -> Unit = { _, _ -> },
) {
    /** The chosen colour for the folder at [path], or null if it should take the skin's. */
    fun colorFor(path: String): Color? = byPath[path] ?: all
}

val LocalFolderColors = staticCompositionLocalOf { FolderColors() }

/** Colours offered for folders: the named colours plus three desktop folder colours. */
val FolderColourChoices: List<Pair<String, String>> =
    listOf("Sky" to "#3D9BF0", "Amber" to "#F2B63C", "Tangerine" to "#E95420") + NamedColours +
        listOf("Teal" to "#009688", "Brown" to "#795548", "Graphite" to "#607D8B")

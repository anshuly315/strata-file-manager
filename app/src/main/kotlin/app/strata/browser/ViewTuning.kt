package app.strata.browser

import app.strata.feel.ChoiceChip
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.strata.motion.MovingDialog

/**
 * How lists and grids are set out, beyond the icon size that pinching changes: the size of the
 * names, the room between items and how many lines a name may take in the grid. The same choices
 * macOS Finder gives under View Options (icon size, grid spacing, text size) and MiXplorer under
 * its view settings.
 */
object ViewTuning {
    private const val PREFS = "viewtuning"
    val TEXT_SCALES = listOf("Small" to 0.88f, "Normal" to 1f, "Large" to 1.14f, "Larger" to 1.3f, "Largest" to 1.5f)
    val SPACINGS = listOf("Tight", "Normal", "Roomy")

    var textScale by mutableFloatStateOf(1f)
        private set
    var spacing by mutableIntStateOf(1)
        private set
    var nameLines by mutableIntStateOf(2)
        private set
    /** App icons and content symbols on folders (see FolderBadges). */
    var folderBadges by androidx.compose.runtime.mutableStateOf(true)
        private set
    /** Folders coloured by what they are for (see FolderTypes). */
    var folderTypes by androidx.compose.runtime.mutableStateOf(true)
        private set
    /**
     * Icon pictures left in folders by other apps (MiXplorer's .foldericon, icon.png). Off by default, so
     * every folder is drawn by the same icon pack.
     */
    var folderIconFiles by androidx.compose.runtime.mutableStateOf(false)
        private set
    /** Photos, videos and apps show their own small pictures. Off: icons only, as MiXplorer's "Show thumbnails". */
    var thumbnails by androidx.compose.runtime.mutableStateOf(true)
        private set
    /** Small pictures fill their square, cropped. Off: the whole picture, fitted inside. */
    var cropThumbnails by androidx.compose.runtime.mutableStateOf(true)
        private set
    /** A picked file keeps its icon or picture with a small tick on its corner. Off: a big tick covers it. */
    var cornerTick by androidx.compose.runtime.mutableStateOf(true)
        private set
    private var loaded = false

    /** Reads the settings; [force] reads them again, as after restoring a settings backup. */
    fun load(context: Context, force: Boolean = false) {
        if (loaded && !force) return
        loaded = true
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        textScale = p.getFloat("text", 1f)
        spacing = p.getInt("spacing", 1).coerceIn(0, 2)
        nameLines = p.getInt("lines", 2).coerceIn(1, 3)
        folderBadges = p.getBoolean("badges", true)
        folderTypes = p.getBoolean("types", true)
        folderIconFiles = p.getBoolean("iconfiles", false)
        thumbnails = p.getBoolean("thumbnails", true)
        cropThumbnails = p.getBoolean("cropThumbs", true)
        cornerTick = p.getBoolean("cornerTick", true)
    }

    fun setCornerTick(context: Context, on: Boolean) {
        cornerTick = on
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("cornerTick", on).apply()
    }

    fun setThumbnails(context: Context, show: Boolean = thumbnails, crop: Boolean = cropThumbnails) {
        thumbnails = show
        cropThumbnails = crop
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("thumbnails", show).putBoolean("cropThumbs", crop).apply()
    }

    fun setFolderIconFiles(context: Context, on: Boolean) {
        folderIconFiles = on
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("iconfiles", on).apply()
    }

    /** One text size bigger (+1) or smaller (-1), as from an up-and-down pinch. True if it changed. */
    fun stepText(context: Context, step: Int): Boolean {
        val now = TEXT_SCALES.indices.minBy { kotlin.math.abs(TEXT_SCALES[it].second - textScale) }
        val next = (now + step).coerceIn(0, TEXT_SCALES.lastIndex)
        if (next == now) return false
        set(context, text = TEXT_SCALES[next].second)
        return true
    }

    fun set(context: Context, text: Float = textScale, space: Int = spacing, lines: Int = nameLines) {
        textScale = text
        spacing = space
        nameLines = lines
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putFloat("text", text).putInt("spacing", space).putInt("lines", lines).apply()
    }

    fun setFolderBadges(context: Context, on: Boolean) {
        folderBadges = on
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("badges", on).apply()
    }

    fun setFolderTypes(context: Context, on: Boolean) {
        folderTypes = on
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("types", on).apply()
    }

    /** The gap between grid tiles. */
    val gridGap: Dp get() = listOf(0.dp, 4.dp, 14.dp)[spacing]
    /** The room above and below what is in a grid tile. */
    val gridPad: Dp get() = listOf(3.dp, 6.dp, 10.dp)[spacing]
    /** The room above and below what is in a list row. */
    val rowPad: Dp get() = listOf(2.dp, 6.dp, 12.dp)[spacing]
    /** Rows can be lower than the skin's height when set tight, and are taller when roomy. */
    val rowHeightScale: Float get() = listOf(0.82f, 1f, 1.15f)[spacing]
}

/** The choices of [ViewTuning]. They apply as they are tapped, so the list behind shows the result. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ViewOptionsDialog(view: app.strata.ViewMode, onResize: (step: Int, vertical: Boolean) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    MovingDialog(
        onDismissRequest = onDismiss,
        title = { Text("View options") },
        text = {
            Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // The same steps as pinching, named for the view that is open.
                val grid = view == app.strata.ViewMode.GRID || view == app.strata.ViewMode.GALLERY
                Label(if (grid) "Columns" else "Row size")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.AssistChip(onClick = { onResize(-1, false) }, label = { Text(if (grid) "More, smaller" else "Smaller") })
                    androidx.compose.material3.AssistChip(onClick = { onResize(1, false) }, label = { Text(if (grid) "Fewer, bigger" else "Bigger") })
                }
                if (view == app.strata.ViewMode.GRID) {
                    Label("Icon size in each tile")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        androidx.compose.material3.AssistChip(onClick = { onResize(-1, true) }, label = { Text("Smaller") })
                        androidx.compose.material3.AssistChip(onClick = { onResize(1, true) }, label = { Text("Bigger") })
                    }
                }
                Text(
                    when (view) {
                        app.strata.ViewMode.GRID -> "Or pinch with two fingers: sideways for columns, up and down for the size of names."
                        app.strata.ViewMode.GALLERY -> "Or pinch with two fingers, either way, for more or fewer pictures across."
                        app.strata.ViewMode.DETAILS -> "Or pinch with two fingers: sideways for row size, up and down for the size of names. The table stays a table."
                        app.strata.ViewMode.COMPACT -> "Or pinch with two fingers: spreading them sideways goes to the bigger List view, up and down changes the size of names."
                        app.strata.ViewMode.LIST -> "Or pinch with two fingers: sideways for row size (past the smallest goes to Compact), up and down for the size of names."
                        app.strata.ViewMode.MINIMAL -> "Names only. Spreading two fingers sideways goes to the bigger Compact view."
                        app.strata.ViewMode.WRAPPED -> "Long names run on to more lines. Pinch sideways for row size, up and down for the size of names."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Label("Text size")
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((label, scale) in ViewTuning.TEXT_SCALES) {
                        ChoiceChip(selected = ViewTuning.textScale == scale, onClick = { ViewTuning.set(context, text = scale) }, label = { Text(label, maxLines = 1) })
                    }
                }
                Label("Spacing")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ViewTuning.SPACINGS.forEachIndexed { i, label ->
                        ChoiceChip(selected = ViewTuning.spacing == i, onClick = { ViewTuning.set(context, space = i) }, label = { Text(label) })
                    }
                }
                Label("Lines for a name in the grid")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (n in 1..3) {
                        ChoiceChip(selected = ViewTuning.nameLines == n, onClick = { ViewTuning.set(context, lines = n) }, label = { Text("$n") })
                    }
                }
                Label("Thumbnails")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChoiceChip(selected = ViewTuning.thumbnails, onClick = { ViewTuning.setThumbnails(context, show = true) }, label = { Text("Show") })
                    ChoiceChip(selected = !ViewTuning.thumbnails, onClick = { ViewTuning.setThumbnails(context, show = false) }, label = { Text("Icons only") })
                }
                if (ViewTuning.thumbnails) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChoiceChip(selected = ViewTuning.cropThumbnails, onClick = { ViewTuning.setThumbnails(context, crop = true) }, label = { Text("Fill the square") })
                    ChoiceChip(selected = !ViewTuning.cropThumbnails, onClick = { ViewTuning.setThumbnails(context, crop = false) }, label = { Text("Whole picture") })
                }
                Label("Picked files")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChoiceChip(selected = ViewTuning.cornerTick, onClick = { ViewTuning.setCornerTick(context, true) }, label = { Text("Small tick") })
                    ChoiceChip(selected = !ViewTuning.cornerTick, onClick = { ViewTuning.setCornerTick(context, false) }, label = { Text("Big tick") })
                }
                Label("Folder colours")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChoiceChip(selected = ViewTuning.folderTypes, onClick = { ViewTuning.setFolderTypes(context, true) }, label = { Text("By type") })
                    ChoiceChip(selected = !ViewTuning.folderTypes, onClick = { ViewTuning.setFolderTypes(context, false) }, label = { Text("One colour") })
                }
                Label("Marks on folders")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChoiceChip(selected = ViewTuning.folderBadges, onClick = { ViewTuning.setFolderBadges(context, true) }, label = { Text("App and content") })
                    ChoiceChip(selected = !ViewTuning.folderBadges, onClick = { ViewTuning.setFolderBadges(context, false) }, label = { Text("None") })
                }
                Label("Folder icons")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChoiceChip(selected = !ViewTuning.folderIconFiles, onClick = { ViewTuning.setFolderIconFiles(context, false) }, label = { Text("All alike") })
                    ChoiceChip(selected = ViewTuning.folderIconFiles, onClick = { ViewTuning.setFolderIconFiles(context, true) }, label = { Text("Pictures in folders") })
                }
                Text(
                    "Pictures in folders: some apps leave an icon picture in a folder (MiXplorer's .foldericon, icon.png). Those show instead of the icon pack.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        dismissButton = { TextButton(onClick = { ViewTuning.set(context, 1f, 1, 2) }) { Text("Reset") } },
    )
}

@Composable
private fun Label(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
}

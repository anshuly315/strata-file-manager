package app.strata.browser

import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.ExperimentalMaterial3Api
import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.strata.motion.MovingDialog

/** One thing a menu can do. [group] sets where the dividers fall while the menu is in its own order. */
class MenuEntry(val id: String, val label: String, val icon: ImageVector, val group: Int, val onClick: () -> Unit)

/**
 * The order of a menu's items and which are hidden, set by the person, as MiXplorer lets its menus
 * be arranged. Kept per menu by name. Items the person has not placed keep their usual place.
 */
object MenuLayout {
    private const val PREFS = "menulayout"
    private var version by mutableStateOf(0)

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun order(context: Context, menu: String) = prefs(context).getString("$menu.order", null)?.split('|').orEmpty()
    /** What a menu leaves out before the person has arranged it: Simple mode's menus start short. */
    private val startHidden: Map<String, Set<String>> = mapOf(
        "selection.simple" to setOf(
            "invert", "selectByName", "openAs", "editText", "nearby", "tags", "colour", "pin", "explore", "compare", "resize",
            "joinPdfs", "join", "split", "openLocked", "lock", "shred", "copyPath", "copyName", "toOther", "moveOther",
        ),
    )

    private fun hidden(context: Context, menu: String): Set<String> =
        prefs(context).getStringSet("$menu.hidden", null) ?: startHidden[menu].orEmpty()

    /** True once the person has arranged this menu themselves. */
    fun isChanged(context: Context, menu: String): Boolean {
        version
        return order(context, menu).isNotEmpty() || prefs(context).contains("$menu.hidden")
    }

    /** [entries] in the person's order; hidden ones left out unless [all]. */
    fun arrange(context: Context, menu: String, entries: List<MenuEntry>, all: Boolean = false): List<MenuEntry> {
        version
        val order = order(context, menu)
        val hidden = hidden(context, menu)
        val placed = entries.sortedBy { e -> order.indexOf(e.id).let { if (it < 0) order.size + entries.indexOf(e) else it } }
        return if (all) placed else placed.filter { it.id !in hidden }
    }

    fun isHidden(context: Context, menu: String, id: String): Boolean { version; return id in hidden(context, menu) }

    fun setHidden(context: Context, menu: String, id: String, hide: Boolean) {
        val now = hidden(context, menu).toMutableSet().apply { if (hide) add(id) else remove(id) }
        prefs(context).edit().putStringSet("$menu.hidden", now).apply()
        version++
    }

    fun setOrder(context: Context, menu: String, ids: List<String>) {
        prefs(context).edit().putString("$menu.order", ids.joinToString("|")).apply()
        version++
    }

    /** The ids placed on the bar instead of in the menu, or [default] until the person chooses. */
    fun dock(context: Context, menu: String, default: Set<String>): Set<String> {
        version
        return prefs(context).getStringSet("$menu.dock", null) ?: default
    }

    /** Puts [id] on the bar, in the menu or nowhere. */
    fun place(context: Context, menu: String, id: String, zone: Zone, default: Set<String>) {
        val dock = dock(context, menu, default).toMutableSet().apply { if (zone == Zone.BAR) add(id) else remove(id) }
        prefs(context).edit().putStringSet("$menu.dock", dock).apply()
        setHidden(context, menu, id, zone == Zone.OFF)
    }

    fun reset(context: Context, menu: String) {
        prefs(context).edit().remove("$menu.order").remove("$menu.hidden").remove("$menu.dock").apply()
        version++
    }
}

/** Where an action sits: on the bar, in the More menu, or nowhere. */
enum class Zone(val label: String) { BAR("Bar"), MENU("Menu"), OFF("Off") }

/**
 * Ticks choose which items the menu shows; the arrows move one up or down. With [dock], each item
 * instead goes on the bar (up to [dockMax]), in the menu, or nowhere, and the bar keeps the list's order.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MenuEditDialog(menu: String, entries: List<MenuEntry>, onDismiss: () -> Unit, dock: Set<String>? = null, dockMax: Int = 5) {
    val context = LocalContext.current
    val shown = MenuLayout.arrange(context, menu, entries, all = true)
    if (dock != null) {
        val onBar = MenuLayout.dock(context, menu, dock)
        MovingDialog(
            onDismissRequest = onDismiss,
            title = { Text("Arrange the selection bar") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        "Bar: a button along the bottom (up to $dockMax). Menu: under More. Off: hidden. The arrows change the order. Buttons that don't fit what's selected are left out.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    shown.forEachIndexed { i, entry ->
                        val zone = when {
                            entry.id in onBar -> Zone.BAR
                            MenuLayout.isHidden(context, menu, entry.id) -> Zone.OFF
                            else -> Zone.MENU
                        }
                        fun move(by: Int) {
                            val ids = shown.map { it.id }.toMutableList()
                            ids.add(i + by, ids.removeAt(i))
                            MenuLayout.setOrder(context, menu, ids)
                        }
                        // The name and the arrows on one line, where to put it underneath: the switch needs the width.
                        Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(entry.icon, contentDescription = null, modifier = Modifier.size(20.dp))
                                Text(entry.label, Modifier.weight(1f).padding(start = 10.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                                IconButton(onClick = { move(-1) }, enabled = i > 0, modifier = Modifier.size(32.dp)) { Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Move ${entry.label} up") }
                                IconButton(onClick = { move(1) }, enabled = i < shown.lastIndex, modifier = Modifier.size(32.dp)) { Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Move ${entry.label} down") }
                            }
                            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(start = 30.dp, top = 2.dp)) {
                                Zone.entries.forEachIndexed { z, choice ->
                                    SegmentedButton(
                                        selected = zone == choice,
                                        onClick = { MenuLayout.place(context, menu, entry.id, choice, dock) },
                                        enabled = choice != Zone.BAR || zone == Zone.BAR || onBar.size < dockMax,
                                        shape = SegmentedButtonDefaults.itemShape(z, Zone.entries.size),
                                        icon = {},
                                        label = { Text(choice.label, style = MaterialTheme.typography.labelMedium, maxLines = 1) },
                                        modifier = Modifier.height(34.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
            dismissButton = { TextButton(onClick = { MenuLayout.reset(context, menu) }) { Text("Reset") } },
        )
        return
    }
    MovingDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit menu") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Untick what you don't use. The arrows change the order.", style = MaterialTheme.typography.bodyMedium)
                shown.forEachIndexed { i, entry ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = !MenuLayout.isHidden(context, menu, entry.id),
                            onCheckedChange = { MenuLayout.setHidden(context, menu, entry.id, !it) },
                        )
                        Icon(entry.icon, contentDescription = null, modifier = Modifier.size(20.dp))
                        Text(entry.label, Modifier.weight(1f).padding(start = 12.dp), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                        fun move(by: Int) {
                            val ids = shown.map { it.id }.toMutableList()
                            ids.add(i + by, ids.removeAt(i))
                            MenuLayout.setOrder(context, menu, ids)
                        }
                        IconButton(onClick = { move(-1) }, enabled = i > 0) { Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Move ${entry.label} up") }
                        IconButton(onClick = { move(1) }, enabled = i < shown.lastIndex) { Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Move ${entry.label} down") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        dismissButton = { TextButton(onClick = { MenuLayout.reset(context, menu) }) { Text("Reset") } },
    )
}

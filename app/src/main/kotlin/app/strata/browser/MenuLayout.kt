package app.strata.browser

import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.ExperimentalMaterial3Api
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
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
            "invert", "selectByName", "selectBetween", "sameType", "onlyFiles", "changeDate", "organise", "openAs", "editText", "nearby", "tags", "colour", "pin", "explore", "compare", "resize",
            "joinPdfs", "join", "split", "songTags", "print", "checksumWrite", "openLocked", "lock", "lockFor", "shred", "copyPath", "copyName", "toOther", "moveOther",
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
            title = { Text("Selection bar") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        "Tap the label to switch Bar (along the bottom, up to $dockMax), Menu (under More) or Off. Drag a row to reorder.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    app.strata.ui.ArrangeList(
                        items = shown,
                        idOf = { it.id },
                        label = { it.label },
                        onMove = { from, to -> MenuLayout.setOrder(context, menu, shown.map { it.id }.toMutableList().apply { add(to, removeAt(from)) }) },
                        modifier = Modifier.padding(top = 10.dp),
                        dim = { MenuLayout.isHidden(context, menu, it.id) && it.id !in onBar },
                        note = { null },
                        leading = { Icon(it.icon, contentDescription = null, modifier = Modifier.size(20.dp)) },
                        compact = true,
                        trailing = { entry ->
                            val zone = when {
                                entry.id in onBar -> Zone.BAR
                                MenuLayout.isHidden(context, menu, entry.id) -> Zone.OFF
                                else -> Zone.MENU
                            }
                            // One tap moves it on: Bar, then Menu, then Off, then Bar again (Bar is skipped when the bar is full).
                            val next = Zone.entries.let { all ->
                                var n = all[(all.indexOf(zone) + 1) % all.size]
                                if (n == Zone.BAR && onBar.size >= dockMax) n = all[(all.indexOf(n) + 1) % all.size]
                                n
                            }
                            val colors = app.strata.skin.LocalSkin.current.colors
                            val on = zone == Zone.BAR
                            androidx.compose.foundation.layout.Box(
                                Modifier
                                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
                                    .background(if (on) colors.accent.copy(alpha = 0.22f) else colors.text.copy(alpha = 0.08f))
                                    .clickable(onClickLabel = "Move to ${next.label}") { MenuLayout.place(context, menu, entry.id, next, dock) }
                                    .padding(horizontal = 14.dp, vertical = 7.dp),
                            ) {
                                Text(zone.label, style = MaterialTheme.typography.labelLarge, color = if (on) colors.accent else colors.textSecondary, maxLines = 1)
                            }
                        },
                    )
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
                app.strata.ui.ArrangeHint(showHide = true, modifier = Modifier.padding(bottom = 8.dp))
                app.strata.ui.ArrangeList(
                    items = shown,
                    idOf = { it.id },
                    label = { it.label },
                    onMove = { from, to -> MenuLayout.setOrder(context, menu, shown.map { it.id }.toMutableList().apply { add(to, removeAt(from)) }) },
                    shown = { !MenuLayout.isHidden(context, menu, it.id) },
                    onShow = { entry, show -> MenuLayout.setHidden(context, menu, entry.id, !show) },
                    leading = { Icon(it.icon, contentDescription = null, modifier = Modifier.size(20.dp)) },
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        dismissButton = { TextButton(onClick = { MenuLayout.reset(context, menu) }) { Text("Reset") } },
    )
}

package app.strata.settings

import androidx.compose.material.icons.filled.Check
import app.strata.feel.ChoiceChip
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import app.strata.feel.picks
import app.strata.feel.turns
import app.strata.ui.readingWidth
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.strata.feel.FeelStore
import app.strata.feel.FeelSwitch
import app.strata.feel.LocalFeel
import app.strata.feel.SwipeChoice
import app.strata.skin.IconRole
import app.strata.skin.LocalSkin
import app.strata.skin.PackIcon
import app.strata.skin.SkinBackdrop
import app.strata.skin.barTitle
import app.strata.skin.skinCard
import app.strata.skin.skinTopBarColors
import kotlinx.coroutines.launch
import app.strata.skin.SkinOutlinedButton
import app.strata.skin.SkinTonalButton

/**
 * Where the bars and panels are arranged, as Refile's Customize screen: the title bar's shortcuts, the
 * round button or a bottom toolbar, what a row swipe does, and the side panel's sections.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CustomiseScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val colors = LocalSkin.current.colors
    val feel = LocalFeel.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    fun say(text: String) { scope.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(text) } }

    SkinBackdrop {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = colors.text,
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                TopAppBar(
                    colors = skinTopBarColors(),
                    navigationIcon = {
                        IconButton(onClick = onBack) { PackIcon(IconRole.BACK, Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                    },
                    title = { Text(barTitle("Customise")) },
                )
            },
        ) { padding ->
            Column(
                Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).then(Modifier.readingWidth()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Block("Title bar", "Up to ${Customise.MAX_TITLE_ICONS} shortcuts beside Search and Sort in every folder. The rest stay in ⋮.") {
                    FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (icon in TitleIcon.entries) {
                            FilterChip(
                                selected = icon in Customise.titleIcons,
                                onClick = {
                                    if (!Customise.toggleTitleIcon(context, icon)) say("The title bar holds up to ${Customise.MAX_TITLE_ICONS} shortcuts")
                                },
                                label = { Text(icon.label) },
                            )
                        }
                    }
                }

                Block("Layout", "A quick start; everything below can still be changed one by one.") {
                    FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChoiceChip(
                            selected = !Customise.titleAtBottom && !AppSettings.bottomToolbar && !AppSettings.floatingBar,
                            onClick = { Customise.useUsualLayout(context) },
                            label = { Text("Usual") },
                        )
                        ChoiceChip(
                            selected = Customise.isMixplorer,
                            onClick = { Customise.useMixplorerLayout(context) },
                            label = { Text("MiXplorer") },
                        )
                    }
                    Text(
                        if (Customise.isMixplorer) "The folder's name and what it holds along the bottom, under a slim bar of symbols"
                        else "Usual: the title at the top and the round button. MiXplorer: the title at the bottom under a slim bar of symbols",
                        style = MaterialTheme.typography.bodySmall, color = colors.textSecondary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }

                Block("Top of a folder", "") {
                    Row(Modifier.fillMaxWidth().turns(Customise.topBarHides) { Customise.setTopBarHides(context, it) }.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Hide the top bar while scrolling", style = MaterialTheme.typography.bodyLarge)
                            Text("It slides away as you scroll down and returns when you scroll up", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                        }
                        FeelSwitch(checked = Customise.topBarHides, onCheckedChange = null, modifier = Modifier.padding(start = 12.dp))
                    }
                    Row(Modifier.fillMaxWidth().turns(Customise.tabsAtBottom) { Customise.setTabsAtBottom(context, it) }.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Tabs at the bottom", style = MaterialTheme.typography.bodyLarge)
                            Text("Above the bottom bar, in reach of your thumb, instead of under the title", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                        }
                        FeelSwitch(checked = Customise.tabsAtBottom, onCheckedChange = null, modifier = Modifier.padding(start = 12.dp))
                    }
                    Row(Modifier.fillMaxWidth().turns(Customise.titleAtBottom) { Customise.setTitleAtBottom(context, it) }.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Title bar at the bottom", style = MaterialTheme.typography.bodyLarge)
                            Text("The folder's name, menu and search along the bottom, in reach of one thumb", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                        }
                        FeelSwitch(checked = Customise.titleAtBottom, onCheckedChange = null, modifier = Modifier.padding(start = 12.dp))
                    }
                }

                Block("Bottom of a folder", "") {
                    Text("Bottom bar", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 16.dp, top = 4.dp))
                    Text(
                        when {
                            AppSettings.floatingBar -> "Your buttons in a floating bar that slides away while you scroll down"
                            AppSettings.bottomToolbar -> "Your buttons with their names along the bottom, always there"
                            else -> "None: the round button in the corner instead"
                        },
                        style = MaterialTheme.typography.bodySmall, color = colors.textSecondary,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    FlowRow(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChoiceChip(selected = !AppSettings.bottomToolbar && !AppSettings.floatingBar, onClick = {
                            AppSettings.setBottomToolbar(context, false); AppSettings.setFloatingBar(context, false)
                        }, label = { Text("None") })
                        ChoiceChip(selected = AppSettings.bottomToolbar, onClick = { AppSettings.setBottomToolbar(context, true) }, label = { Text("Docked") })
                        ChoiceChip(selected = AppSettings.floatingBar, onClick = { AppSettings.setFloatingBar(context, true) }, label = { Text("Floating") })
                    }
                    if (AppSettings.bottomToolbar) {
                        Row(Modifier.fillMaxWidth().turns(Customise.dockNames) { Customise.setDockNames(context, it) }.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Names under the buttons", style = MaterialTheme.typography.bodyLarge)
                                Text("Without them, symbols only in a slimmer bar", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                            }
                            FeelSwitch(checked = Customise.dockNames, onCheckedChange = null, modifier = Modifier.padding(start = 12.dp))
                        }
                    }
                    if (AppSettings.bottomToolbar || AppSettings.floatingBar) {
                        Text(
                            "Its buttons: ${Customise.MIN_BAR} to ${Customise.MAX_BAR}, in this order",
                            style = MaterialTheme.typography.labelLarge, color = colors.textSecondary,
                            modifier = Modifier.padding(start = 16.dp, top = 10.dp),
                        )
                        // The chosen ones first, in their order, then the rest; the eye puts one on the bar or takes it off.
                        val chosen = Customise.barActions
                        val all = chosen + app.strata.settings.BarAction.entries.filter { it !in chosen }
                        app.strata.ui.ArrangeHint(showHide = true, modifier = Modifier.padding(start = 16.dp, top = 6.dp, bottom = 6.dp))
                        app.strata.ui.ArrangeList(
                            items = all,
                            idOf = { it.name },
                            label = { it.label },
                            onMove = { from, to -> Customise.moveBarAction(context, all[from], to - from) },
                            canMove = { from, to -> from < chosen.size && to < chosen.size },
                            shown = { it in chosen },
                            onShow = { action, _ ->
                                val on = action in chosen
                                if (!Customise.toggleBarAction(context, action)) {
                                    android.widget.Toast.makeText(
                                        context,
                                        if (on) "The bar needs at least ${Customise.MIN_BAR} buttons" else "The bar holds ${Customise.MAX_BAR} buttons at most",
                                        android.widget.Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            },
                            note = { if (it !in chosen) "Not on the bar" else null },
                            modifier = Modifier.padding(horizontal = 12.dp),
                        )
                    }
                    Text(
                        if (AppSettings.bottomToolbar || AppSettings.floatingBar) "Round button (shown when there is no bottom bar)" else "Round button",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.textSecondary,
                        modifier = Modifier.padding(start = 16.dp, top = 10.dp),
                    )
                    Row(Modifier.fillMaxWidth().turns(Customise.fabLabel) { Customise.setFabLabel(context, it) }.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Show its name", style = MaterialTheme.typography.bodyLarge)
                            Text("A wider button with words, instead of a small round one", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                        }
                        FeelSwitch(checked = Customise.fabLabel, onCheckedChange = null, modifier = Modifier.padding(start = 12.dp))
                    }
                    for (choice in FabChoice.entries) {
                        Row(
                            Modifier.fillMaxWidth().picks(Customise.fab == choice) { Customise.setFab(context, choice) }.padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = Customise.fab == choice, onClick = null, modifier = Modifier.padding(12.dp))
                            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(choice.label, style = MaterialTheme.typography.bodyLarge)
                                Text(choice.note, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                            }
                        }
                    }
                }

                Block("Gestures", "Row swipes work in list views. Also under Gestures and touch.") {
                    SwipePick("Swipe right", feel.swipeRight) { c -> FeelStore.update { it.copy(swipeRight = c) } }
                    SwipePick("Swipe left", feel.swipeLeft) { c -> FeelStore.update { it.copy(swipeLeft = c) } }
                    app.strata.feel.DoubleTapPick(feel.doubleTap)
                }

                Block("Side panel", "Settings always stays at the bottom.") {
                    val order = Customise.sectionOrder
                    app.strata.ui.ArrangeHint(showHide = true, modifier = Modifier.padding(start = 16.dp, bottom = 6.dp))
                    app.strata.ui.ArrangeList(
                        items = order,
                        idOf = { it },
                        label = { it },
                        onMove = { from, to -> Customise.moveSection(context, order[from], to - from) },
                        shown = { it !in Customise.hiddenSections },
                        onShow = { name, show -> if (!Customise.setSectionHidden(context, name, !show)) say("Keep at least one section in the panel") },
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                    for (section in PanelRow.entries.groupBy { it.section }) {
                        PanelRows("Rows in ${section.key}") {
                            for (row in section.value) PanelChip(row.label, Customise.rowShown(row)) { Customise.setRowShown(context, row, it) }
                        }
                    }
                    val accounts = app.strata.net.Net.store.connections
                    if (accounts.isNotEmpty()) PanelRows("Accounts and servers") {
                        for (account in accounts) PanelChip(account.name, Customise.accountShown(account.id)) { Customise.setAccountShown(context, account.id, it) }
                    }
                    Text(
                        "You can also hold a row in the panel to remove it. Bookmarks, Tags and Recent folders show only when they have something in them.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }

                Block("A folder's ⋮ menu", "Open the menu in any folder and choose Edit menu at the bottom to hide items or change their order.") {}

                SkinOutlinedButton(
                    onClick = { Customise.reset(context); say("Back to the usual layout") },
                    enabled = !Customise.isDefault,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                ) { Text("Reset this layout") }
                Spacer(Modifier.size(24.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PanelRows(title: String, chips: @Composable () -> Unit) {
    Text(title, style = MaterialTheme.typography.labelLarge, color = LocalSkin.current.colors.textSecondary, modifier = Modifier.padding(start = 16.dp, top = 10.dp))
    FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { chips() }
}

/** One row of the side panel: ticked while it is there. */
@Composable
private fun PanelChip(label: String, on: Boolean, onChange: (Boolean) -> Unit) = FilterChip(
    selected = on, onClick = { onChange(!on) }, label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    leadingIcon = if (on) ({ androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }) else null,
)

@Composable
private fun Block(title: String, detail: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().skinCard().padding(vertical = 12.dp)) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.semantics { heading() })
            if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodyMedium, color = LocalSkin.current.colors.textSecondary)
        }
        content()
    }
}

@Composable
private fun SwipePick(title: String, chosen: SwipeChoice, onPick: (SwipeChoice) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        SkinTonalButton(onClick = { menu = true }) {
            Text(chosen.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                for (choice in SwipeChoice.entries) {
                    DropdownMenuItem(text = { Text(choice.label) }, onClick = { menu = false; onPick(choice) })
                }
            }
        }
    }
}

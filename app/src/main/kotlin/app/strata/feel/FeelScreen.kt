package app.strata.feel

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import app.strata.ui.readingWidth
import app.strata.skin.IconRole
import app.strata.skin.PackIcon
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.strata.skin.LocalSkin
import app.strata.skin.SkinBackdrop
import app.strata.skin.barTitle
import app.strata.skin.skinCard
import app.strata.skin.skinTopBarColors

/** Where the person sets how Strata answers the hand: vibration, swipes, dragging and pinching. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeelScreen(onBack: () -> Unit) {
    val feel = LocalFeel.current
    val colors = LocalSkin.current.colors
    val view = LocalView.current
    SkinBackdrop {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = colors.text,
            topBar = {
                TopAppBar(
                    colors = skinTopBarColors(),
                    navigationIcon = {
                        IconButton(onClick = onBack) { PackIcon(IconRole.BACK, Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                    },
                    title = { Text(barTitle("Gestures and touch")) },
                )
            },
        ) { padding ->
            Column(
                Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).then(Modifier.readingWidth()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.fillMaxWidth().skinCard().padding(vertical = 12.dp)) {
                    Heading("Vibration", "The small taps the phone gives back under your finger.")
                    for (level in HapticLevel.entries) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .picks(feel.haptics == level) {
                                    FeelStore.update { it.copy(haptics = level) }
                                    // A sample of the level just chosen.
                                    Haptics(view, level).confirm()
                                }
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = feel.haptics == level, onClick = null, modifier = Modifier.padding(12.dp))
                            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(level.label, style = MaterialTheme.typography.bodyLarge)
                                Text(level.detail, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                            }
                        }
                    }
                    Text(
                        "If nothing is felt, check that touch feedback is on in the phone's sound and vibration settings.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        modifier = Modifier.padding(horizontal = 16.dp).padding(top = 6.dp),
                    )
                }

                Column(Modifier.fillMaxWidth().skinCard().padding(vertical = 12.dp)) {
                    Heading("Swipe a file", "In list views, pull a row sideways and let go once the colour is full.")
                    Pick("Swipe right", feel.swipeRight) { choice -> FeelStore.update { it.copy(swipeRight = choice) } }
                    Pick("Swipe left", feel.swipeLeft) { choice -> FeelStore.update { it.copy(swipeLeft = choice) } }
                    Spacer(Modifier.height(8.dp))
                    TryRow(feel)
                }

                Column(Modifier.fillMaxWidth().skinCard().padding(vertical = 12.dp)) {
                    Heading("More gestures", "")
                    Toggle(
                        "Drag to select",
                        "Long-press a file, keep the finger down and drag over others to pick them too",
                        feel.dragSelect,
                    ) { on -> FeelStore.update { it.copy(dragSelect = on) } }
                    Toggle(
                        "Pinch to resize",
                        "Two fingers apart for bigger rows and tiles, together for smaller. Also under Sort and view as Bigger and Smaller.",
                        feel.pinchView,
                    ) { on -> FeelStore.update { it.copy(pinchView = on) } }
                    Toggle(
                        "Flick a photo away",
                        "Pull a photo down to close it",
                        feel.flickClose,
                    ) { on -> FeelStore.update { it.copy(flickClose = on) } }
                    DoubleTapPick(feel.doubleTap)
                }
            }
        }
    }
}

@Composable
private fun Heading(title: String, detail: String) {
    Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 6.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.semantics { heading() })
        if (detail.isNotEmpty()) {
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = LocalSkin.current.colors.textSecondary)
        }
    }
}

@Composable
private fun Pick(title: String, chosen: SwipeChoice, onPick: (SwipeChoice) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        FilledTonalButton(onClick = { menu = true }) {
            Text(chosen.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                for (choice in SwipeChoice.entries) {
                    DropdownMenuItem(
                        text = { Text(choice.label) },
                        leadingIcon = if (choice == SwipeChoice.NONE) null else ({ Icon(choice.icon, contentDescription = null) }),
                        onClick = {
                            menu = false
                            onPick(choice)
                        },
                    )
                }
            }
        }
    }
}

/** What a double tap on an empty spot in a folder does: any of the bar's actions, or nothing. */
@Composable
internal fun DoubleTapPick(chosen: app.strata.settings.BarAction?) {
    val colors = LocalSkin.current.colors
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text("Double-tap an empty spot", style = MaterialTheme.typography.bodyLarge)
            Text("Between or below the files in a folder", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
        }
        FilledTonalButton(onClick = { menu = true }) {
            Text(chosen?.label ?: "Nothing", maxLines = 1, overflow = TextOverflow.Ellipsis)
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Nothing") }, onClick = { menu = false; FeelStore.update { it.copy(doubleTap = null) } })
                for (action in app.strata.settings.BarAction.entries) {
                    DropdownMenuItem(text = { Text(action.label) }, onClick = { menu = false; FeelStore.update { it.copy(doubleTap = action) } })
                }
            }
        }
    }
}

/** A row to try the swipes on. It does nothing but say what would have happened. */
@Composable
private fun TryRow(feel: Feel) {
    val colors = LocalSkin.current.colors
    var said by remember { mutableStateOf("Try it here: swipe this row") }
    val shape = RoundedCornerShape(12.dp)
    SwipeRow(
        right = feel.swipeRight.toAct { said = "Swiped right: ${feel.swipeRight.label}" },
        left = feel.swipeLeft.toAct { said = "Swiped left: ${feel.swipeLeft.label}" },
        modifier = Modifier.padding(horizontal = 12.dp).clip(shape),
        shape = shape,
    ) {
        Row(
            Modifier.fillMaxWidth().skinCard(12.dp).heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.AutoMirrored.Filled.InsertDriveFile, contentDescription = null, tint = colors.accent, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text("Holiday plan.txt", style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(said, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
            }
        }
    }
}

@Composable
private fun Toggle(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().turns(checked, onChange = onChange).padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = LocalSkin.current.colors.textSecondary)
        }
        FeelSwitch(checked = checked, onCheckedChange = null, modifier = Modifier.padding(start = 12.dp))
    }
}

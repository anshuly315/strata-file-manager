package app.strata.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.strata.skin.Corner
import app.strata.skin.IconRole
import app.strata.skin.LocalSkin
import app.strata.skin.PackIcon
import app.strata.skin.SkinBackdrop
import app.strata.skin.barTitle
import app.strata.skin.skinCard
import app.strata.skin.skinTopBarColors
import app.strata.ui.readingWidth

/** The first page of Settings: nine parts, each a short page of its own, and a search over every setting. */
@Composable
fun SettingsScreen(onBack: () -> Unit, onOpen: (SettingsGroup, String) -> Unit) {
    val colors = LocalSkin.current.colors
    val snackbar = remember { SnackbarHostState() }
    val focus = LocalFocusManager.current
    var typed by rememberSaveable { mutableStateOf("") }

    SettingsFrame("Settings", snackbar, onBack) {
        OutlinedTextField(
            value = typed,
            onValueChange = { typed = it.take(60) },
            singleLine = true,
            placeholder = { Text("Search settings") },
            leadingIcon = { PackIcon(IconRole.SEARCH, Icons.Filled.Search, contentDescription = null) },
            trailingIcon = if (typed.isEmpty()) null else ({ IconButton(onClick = { typed = "" }) { Icon(Icons.Filled.Close, contentDescription = "Clear the search") } }),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            shape = RoundedCornerShape(LocalSkin.current.skin.shape.button.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        if (typed.isNotBlank()) {
            val found = remember(typed) { SettingsFinder.find(typed) }
            if (found.isEmpty()) Text(
                "No setting is called that. Try another word.",
                style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary, modifier = Modifier.padding(16.dp),
            )
            else Column(Modifier.fillMaxWidth().skinCard().padding(vertical = 4.dp)) {
                for (one in found) GroupRow(one.group, one.title, one.group.label, "Show this setting") { focus.clearFocus(); onOpen(one.group, one.spot) }
            }
        } else for (card in SettingsGroup.cards) Column(Modifier.fillMaxWidth().skinCard().padding(vertical = 4.dp)) {
            for (group in card) GroupRow(group, group.label, aboutGroup(group), "Open") { onOpen(group, "") }
        }
    }
}

/** One part of Settings as a page of its own. [spot] is the row the search was asked for, or empty. */
@Composable
fun SettingsPage(group: SettingsGroup, spot: String, doors: SettingsDoors, onBack: () -> Unit) {
    val snackbar = remember { SnackbarHostState() }
    SettingsFrame(group.label, snackbar, onBack) {
        CompositionLocalProvider(LocalSpot provides spot) { SettingsRows(group, doors, snackbar) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsFrame(title: String, snackbar: SnackbarHostState, onBack: () -> Unit, content: @Composable () -> Unit) {
    SkinBackdrop {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = LocalSkin.current.colors.text,
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                TopAppBar(
                    colors = skinTopBarColors(),
                    navigationIcon = {
                        IconButton(onClick = onBack) { PackIcon(IconRole.BACK, Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                    },
                    title = { Text(barTitle(title)) },
                )
            },
        ) { padding ->
            Column(
                Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).then(Modifier.readingWidth()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                content()
                Spacer(Modifier.size(24.dp))
            }
        }
    }
}

/** A part of Settings, or a setting that was found, with the part's picture before it. */
@Composable
private fun GroupRow(group: SettingsGroup, title: String, about: String, action: String, onClick: () -> Unit) {
    val colors = LocalSkin.current.colors
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = action, onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(36.dp).background(colors.accent.copy(alpha = 0.14f), Corner.ROW.shape), contentAlignment = Alignment.Center) {
            Icon(group.icon, contentDescription = null, tint = colors.accent, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(about, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = colors.textSecondary)
    }
}

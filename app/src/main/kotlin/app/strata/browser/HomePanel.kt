package app.strata.browser

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import app.strata.ui.behindPanel
import app.strata.ui.deafWhileMoving
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.strata.elevated.Elevated
import app.strata.feel.LocalHaptics
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Opens Home's side panel from a button on Home itself, so the swipe isn't the only way in. */
val LocalOpenPanel = androidx.compose.runtime.staticCompositionLocalOf<(() -> Unit)?> { null }

/**
 * Home with the same side panel as the folders. A swipe to the right opens the panel; a swipe to the left
 * goes to the folders open in the tabs, as if they were the page beside Home. Rows that scroll sideways
 * (recent files) keep their own swipes.
 */
@Composable
fun HomePanel(
    vm: BrowserViewModel,
    onOpenFolder: (String) -> Unit,
    /** The tabs as they were left. */
    onOpenTabs: () -> Unit,
    onOpenTrash: () -> Unit,
    onOpenTransfers: () -> Unit,
    onOpenSkins: () -> Unit,
    onOpenElevated: () -> Unit,
    onOpenNetwork: () -> Unit,
    onOpenFeel: () -> Unit,
    onOpenApps: () -> Unit,
    onAnalyze: (String) -> Unit,
    onOpenVault: () -> Unit,
    content: @Composable () -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val elevated by Elevated.state.collectAsStateWithLifecycle()
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val haptics = LocalHaptics.current
    fun closeThen(action: () -> Unit) {
        scope.launch { drawer.close() }
        action()
    }
    androidx.activity.compose.BackHandler(enabled = drawer.isOpen) { scope.launch { drawer.close() } }
    val reach = with(LocalDensity.current) { 64.dp.toPx() }
    val openTabs by rememberUpdatedState(onOpenTabs)
    ModalNavigationDrawer(
        drawerState = drawer,
        // Home's own swipe opens it; once open, it closes with a swipe as usual.
        gesturesEnabled = drawer.isOpen,
        drawerContent = {
            BrowserDrawer(
                state = state,
                modifier = Modifier.deafWhileMoving(drawer),
                onOpen = { path -> closeThen { onOpenFolder(path) } },
                onToggleBookmark = vm::toggleBookmark,
                onOpenHome = { scope.launch { drawer.close() } },
                onOpenTrash = { closeThen(onOpenTrash) },
                onOpenTransfers = { closeThen(onOpenTransfers) },
                onOpenSkins = { closeThen(onOpenSkins) },
                onOpenElevated = { closeThen(onOpenElevated) },
                onOpenNetwork = { closeThen(onOpenNetwork) },
                onOpenFeel = { closeThen(onOpenFeel) },
                onOpenApps = { closeThen(onOpenApps) },
                onShowFavourites = { closeThen { vm.showFavourites(); onOpenTabs() } },
                onOpenWorkspace = { name -> closeThen { vm.openWorkspace(name); onOpenTabs() } },
                onDeleteWorkspace = vm::deleteWorkspace,
                onMoveBookmark = vm::moveBookmark,
                onShowTag = { colour -> closeThen { vm.showTag(colour); onOpenTabs() } },
                onSaveWorkspace = { closeThen(onOpenTabs) },
                onAnalyze = { closeThen { onAnalyze(state.root) } },
                onOpenVault = { closeThen(onOpenVault) },
                elevatedOn = elevated.connected,
                onUseTrash = vm::setUseTrash,
                onPanes = vm::setPanes,
            )
        },
    ) {
        androidx.compose.foundation.layout.Box(
            Modifier.behindPanel(drawer).pointerInput(Unit) {
                // Watches without taking the touch, so lists still scroll; a clearly sideways swipe acts.
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    var dx = 0f
                    var dy = 0f
                    var done = false
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Final)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        if (event.changes.size > 1) done = true
                        val step = change.position - change.previousPosition
                        dx += step.x
                        dy += step.y
                        // A row that scrolls sideways took this swipe for itself.
                        if (change.isConsumed && abs(step.x) > abs(step.y)) done = true
                        if (!done && abs(dx) > reach && abs(dx) > abs(dy) * 2f) {
                            done = true
                            haptics.tick()
                            if (dx > 0) scope.launch { drawer.open() } else openTabs()
                        }
                    }
                }
            },
        ) {
            androidx.compose.runtime.CompositionLocalProvider(LocalOpenPanel provides { scope.launch { drawer.open() } }) { content() }
        }
    }
}

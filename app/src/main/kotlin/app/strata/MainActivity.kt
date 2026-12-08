package app.strata

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.strata.browser.BrowserScreen
import app.strata.browser.BrowserViewModel
import app.strata.browser.TrashScreen
import app.strata.elevated.Elevated
import app.strata.elevated.ElevatedScreen
import app.strata.motion.LocalMotion
import app.strata.motion.screenSwitch
import app.strata.skin.SkinStore
import app.strata.skin.SkinTheme
import app.strata.skin.SkinsScreen
import app.strata.ui.PermissionGate

private enum class Screen { BROWSER, SKINS, TRASH, ELEVATED }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val store = SkinStore(applicationContext)
        val prefs = Prefs(applicationContext)
        Elevated.init(applicationContext)
        setContent {
            val skin by store.current.collectAsStateWithLifecycle()
            val dark = skin.isDark(isSystemInDarkTheme())
            // Keep status and navigation bar icons readable on the skin's background.
            DisposableEffect(dark) {
                val transparent = android.graphics.Color.TRANSPARENT
                val style = if (dark) SystemBarStyle.dark(transparent) else SystemBarStyle.light(transparent, transparent)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose {}
            }
            val tweaks by store.tweaks.collectAsStateWithLifecycle()
            val look = remember(skin, tweaks) { tweaks.applyTo(skin) }
            SkinTheme(look, tweaks.motion, tweaks.accent) {
                var screen by rememberSaveable { mutableStateOf(Screen.BROWSER) }
                PermissionGate {
                    val vm: BrowserViewModel = viewModel()
                    val motion = LocalMotion.current
                    AskForNotifications(prefs)
                    // Leaving the browser slides the new screen in from the right; coming back, from the left.
                    AnimatedContent(
                        targetState = screen,
                        transitionSpec = { screenSwitch(motion, forward = targetState != Screen.BROWSER) },
                        label = "screen",
                    ) { shown ->
                        when (shown) {
                            Screen.BROWSER -> BrowserScreen(
                                vm = vm,
                                onOpenSkins = { screen = Screen.SKINS },
                                onOpenTrash = { screen = Screen.TRASH },
                                onOpenElevated = { screen = Screen.ELEVATED },
                            )
                            Screen.ELEVATED -> {
                                BackHandler { screen = Screen.BROWSER }
                                ElevatedScreen(onBack = { screen = Screen.BROWSER })
                            }
                            Screen.SKINS -> {
                                BackHandler { screen = Screen.BROWSER }
                                SkinsScreen(store, onBack = { screen = Screen.BROWSER })
                            }
                            Screen.TRASH -> {
                                BackHandler { screen = Screen.BROWSER }
                                TrashScreen(vm, onBack = { screen = Screen.BROWSER })
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Asks once for permission to show the progress notification (Android 13+). */
@androidx.compose.runtime.Composable
private fun AskForNotifications(prefs: Prefs) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val context = androidx.compose.ui.platform.LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted && !prefs.askedNotifications) {
            prefs.askedNotifications = true
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

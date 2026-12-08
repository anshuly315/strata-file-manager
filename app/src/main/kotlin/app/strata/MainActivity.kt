package app.strata

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.strata.browser.BrowserScreen
import app.strata.skin.SkinStore
import app.strata.skin.SkinTheme
import app.strata.skin.SkinsScreen
import app.strata.ui.PermissionGate

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val store = SkinStore(applicationContext)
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
            SkinTheme(skin) {
                var showSkins by rememberSaveable { mutableStateOf(false) }
                PermissionGate {
                    if (showSkins) {
                        BackHandler { showSkins = false }
                        SkinsScreen(store, onBack = { showSkins = false })
                    } else {
                        BrowserScreen(onOpenSkins = { showSkins = true })
                    }
                }
            }
        }
    }
}

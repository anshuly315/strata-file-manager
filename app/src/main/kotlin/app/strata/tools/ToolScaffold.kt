package app.strata.tools

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.strata.ops.Operations
import app.strata.skin.IconRole
import app.strata.skin.LocalSkin
import app.strata.skin.PackIcon
import app.strata.skin.SkinBackdrop
import app.strata.skin.skinTopBarColors
import app.strata.vfs.Paths
import java.io.File

/** The shell the tool screens share, with the content already kept clear of the bars. */
@Composable
fun ViewerScaffold(
    title: String,
    subtitle: String?,
    onBack: () -> Unit,
    news: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    content: @Composable () -> Unit,
) {
    ToolScaffold(title = title, onBack = onBack, subtitle = subtitle, news = news, actions = actions, bottomBar = bottomBar) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) { content() }
    }
}

/** A message in the middle of an otherwise empty viewer: still loading, or what went wrong. */
@Composable
fun ToolMessage(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text,
            modifier = Modifier.fillMaxWidth().padding(32.dp),
            style = MaterialTheme.typography.bodyLarge,
            color = LocalSkin.current.colors.textSecondary,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * [path] as a file that can be opened and read from any place in it. Files on the phone are used where they
 * are. One on a server or behind the helper is first copied into the app's cache; such a copy is for
 * looking only, and [fetched] says so.
 */
class LocalFile(val file: File, val fetched: Boolean)

suspend fun localFile(context: Context, path: String): LocalFile =
    LocalFile(localCopy(context, path), fetched = Operations.fs.needsCopyToOpen(path))

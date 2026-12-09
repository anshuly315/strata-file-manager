package app.strata.browser

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.strata.feel.CarryState
import app.strata.feel.DropSpot
import app.strata.feel.dropZone
import app.strata.motion.LocalMotion
import app.strata.skin.LocalSkin
import kotlin.math.roundToInt

/**
 * What shows while picked files are carried by a finger: a label above the finger saying where they would go,
 * and targets along the bottom for the recycle bin, sharing and, beside another app, handing them over.
 */
@Composable
fun CarryLayer(carry: CarryState, besideOtherApp: Boolean) {
    if (!carry.active) return
    val colors = LocalSkin.current.colors
    var origin by remember { mutableStateOf(Offset.Zero) }
    val density = LocalDensity.current
    Box(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInRoot() }) {
        val count = carry.paths.size
        val what = if (count == 1) "1 item" else "$count items"
        val where = when (val spot = carry.spot) {
            is DropSpot.Folder -> "Into ${spot.label}"
            DropSpot.Bin -> "Delete"
            DropSpot.Share -> "Share"
            DropSpot.OtherApps -> "Hold to hand over"
            null -> "Let go to put back"
        }
        val lift = with(density) { 72.dp.toPx() }
        val shape = RoundedCornerShape(18.dp)
        Row(
            Modifier
                .offset {
                    val p = carry.point - origin
                    IntOffset((p.x - with(density) { 40.dp.toPx() }).roundToInt(), (p.y - lift).roundToInt().coerceAtLeast(0))
                }
                .shadow(8.dp, shape)
                .background(colors.card, shape)
                .border(1.dp, if (carry.spot != null) colors.accent else colors.line, shape)
                .padding(horizontal = 14.dp, vertical = 8.dp)
                .widthIn(max = 260.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.FolderOpen, contentDescription = null, tint = colors.accent, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Column {
                Text(what, style = MaterialTheme.typography.labelLarge, color = colors.text, maxLines = 1)
                Text(
                    where,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (carry.spot != null) colors.accent else colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        ) {
            DropTarget(carry, DropSpot.Bin, "Delete", Icons.Filled.Delete)
            DropTarget(carry, DropSpot.Share, "Share", Icons.Filled.Share)
            if (besideOtherApp) DropTarget(carry, DropSpot.OtherApps, "Other app", Icons.AutoMirrored.Filled.OpenInNew)
        }
    }
}

@Composable
private fun DropTarget(carry: CarryState, spot: DropSpot, label: String, icon: ImageVector) {
    val colors = LocalSkin.current.colors
    val motion = LocalMotion.current
    val aimed = carry.spot == spot
    val grow by animateFloatAsState(if (aimed) 1.12f else 1f, motion.press(), label = "drop target")
    val shape = RoundedCornerShape(50)
    Row(
        Modifier
            .graphicsLayer {
                scaleX = grow
                scaleY = grow
            }
            .shadow(6.dp, shape)
            .background(if (aimed) colors.accent else colors.card, shape)
            .dropZone { spot }
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val ink = if (aimed) colors.card else colors.text
        Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, color = ink)
    }
}

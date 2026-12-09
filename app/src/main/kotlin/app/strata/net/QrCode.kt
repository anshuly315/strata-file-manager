package app.strata.net

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.Encoder

/**
 * [text] as a QR code. Always dark squares on white, whatever the skin, because that is what
 * cameras read most reliably. Draws nothing if the text can't be encoded.
 */
@Composable
fun QrCode(text: String, modifier: Modifier = Modifier) {
    val matrix = remember(text) { runCatching { Encoder.encode(text, ErrorCorrectionLevel.M).matrix }.getOrNull() } ?: return
    Canvas(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White)
            // The quiet border a reader needs around the code.
            .padding(14.dp)
            .semantics { contentDescription = "QR code for $text" },
    ) {
        val cells = matrix.width
        val cell = size.minDimension / cells
        val left = (size.width - cell * cells) / 2
        val top = (size.height - cell * cells) / 2
        for (y in 0 until matrix.height) {
            for (x in 0 until cells) {
                if (matrix.get(x, y).toInt() == 1) {
                    // A hair wider than a cell, so no light lines show between neighbours.
                    drawRect(Color.Black, Offset(left + x * cell, top + y * cell), Size(cell + 0.5f, cell + 0.5f))
                }
            }
        }
    }
}

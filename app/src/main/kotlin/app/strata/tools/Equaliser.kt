package app.strata.tools

import app.strata.feel.unspoken
import app.strata.feel.slides
import app.strata.feel.ChoiceChip
import app.strata.feel.FeelSwitch
import app.strata.feel.turns
import android.content.Context
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.strata.motion.MovingDialog
import app.strata.skin.LocalSkin

/** The phone's own equaliser and bass boost, on the sound of one player ([session]). What was chosen is kept for next time. */
class Equaliser(context: Context, session: Int) {
    private val prefs = context.applicationContext.getSharedPreferences("equaliser", Context.MODE_PRIVATE)
    private val eq = runCatching { Equalizer(0, session) }.getOrNull()
    private val boost = runCatching { BassBoost(0, session).takeIf { it.strengthSupported } }.getOrNull()

    /** False on the few phones without one. */
    val works: Boolean = eq != null
    /** The middle of each band, in hertz. */
    val bands: List<Int> = eq?.let { e -> (0 until e.numberOfBands).map { e.getCenterFreq(it.toShort()) / 1000 } }.orEmpty()
    /** The least and most a band can be turned, in hundredths of a decibel. */
    val range: IntRange = eq?.bandLevelRange?.let { it[0].toInt()..it[1].toInt() } ?: 0..0
    val presets: List<String> = eq?.let { e -> (0 until e.numberOfPresets).map { e.getPresetName(it.toShort()) } }.orEmpty()
    val hasBass: Boolean = boost != null

    var on by mutableStateOf(prefs.getBoolean("on", false)); private set
    var levels by mutableStateOf(prefs.getString("levels", "").orEmpty().split(',').mapNotNull { it.toIntOrNull() }.let { l -> if (l.size == bands.size) l.map { it.coerceIn(range) } else bands.map { 0 } }); private set
    /** The preset in use, or -1 once a band was moved by hand. */
    var preset by mutableStateOf(prefs.getInt("preset", -1).takeIf { it in presets.indices } ?: -1); private set
    var bass by mutableStateOf(prefs.getInt("bass", 0).coerceIn(0, 1000)); private set

    init { apply() }

    private fun apply() {
        runCatching {
            eq?.let { e ->
                levels.forEachIndexed { i, v -> e.setBandLevel(i.toShort(), v.toShort()) }
                e.enabled = on
            }
        }
        runCatching { boost?.let { it.setStrength(bass.toShort()); it.enabled = on && bass > 0 } }
    }

    private fun changed() {
        apply()
        prefs.edit().putBoolean("on", on).putString("levels", levels.joinToString(",")).putInt("preset", preset).putInt("bass", bass).apply()
    }

    fun turn(value: Boolean) { on = value; changed() }
    fun set(band: Int, level: Int) { levels = levels.toMutableList().also { it[band] = level.coerceIn(range) }; preset = -1; on = true; changed() }
    fun setBassTo(value: Int) { bass = value.coerceIn(0, 1000); on = true; changed() }
    fun use(which: Int) {
        val e = eq ?: return
        runCatching {
            e.usePreset(which.toShort())
            levels = bands.indices.map { e.getBandLevel(it.toShort()).toInt() }
            preset = which
            on = true
            changed()
        }
    }
    fun flat() { levels = bands.map { 0 }; bass = 0; preset = -1; changed() }

    fun release() { runCatching { eq?.release() }; runCatching { boost?.release() } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EqualiserDialog(eq: Equaliser, onDismiss: () -> Unit) {
    val colors = LocalSkin.current.colors
    MovingDialog(
        onDismissRequest = onDismiss,
        title = { Text("Equaliser") },
        text = {
            if (!eq.works) { Text("This phone has no equaliser that apps can use."); return@MovingDialog }
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth().turns(eq.on, onChange = eq::turn), verticalAlignment = Alignment.CenterVertically) {
                    Text("Use the equaliser", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    FeelSwitch(checked = eq.on, onCheckedChange = null)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    eq.presets.forEachIndexed { i, name -> ChoiceChip(selected = eq.preset == i, onClick = { eq.use(i) }, label = { Text(name) }) }
                }
                eq.bands.forEachIndexed { i, hertz ->
                    val label = if (hertz >= 1000) "${if (hertz % 1000 < 50) "${hertz / 1000}" else "%.1f".format(hertz / 1000f)} kHz" else "$hertz Hz"
                    Band(label, Math.round(eq.levels[i] / 100f).let { if (it == 0) "0 dB" else "%+d dB".format(it) }, eq.levels[i].toFloat(), eq.range.first.toFloat()..eq.range.last.toFloat()) { eq.set(i, it.toInt()) }
                }
                if (eq.hasBass) Band("Bass boost", "${eq.bass / 10}%", eq.bass.toFloat(), 0f..1000f) { eq.setBassTo(it.toInt()) }
                Text("Used for music played in Strata only.", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        dismissButton = { if (eq.works) TextButton(onClick = eq::flat) { Text("Make flat") } },
    )
}

@Composable
private fun Band(label: String, value: String, at: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    val colors = LocalSkin.current.colors
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(66.dp).unspoken())
        Slider(at, onChange, valueRange = range, modifier = Modifier.weight(1f).slides(label, value))
        Text(value, style = MaterialTheme.typography.labelMedium, color = colors.textSecondary, modifier = Modifier.width(46.dp).unspoken())
    }
}

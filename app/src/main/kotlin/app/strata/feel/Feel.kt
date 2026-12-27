package app.strata.feel

import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.semantics.text
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.graphics.Shape
import androidx.compose.material3.SelectableChipColors
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.semantics.contentDescription

import androidx.compose.ui.semantics.semantics

import android.content.Context
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** How much the phone taps back. */
enum class HapticLevel(val label: String, val detail: String) {
    OFF("Off", "No vibration from Strata"),
    LIGHT("Light", "Only for long presses, swipes that take hold, and finished or failed jobs"),
    FULL("Full", "Also a small tick for taps, switches and every item picked"),
}

/** What a sideways swipe on a file row does. */
enum class SwipeChoice(val label: String) {
    NONE("Nothing"),
    SELECT("Select"),
    DELETE("Delete"),
    SHARE("Share"),
    COPY("Copy"),
    CUT("Cut"),
    PROPERTIES("Properties"),
    OPEN_WITH("Open with another app"),
    RENAME("Rename"),
    TAGS("Tags"),
    FAVOURITE("Favourite"),
    PIN("Pin to the top"),
}

/** The gesture and feedback choices, kept between launches. */
data class Feel(
    val haptics: HapticLevel = HapticLevel.FULL,
    val swipeRight: SwipeChoice = SwipeChoice.SELECT,
    val swipeLeft: SwipeChoice = SwipeChoice.DELETE,
    /** Long-press, then drag over more files to pick them too. */
    val dragSelect: Boolean = true,
    /** Two fingers apart or together make rows and grid tiles bigger or smaller. */
    val pinchView: Boolean = true,
    /** Flick a photo down to close it. */
    val flickClose: Boolean = true,
    /** What a double tap on an empty spot in a folder does: one of the bar's actions, or null for nothing. */
    val doubleTap: app.strata.settings.BarAction? = null,
)

object FeelStore {
    private const val FILE = "feel"
    private var context: Context? = null
    private val _state = MutableStateFlow(Feel())
    val state: StateFlow<Feel> = _state.asStateFlow()

    fun init(context: Context) {
        if (this.context != null) return
        this.context = context.applicationContext
        val p = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val base = Feel()
        _state.value = Feel(
            haptics = named(p.getString("haptics", null), base.haptics),
            swipeRight = named(p.getString("swipeRight", null), base.swipeRight),
            swipeLeft = named(p.getString("swipeLeft", null), base.swipeLeft),
            dragSelect = p.getBoolean("dragSelect", base.dragSelect),
            pinchView = p.getBoolean("pinchView", base.pinchView),
            flickClose = p.getBoolean("flickClose", base.flickClose),
            doubleTap = app.strata.settings.BarAction.entries.firstOrNull { it.name == p.getString("doubleTap", null) },
        )
    }

    fun update(change: (Feel) -> Feel) {
        val next = change(_state.value)
        _state.value = next
        context?.getSharedPreferences(FILE, Context.MODE_PRIVATE)?.edit()
            ?.putString("haptics", next.haptics.name)
            ?.putString("swipeRight", next.swipeRight.name)
            ?.putString("swipeLeft", next.swipeLeft.name)
            ?.putBoolean("dragSelect", next.dragSelect)
            ?.putBoolean("pinchView", next.pinchView)
            ?.putBoolean("flickClose", next.flickClose)
            ?.putString("doubleTap", next.doubleTap?.name ?: "")
            ?.apply()
    }

    private inline fun <reified T : Enum<T>> named(name: String?, fallback: T): T =
        enumValues<T>().firstOrNull { it.name == name } ?: fallback
}

/**
 * The taps the phone gives back, by what happened rather than by vibration pattern. The kinds follow
 * the ones Lede uses (a tick per step, a firmer one when a gesture takes hold, confirm and reject).
 * Android plays each in the way the phone's maker tuned it, and stays silent when touch feedback is
 * turned off in the system settings.
 */
class Haptics(private val view: View?, private val level: HapticLevel) {
    private val api = Build.VERSION.SDK_INT

    /** A plain tap on something: a row, a tile, a button. */
    fun tap() = full(HapticFeedbackConstants.CONTEXT_CLICK)

    /** One step of many: an item picked, a view size passed, a slider notch. */
    fun tick() = full(if (api >= 34) HapticFeedbackConstants.SEGMENT_TICK else HapticFeedbackConstants.CLOCK_TICK)

    /** A switch flipped. */
    fun toggle(on: Boolean) = full(
        when {
            api >= 34 -> if (on) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.TOGGLE_OFF
            else -> HapticFeedbackConstants.CLOCK_TICK
        },
    )

    /** A long press took hold. */
    fun longPress() = light(HapticFeedbackConstants.LONG_PRESS)

    /** A swipe or pull went far enough to count when let go. */
    fun threshold() = light(
        when {
            api >= 34 -> HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE
            else -> HapticFeedbackConstants.CONTEXT_CLICK
        },
    )

    /** Something finished well. */
    fun confirm() = light(if (api >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.CONTEXT_CLICK)

    /** Something failed or isn't allowed. */
    fun reject() = light(if (api >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS)

    private fun full(kind: Int) {
        if (level == HapticLevel.FULL) view?.performHapticFeedback(kind)
    }

    private fun light(kind: Int) {
        if (level != HapticLevel.OFF) view?.performHapticFeedback(kind)
    }
}

val LocalHaptics = staticCompositionLocalOf { Haptics(null, HapticLevel.OFF) }

/** The gesture choices in use. */
val LocalFeel = staticCompositionLocalOf { Feel() }

/**
 * Gives [content] the person's gesture choices and haptics. Compose's own vibrations (a long press on
 * a row, text handles) go through the same level, so "Off" really is off.
 */
@Composable
fun ProvideFeel(content: @Composable () -> Unit) {
    val feel by FeelStore.state.collectAsStateWithLifecycle()
    val view = LocalView.current
    val platform = LocalHapticFeedback.current
    val haptics = remember(view, feel.haptics) { Haptics(view, feel.haptics) }
    val gated = remember(platform, feel.haptics) {
        object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                if (feel.haptics != HapticLevel.OFF) platform.performHapticFeedback(hapticFeedbackType)
            }
        }
    }
    CompositionLocalProvider(
        LocalFeel provides feel,
        LocalHaptics provides haptics,
        LocalHapticFeedback provides gated,
        content = content,
    )
}

/**
 * Makes a whole row the switch or tick box that is drawn in it. A tap anywhere turns it, and TalkBack reads the row in
 * one go with its state: "On, Show file extensions, switch". Give the switch or box inside a null `onCheckedChange`:
 * on its own that says nothing to TalkBack, so a plain `clickable` row around it would leave the state unsaid.
 */
@Composable
fun Modifier.turns(on: Boolean, enabled: Boolean = true, role: Role = Role.Switch, onChange: (Boolean) -> Unit): Modifier {
    val haptics = LocalHaptics.current
    return toggleable(value = on, enabled = enabled, role = role) {
        if (role == Role.Switch) haptics.toggle(it)
        onChange(it)
    }
}

/** Makes a whole row one answer of several, read out as chosen or not. The round button inside gets a null `onClick`. */
fun Modifier.picks(chosen: Boolean, onClick: () -> Unit): Modifier = selectable(selected = chosen, role = Role.RadioButton, onClick = onClick)

/**
 * Says what a slider is for; on its own TalkBack knows only "40 percent, slider". [value] is how it stands in words, where a
 * percentage means little: a page, "tighter than usual". Each change of it is spoken.
 *
 * The name is the slider's text: as a content description it would become an item of its own beside the slider.
 */
fun Modifier.slides(name: String, value: String? = null): Modifier = semantics {
    text = AnnotatedString(name)
    if (value != null) stateDescription = value
}

/**
 * For the slider of something playing, which moves by itself. TalkBack speaks every change of a slider, so it would talk over
 * the whole song: "0:01 of 3:20, 0:02 of 3:20…". It is given a place that changes only when the listener moves it, and hears
 * where it stands ([now]) on coming to it. [at] and what [onMove] gets run from 0 to 1; [words] tells such a place.
 */
@Composable
fun Modifier.slidesAlong(name: String, at: Float, now: String, words: (Float) -> String, onMove: (Float) -> Unit): Modifier {
    val place by rememberUpdatedState(at)
    var told by remember { mutableFloatStateOf(at) }
    var moved by remember { mutableStateOf<String?>(null) }
    return clearAndSetSemantics {
        // Without a state TalkBack would read out the bare place, "0.0"; so until it is moved the name stands there.
        text = AnnotatedString(if (moved == null) now else "$name, $now")
        stateDescription = moved ?: name
        progressBarRangeInfo = ProgressBarRangeInfo(told, 0f..1f)
        setProgress { to ->
            // TalkBack asks for a step from the place it was told; the step is made from where it really is by now.
            val next = (place + to - told).coerceIn(0f, 1f)
            told = next
            moved = words(next)
            onMove(next)
            true
        }
    }
}

/** Leaves out for TalkBack what the control beside it already says. */
fun Modifier.unspoken(): Modifier = clearAndSetSemantics { }

/** Has TalkBack say these words when they change while [on]: news such as "Moved to the recycle bin", not a running count. */
fun Modifier.announced(on: Boolean = true): Modifier = if (on) semantics { liveRegion = LiveRegionMode.Polite } else this

/** One answer of several. [FilterChip] alone is read out as a tick box, as if more than one could be chosen. */
@Composable
fun ChoiceChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
    shape: Shape = FilterChipDefaults.shape,
    colors: SelectableChipColors = FilterChipDefaults.filterChipColors(),
) = FilterChip(selected, onClick, label, modifier.semantics { role = Role.RadioButton }, enabled, leadingIcon, shape = shape, colors = colors)

/** A switch that ticks under the finger. */
@Composable
fun FeelSwitch(
    checked: Boolean,
    /** Null when the row it sits in does the switching, see [turns]. */
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    /** What it turns on or off, read out by TalkBack: the words beside it aren't tied to it otherwise. */
    label: String? = null,
) {
    val haptics = LocalHaptics.current
    Switch(
        checked = checked,
        onCheckedChange = if (onCheckedChange == null) null else { on ->
            haptics.toggle(on)
            onCheckedChange(on)
        },
        // As tall as a switch that can be tapped, which Material gives room around.
        modifier = if (onCheckedChange == null) modifier.padding(vertical = 8.dp) else if (label == null) modifier else modifier.semantics { contentDescription = label },
        enabled = enabled,
    )
}

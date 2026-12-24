package app.strata.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.strata.motion.MovingDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun PinField(value: String, label: String, enabled: Boolean, problem: String?, modifier: Modifier = Modifier, onDone: () -> Unit, onChange: (String) -> Unit) = OutlinedTextField(
    value, { typed -> onChange(typed.filter(Char::isDigit).take(16)) }, label = { Text(label) }, singleLine = true, enabled = enabled, isError = problem != null,
    supportingText = problem?.let { { Text(it) } }, visualTransformation = PasswordVisualTransformation(), modifier = modifier,
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done), keyboardActions = KeyboardActions { onDone() },
)

/** Asks for Strata's PIN and calls [onRight] once it is right. */
@Composable
fun PinQuestion(button: String, onRight: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var wait by remember { mutableLongStateOf(PinLock.waiting(context)) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(200); runCatching { focus.requestFocus() } }
    LaunchedEffect(wait > 0) { while (wait > 0) { delay(500); wait = PinLock.waiting(context) }; if (problem != null && !busy) problem = null }
    fun check() {
        if (busy || pin.length < 4 || wait > 0) return
        busy = true
        scope.launch {
            val right = withContext(Dispatchers.Default) { PinLock.check(context, pin) }
            busy = false
            pin = ""
            if (right) onRight() else { problem = "That PIN isn't right"; wait = PinLock.waiting(context) }
        }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PinField(pin, "PIN", wait == 0L, if (wait > 0) "Too many wrong tries. Wait ${(wait + 999) / 1000} seconds." else problem, Modifier.focusRequester(focus), ::check) { pin = it; problem = null }
        Button(enabled = !busy && pin.length >= 4 && wait == 0L, onClick = ::check) { Text(button) }
    }
}

@Composable
fun CheckPinDialog(title: String, onDismiss: () -> Unit, onRight: () -> Unit) = MovingDialog(
    onDismissRequest = onDismiss, title = { Text(title) }, text = { PinQuestion("Continue", onRight) },
    confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
)

/** A new PIN, typed twice. */
@Composable
fun NewPinDialog(onDismiss: () -> Unit, onSet: (String) -> Unit) {
    var pin by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    val fits = pin.length >= 4 && pin == again
    MovingDialog(
        onDismissRequest = onDismiss, title = { Text("PIN for Strata") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("At least 4 digits. Strata can't show it to you later, and there is no way round it: if you forget it, only clearing Strata's data in Android's settings opens the app again.")
                PinField(pin, "New PIN", true, null, onDone = {}) { pin = it }
                PinField(again, "The same PIN again", true, if (again.length >= pin.length && again.isNotEmpty() && again != pin) "The two don't match" else null, onDone = { if (fits) onSet(pin) }) { again = it }
            }
        },
        confirmButton = { TextButton(enabled = fits, onClick = { onSet(pin) }) { Text("Set PIN") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

package io.github.alexistrejo.pimienta.pos.desktop.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.platform.LocalFocusManager
import io.github.alexistrejo.pimienta.pos.desktop.hardware.DesktopHidBarcodeScanner

internal const val NUMPAD_BACKSPACE = "⌫"
internal const val NUMPAD_CLEAR = "C"

// Applies one numpad key to the current value. Clicks and the physical keyboard share these rules.
internal fun applyNumpadKey(value: String, key: String, decimal: Boolean): String = when (key) {
    NUMPAD_CLEAR -> ""
    NUMPAD_BACKSPACE -> when {
        value.endsWith(".00") -> value.dropLast(3)
        value.endsWith(".0") -> value.dropLast(2)
        else -> value.dropLast(1)
    }
    "." -> if (decimal && !value.contains('.')) (if (value.isBlank()) "0." else "$value.") else value
    else -> {
        val fraction = value.substringAfter('.', missingDelimiterValue = "")
        val blocksExtraDecimals = value.contains('.') && fraction.length >= 2
        if (!blocksExtraDecimals && value.length < 8) value + key else value
    }
}

// One visible numpad as seen by the keyboard router. [layer] identifies the screen or dialog holding it.
internal class NumpadTarget(val layer: Any) {
    var decimal = false
    var blocked = false
    var onChange: (String) -> Unit = {}
    var onSubmit: (() -> Unit)? = null
    // Updated on every key so fast typing never builds on a value from before recomposition.
    var value = ""

    fun press(key: String) {
        val next = applyNumpadKey(value, key, decimal)
        if (next != value) set(next)
    }

    fun set(next: String) {
        value = next
        onChange(next)
    }
}

// Sends physical keyboard input to the numpad on top: dialogs win over the screen behind them.
internal class NumpadKeyboardRouter(private val burstIntervalMs: Long = 80L) {
    var baseLayer: Any? = null
    private val targets = mutableListOf<NumpadTarget>()
    private val focusedFields = mutableMapOf<Any, Any>()

    private var lastCharAtMs = 0L
    private var inBurst = false
    private var burstTarget: NumpadTarget? = null
    private var burstStartValue = ""

    fun register(target: NumpadTarget) {
        targets += target
    }

    fun unregister(target: NumpadTarget) {
        targets -= target
        if (burstTarget === target) burstTarget = null
    }

    fun setFieldFocused(field: Any, layer: Any, focused: Boolean) {
        if (focused) focusedFields[field] = layer else focusedFields.remove(field)
    }

    // A focused text field keeps the keyboard, unless it sits on another layer behind a dialog.
    private fun activeTarget(): NumpadTarget? {
        val target = targets.lastOrNull { it.layer !== baseLayer } ?: targets.lastOrNull() ?: return null
        if (target.blocked) return null
        return if (focusedFields.values.any { it === target.layer }) null else target
    }

    // Scanner first, so the Enter that closes a barcode never submits the numpad.
    fun dispatch(scanner: DesktopHidBarcodeScanner, event: KeyEvent, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (scanner.onPreviewKeyEvent(event, nowMs)) {
            onScan()
            return true
        }
        return onKeyEvent(event, nowMs)
    }

    fun onKeyEvent(event: KeyEvent, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (event.type != KeyEventType.KeyDown) return false
        val codePoint = event.utf16CodePoint
        val enter = event.key == Key.Enter || event.key == Key.NumPadEnter
        if (codePoint in 32..126) trackBurst(nowMs)
        if (enter) inBurst = false
        if (event.isCtrlPressed || event.isAltPressed || event.isMetaPressed) return false
        val target = activeTarget() ?: return false
        when {
            enter -> {
                val submit = target.onSubmit ?: return false
                if (target.value.isNotBlank()) submit()
            }
            event.key == Key.Backspace -> target.press(NUMPAD_BACKSPACE)
            event.key == Key.Delete -> target.press(NUMPAD_CLEAR)
            else -> {
                val key = numpadKeyFor(event.key, codePoint) ?: return false
                if (key == "." && !target.decimal) return false
                target.press(key)
            }
        }
        return true
    }

    // Remembers the value before a fast run of characters, in case it turns out to be a barcode.
    private fun trackBurst(nowMs: Long) {
        if (!inBurst || nowMs - lastCharAtMs > burstIntervalMs) {
            inBurst = true
            burstTarget = activeTarget()
            burstStartValue = burstTarget?.value.orEmpty()
        }
        lastCharAtMs = nowMs
    }

    // The scanner recognized a barcode: undo the digits it typed into the numpad.
    fun onScan() {
        val target = burstTarget
        inBurst = false
        burstTarget = null
        if (target != null && target.value != burstStartValue) target.set(burstStartValue)
    }
}

private val numpadDigits = listOf(
    Key.NumPad0, Key.NumPad1, Key.NumPad2, Key.NumPad3, Key.NumPad4,
    Key.NumPad5, Key.NumPad6, Key.NumPad7, Key.NumPad8, Key.NumPad9,
)

// Maps a physical key to a numpad key; both '.' and ',' start the decimals.
private fun numpadKeyFor(key: Key, codePoint: Int): String? {
    val char = codePoint.toChar()
    if (char in '0'..'9') return char.toString()
    if (char == '.' || char == ',' || key == Key.NumPadDot || key == Key.NumPadComma) return "."
    val index = numpadDigits.indexOf(key)
    return if (index >= 0) index.toString() else null
}

internal val LocalNumpadKeyboard = staticCompositionLocalOf<NumpadKeyboardRouter?> { null }

// Each dialog has its own focus manager, which tells its content apart from the screen behind.
@Composable
internal fun ProvideNumpadKeyboard(router: NumpadKeyboardRouter, content: @Composable () -> Unit) {
    router.baseLayer = LocalFocusManager.current
    CompositionLocalProvider(LocalNumpadKeyboard provides router, content = content)
}

@Composable
private fun RegisterNumpadTarget(target: NumpadTarget) {
    val router = LocalNumpadKeyboard.current ?: return
    DisposableEffect(router, target) {
        router.register(target)
        onDispose { router.unregister(target) }
    }
}

// Connects a numpad to the keyboard. When disabled it ignores keys but still covers lower numpads.
@Composable
internal fun NumpadKeyboardInput(
    value: String,
    decimal: Boolean,
    enabled: Boolean,
    onChange: (String) -> Unit,
    onSubmit: (() -> Unit)?,
) {
    if (LocalNumpadKeyboard.current == null) return
    val layer = LocalFocusManager.current
    val target = remember(layer) { NumpadTarget(layer) }
    // Forces a recomposition after each key, so a value the owner rejected or trimmed is read back.
    var revision by remember { mutableIntStateOf(0) }
    DisposableEffect(target, revision, value) {
        target.value = value
        onDispose {}
    }
    SideEffect {
        target.decimal = decimal
        target.blocked = !enabled
        target.onSubmit = onSubmit
        target.onChange = {
            onChange(it)
            revision++
        }
    }
    RegisterNumpadTarget(target)
}

// Keeps the keyboard away from numpads behind a dialog that has no numpad of its own.
@Composable
internal fun BlockNumpadKeyboard() {
    if (LocalNumpadKeyboard.current == null) return
    val layer = LocalFocusManager.current
    RegisterNumpadTarget(remember(layer) { NumpadTarget(layer).apply { blocked = true } })
}

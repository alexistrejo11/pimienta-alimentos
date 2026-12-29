package io.github.alexistrejo.pimienta.pos.desktop.ui.sale
import io.github.alexistrejo.pimienta.pos.desktop.ui.common.*

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.alexistrejo.pimienta.pos.domain.*

// Keeps the typed value at a fixed height so the keys never jump on the first digit.
@Composable
private fun NumpadDisplay(
    value: String,
    decimal: Boolean,
    masked: Boolean,
    revealValue: Boolean,
) {
    val shown = when {
        decimal -> Money.format(Money.fromInput(value) ?: 0)
        masked && !revealValue -> if (value.isBlank()) "----" else "•".repeat(value.length)
        else -> value.ifEmpty { "------" }
    }
    Text(
        shown,
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp),
    )
    Spacer(Modifier.height(4.dp))
}

// Provides number-only input, by click or physical keyboard, without a nested scroll grid so parent screens can render cleanly.
@Composable
internal fun Numpad(
    value: String,
    changed: (String) -> Unit,
    decimal: Boolean = false,
    masked: Boolean = false,
    onSubmit: (() -> Unit)? = null,
    revealValue: Boolean = false,
    showDisplay: Boolean = true,
    keyHeight: androidx.compose.ui.unit.Dp = 38.dp,
    keySpacing: androidx.compose.ui.unit.Dp = 5.dp,
    keyTextStyle: androidx.compose.ui.text.TextStyle? = null,
    keyboardEnabled: Boolean = true,
    // Physical Enter only; unlike [onSubmit] it adds no "Entrar" key to the keypad.
    onKeyboardSubmit: (() -> Unit)? = onSubmit,
) {
    val focusManager = LocalFocusManager.current
    NumpadKeyboardInput(value, decimal, keyboardEnabled, changed, onKeyboardSubmit)
    val keys = when {
        decimal -> listOf("7", "8", "9", "4", "5", "6", "1", "2", "3", "0", ".", "⌫")
        onSubmit != null -> listOf("7", "8", "9", "4", "5", "6", "1", "2", "3", "0", "⌫", "Entrar")
        else -> listOf("7", "8", "9", "4", "5", "6", "1", "2", "3", "", "0", "⌫")
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        if (showDisplay) {
            NumpadDisplay(value, decimal, masked, revealValue)
        }
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(keySpacing),
        ) {
            keys.chunked(3).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(keySpacing),
                ) {
                    row.forEach { key ->
                        if (key.isEmpty()) {
                            Spacer(modifier = Modifier.weight(1f).height(keyHeight))
                        } else {
                            PosButton(
                                key,
                                {
                                    // Clicking the keypad hands the keyboard back from any focused text field.
                                    focusManager.clearFocus()
                                    if (key == "Entrar") {
                                        onSubmit?.invoke()
                                    } else {
                                        val next = applyNumpadKey(value, key, decimal)
                                        if (next != value || key == NUMPAD_BACKSPACE) changed(next)
                                    }
                                },
                                enabled = key != "Entrar" || (onSubmit != null && value.isNotBlank()),
                                modifier = Modifier.weight(1f).height(keyHeight),
                                contentPadding = PaddingValues(0.dp),
                                textStyle = keyTextStyle,
                            )
                        }
                    }
                }
            }
        }
    }
}


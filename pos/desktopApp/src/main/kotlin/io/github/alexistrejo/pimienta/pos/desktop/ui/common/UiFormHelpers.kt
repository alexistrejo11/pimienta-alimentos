package io.github.alexistrejo.pimienta.pos.desktop.ui.common

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager

// Mobile forces the on-screen IME here because a HID scanner counts as a hardware keyboard.
// A desktop always has a physical keyboard; here a focused field only keeps its keys away from numpads.
@Composable
internal fun rememberForceSoftKeyboardInteractionSource(): Pair<MutableInteractionSource, () -> Unit> {
    val interactionSource = remember { MutableInteractionSource() }
    val router = LocalNumpadKeyboard.current
    if (router != null) {
        val layer = LocalFocusManager.current
        val focused by interactionSource.collectIsFocusedAsState()
        DisposableEffect(router, layer, focused) {
            router.setFieldFocused(interactionSource, layer, focused)
            onDispose { router.setFieldFocused(interactionSource, layer, false) }
        }
    }
    return interactionSource to {}
}

@Composable
internal fun catalogFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
    disabledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
    focusedBorderColor = Color.Transparent,
    unfocusedBorderColor = Color.Transparent,
    cursorColor = MaterialTheme.colorScheme.primary,
    focusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
    unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
    focusedTextColor = MaterialTheme.colorScheme.onSurface,
    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
)

// Provides standard outlined field colors with a visible border for form text inputs and settings.
@Composable
internal fun formFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    disabledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
    focusedBorderColor = MaterialTheme.colorScheme.primary,
    unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
    disabledBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f),
    cursorColor = MaterialTheme.colorScheme.primary,
    focusedLabelColor = MaterialTheme.colorScheme.primary,
    unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
    focusedTextColor = MaterialTheme.colorScheme.onSurface,
    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
)

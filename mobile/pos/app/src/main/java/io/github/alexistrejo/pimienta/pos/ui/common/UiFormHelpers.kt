package io.github.alexistrejo.pimienta.pos.ui.common

import android.os.Build
import android.view.WindowInsets
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.core.content.ContextCompat
import androidx.compose.ui.graphics.Color

// Forces the on-screen IME on focus/tap even with a USB/Bluetooth HID scanner (hardware keyboard) attached.
// Never uses toggleSoftInput: show + toggle on the same tap hides the keyboard that just opened.
@Composable
internal fun rememberForceSoftKeyboardInteractionSource(): Pair<MutableInteractionSource, () -> Unit> {
    val view = LocalView.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val forceShow = remember(view, keyboardController) {
        {
            keyboardController?.show()
            val target = view.findFocus() ?: view
            target.post {
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        target.windowInsetsController?.show(WindowInsets.Type.ime())
                    }
                    val imm = ContextCompat.getSystemService(target.context, InputMethodManager::class.java)
                    // SHOW_FORCED still needed when Android treats the HID wedge as a hardware keyboard.
                    @Suppress("DEPRECATION")
                    imm?.showSoftInput(target, InputMethodManager.SHOW_FORCED)
                }
            }
            Unit
        }
    }

    LaunchedEffect(isPressed) {
        if (isPressed) {
            forceShow()
        }
    }

    return interactionSource to forceShow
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


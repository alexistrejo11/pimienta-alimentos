package io.github.alexistrejo.pimienta.pos.desktop

import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState

const val APP_TITLE = "Pimienta POS Desktop"

// Opens the desktop window and exits the process when it closes.
fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = APP_TITLE,
        state = rememberWindowState(width = 960.dp, height = 640.dp),
    ) {
        DesktopApp()
    }
}

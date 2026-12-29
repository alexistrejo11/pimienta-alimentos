package io.github.alexistrejo.pimienta.pos.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import io.github.alexistrejo.pimienta.pos.desktop.app.DesktopAppContainer
import io.github.alexistrejo.pimienta.pos.desktop.app.DesktopInstanceLock
import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopDataPaths
import io.github.alexistrejo.pimienta.pos.desktop.hardware.DesktopHidBarcodeScanner
import io.github.alexistrejo.pimienta.pos.desktop.hardware.DesktopScannerRegistry
import io.github.alexistrejo.pimienta.pos.desktop.sync.loadProperties
import io.github.alexistrejo.pimienta.pos.desktop.sync.updateProperties
import io.github.alexistrejo.pimienta.pos.desktop.ui.common.NumpadKeyboardRouter
import io.github.alexistrejo.pimienta.pos.desktop.ui.common.ProvideNumpadKeyboard
import io.github.alexistrejo.pimienta.pos.desktop.ui.theme.PosAppIcon
import io.github.alexistrejo.pimienta.pos.desktop.ui.theme.PosTheme
import kotlinx.coroutines.launch

const val APP_TITLE = "Pimienta POS"

private const val UI_PREFERENCES_FILE = "ui.properties"
private const val DARK_THEME_KEY = "dark-theme"

// Takes the single-instance lock, builds the process-wide container once, starts the active mode's
// services, and on close waits for in-flight work before the databases close.
fun main() {
    val dataDir = DesktopDataPaths.defaultDataDir()
    val instanceLock = DesktopInstanceLock.tryAcquire(dataDir)
    if (instanceLock == null) {
        alreadyRunningNotice()
        return
    }
    val container = DesktopAppContainer(
        dataDir = dataDir,
        isDebug = DesktopBuildInfo.isDebug,
        appVersionName = DesktopBuildInfo.versionName,
    )
    container.start()
    val hidScanner = DesktopHidBarcodeScanner()
    DesktopScannerRegistry.primary = hidScanner
    val numpadKeyboard = NumpadKeyboardRouter()
    val uiPreferences = container.dataDir.resolve(UI_PREFERENCES_FILE)
    application {
        // Dark theme by default and persisted per register, like Mobile's "dark-theme" preference.
        var dark by remember {
            mutableStateOf(loadProperties(uiPreferences).getProperty(DARK_THEME_KEY)?.toBooleanStrictOrNull() ?: true)
        }
        // While closing, the window is hidden but stays composed so a sale being confirmed can commit.
        var closing by remember { mutableStateOf(false) }
        val shutdownScope = rememberCoroutineScope()
        Window(
            onCloseRequest = {
                if (!closing) {
                    closing = true
                    shutdownScope.launch {
                        try {
                            container.shutdown()
                        } finally {
                            instanceLock.close()
                            exitApplication()
                        }
                    }
                }
            },
            visible = !closing,
            onPreviewKeyEvent = { numpadKeyboard.dispatch(hidScanner, it) },
            title = APP_TITLE,
            icon = PosAppIcon,
            state = rememberWindowState(placement = WindowPlacement.Maximized, width = 1280.dp, height = 800.dp),
        ) {
            ProvideNumpadKeyboard(numpadKeyboard) {
                PosTheme(dark) {
                    PosApp(container, hidScanner, dark) { enabled ->
                        dark = enabled
                        updateProperties(uiPreferences) { setProperty(DARK_THEME_KEY, enabled.toString()) }
                    }
                }
            }
        }
    }
}

// Shown instead of the POS when another process already owns this computer's data directory.
private fun alreadyRunningNotice() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = APP_TITLE,
        icon = PosAppIcon,
        resizable = false,
        state = rememberWindowState(position = WindowPosition.Aligned(Alignment.Center), width = 460.dp, height = 220.dp),
    ) {
        PosTheme(true) {
            Surface(Modifier.fillMaxSize()) {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("Pimienta POS ya está abierto", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Esta caja ya tiene el POS abierto (o se está cerrando). Usa la ventana existente; " +
                            "si acabas de cerrarla, espera unos segundos e inténtalo de nuevo.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Button(onClick = ::exitApplication) { Text("Aceptar") }
                }
            }
        }
    }
}

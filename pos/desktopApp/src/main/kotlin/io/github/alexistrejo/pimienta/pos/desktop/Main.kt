package io.github.alexistrejo.pimienta.pos.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import io.github.alexistrejo.pimienta.pos.desktop.app.DesktopAppContainer
import io.github.alexistrejo.pimienta.pos.desktop.hardware.DesktopHidBarcodeScanner
import io.github.alexistrejo.pimienta.pos.desktop.hardware.DesktopScannerRegistry
import io.github.alexistrejo.pimienta.pos.desktop.sync.loadProperties
import io.github.alexistrejo.pimienta.pos.desktop.sync.updateProperties
import io.github.alexistrejo.pimienta.pos.desktop.ui.theme.PosTheme

const val APP_TITLE = "Pimienta POS"

private const val UI_PREFERENCES_FILE = "ui.properties"
private const val DARK_THEME_KEY = "dark-theme"

// Builds the process-wide container once, starts the active mode's services, and closes everything on exit.
fun main() {
    val container = DesktopAppContainer(
        isDebug = DesktopBuildInfo.isDebug,
        appVersionName = DesktopBuildInfo.versionName,
    )
    container.start()
    val hidScanner = DesktopHidBarcodeScanner()
    DesktopScannerRegistry.primary = hidScanner
    val uiPreferences = container.dataDir.resolve(UI_PREFERENCES_FILE)
    application {
        // Dark theme by default and persisted per register, like Mobile's "dark-theme" preference.
        var dark by remember {
            mutableStateOf(loadProperties(uiPreferences).getProperty(DARK_THEME_KEY)?.toBooleanStrictOrNull() ?: true)
        }
        Window(
            onCloseRequest = {
                container.close()
                exitApplication()
            },
            onPreviewKeyEvent = hidScanner::onPreviewKeyEvent,
            title = APP_TITLE,
            state = rememberWindowState(placement = WindowPlacement.Maximized, width = 1280.dp, height = 800.dp),
        ) {
            PosTheme(dark) {
                PosApp(container, hidScanner, dark) { enabled ->
                    dark = enabled
                    updateProperties(uiPreferences) { setProperty(DARK_THEME_KEY, enabled.toString()) }
                }
            }
        }
    }
}

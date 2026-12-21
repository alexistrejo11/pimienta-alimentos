package io.github.alexistrejo.pimienta.pos.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// Pimienta dark palette, same values as the Android POS theme.
private val PimientaDark = darkColorScheme(
    primary = Color(0xFFAF101A),
    onPrimary = Color(0xFFFFFFFF),
    background = Color(0xFF0C0A09),
    surface = Color(0xFF1C1917),
    onSurface = Color(0xFFFAFAF9),
    onSurfaceVariant = Color(0xFFA8A29E),
)

// Bootstrap screen: confirms the window renders and Compose handles clicks.
@Composable
fun DesktopApp() {
    var clicks by remember { mutableIntStateOf(0) }
    MaterialTheme(colorScheme = PimientaDark) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(APP_TITLE, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text("Desktop está funcionando.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(onClick = { clicks++ }) {
                        Text(if (clicks == 0) "Probar interacción" else "Clics: $clicks")
                    }
                }
            }
        }
    }
}

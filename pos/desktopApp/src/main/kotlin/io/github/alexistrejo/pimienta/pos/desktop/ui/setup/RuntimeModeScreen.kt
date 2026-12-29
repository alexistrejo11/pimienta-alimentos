package io.github.alexistrejo.pimienta.pos.desktop.ui.setup
import io.github.alexistrejo.pimienta.pos.desktop.DesktopBuildInfo
import io.github.alexistrejo.pimienta.pos.desktop.ui.common.*
import io.github.alexistrejo.pimienta.pos.desktop.ui.manager.AuthorizationSummary
import io.github.alexistrejo.pimienta.pos.desktop.ui.manager.ManagerPinDialog

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.domain.LocalUser
import kotlinx.coroutines.launch

// Shows active environment banner and allows switching mode with profile selection + Numpad verification.
@Composable
internal fun RuntimeModeBanner(
    mode: RuntimeMode,
    requiresPinForSwitch: Boolean,
    authorizers: List<LocalUser> = emptyList(),
    onSwitchRequested: suspend (RuntimeMode, LocalUser?, String?) -> Boolean,
    dark: Boolean = true,
    onTheme: ((Boolean) -> Unit)? = null,
    onResetDemo: (() -> Unit)? = null,
    onForceSync: (() -> Unit)? = null,
    onOpenManager: (() -> Unit)? = null,
    onOpenDevices: (() -> Unit)? = null,
    availableUpdateVersionName: String? = null,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    var authorizing by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val isTraining = mode == RuntimeMode.SANDBOX
    val label = if (isTraining) "Modo Capacitación" else "Modo Venta"
    val versionLabel = "Pimienta POS · v${DesktopBuildInfo.versionName}"

    // Top status banner bar.
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                label,
                color = if (isTraining) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                versionLabel,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelMedium,
            )
            if (!availableUpdateVersionName.isNullOrBlank()) {
                Text(
                    "Hay actualización disponible (v$availableUpdateVersionName) · Panel Manager → Estado",
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onOpenDevices != null) {
                Button(
                    onClick = onOpenDevices,
                    modifier = Modifier.heightIn(min = 36.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    shape = MaterialTheme.shapes.extraSmall,
                ) { Text("Dispositivos") }
            }
            if (onOpenManager != null) {
                Button(
                    onClick = onOpenManager,
                    modifier = Modifier.heightIn(min = 36.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    shape = MaterialTheme.shapes.extraSmall,
                ) { Text("Panel Manager") }
            }
            if (onForceSync != null && !isTraining) {
                Button(
                    onClick = onForceSync,
                    modifier = Modifier.heightIn(min = 36.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    shape = MaterialTheme.shapes.extraSmall,
                ) { Text("Sincronizar") }
            }
            if (onTheme != null) {
                Button(
                    onClick = { onTheme(!dark) },
                    modifier = Modifier.heightIn(min = 36.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    shape = MaterialTheme.shapes.extraSmall,
                ) { Text(if (dark) "Tema claro" else "Tema oscuro") }
            }
            if (isTraining && onResetDemo != null) {
                Button(
                    onClick = onResetDemo,
                    modifier = Modifier.heightIn(min = 36.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    shape = MaterialTheme.shapes.extraSmall,
                ) { Text("Reiniciar datos de capacitación") }
            }
            Button(
                onClick = {
                    authorizing = false
                    error = null
                    open = true
                },
                modifier = Modifier.heightIn(min = 36.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                shape = MaterialTheme.shapes.extraSmall,
            ) { Text(if (isTraining) "Cambiar a modo venta" else "Cambiar a modo capacitación") }
        }
    }

    // Step 1 explains the switch; when a PIN is required, step 2 asks for authorization.
    if (open) {
        val target = if (isTraining) RuntimeMode.PRODUCTION else RuntimeMode.SANDBOX
        val title = if (isTraining) "Volver a Modo Venta" else "Cambiar a Modo Capacitación"
        val actionLabel = if (isTraining) "Cambiar a modo venta" else "Cambiar a modo capacitación"
        val explanation = if (isTraining) {
            "Saldrás del entorno de prueba para regresar al modo de venta real."
        } else {
            "Entrarás al modo de capacitación con datos de prueba. Podrás practicar cobros, agregar productos de prueba y realizar cortes de caja sin afectar la información ni las ventas reales."
        }
        fun submit() {
            if (requiresPinForSwitch) {
                authorizing = true
                return
            }
            busy = true
            scope.launch {
                val ok = onSwitchRequested(target, null, null)
                busy = false
                if (ok) {
                    open = false
                } else {
                    error = "No se pudo cambiar de modo."
                }
            }
        }

        if (authorizing && requiresPinForSwitch) {
            ManagerPinDialog(
                users = authorizers,
                title = "Autorizar cambio de modo",
                training = isTraining,
                summary = AuthorizationSummary(
                    title,
                    if (isTraining) "Regresas al modo de venta real." else "Entras al entorno de prueba, sin afectar ventas reales.",
                ),
                confirmLabel = actionLabel,
                dismissLabel = "Volver",
                emptyManagersMessage = "No hay usuarios Gerente o Administrador activos registrados en esta caja.",
                execute = { authorizer, pin ->
                    if (onSwitchRequested(target, authorizer, pin)) {
                        authorizing = false
                        open = false
                        null
                    } else {
                        "PIN de ${authorizer.displayName} incorrecto."
                    }
                },
                onDismiss = { authorizing = false },
            )
        } else Dialog(onDismissRequest = { if (!busy) open = false }) {
            BlockNumpadKeyboard()
            Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surface) {
                Column(
                    Modifier
                        .widthIn(max = 520.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(title, style = MaterialTheme.typography.titleLarge)
                    Text(
                        explanation,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PosButton("Cancelar", { open = false }, enabled = !busy, modifier = Modifier.weight(1f))
                        PosButton(
                            label = if (busy) "Verificando…" else if (requiresPinForSwitch) "Continuar" else actionLabel,
                            click = ::submit,
                            enabled = !busy,
                            primary = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

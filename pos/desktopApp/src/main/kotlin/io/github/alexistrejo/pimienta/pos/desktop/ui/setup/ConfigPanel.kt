package io.github.alexistrejo.pimienta.pos.desktop.ui.setup
import io.github.alexistrejo.pimienta.pos.desktop.ui.common.*
import io.github.alexistrejo.pimienta.pos.desktop.ui.devices.*

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.alexistrejo.pimienta.pos.desktop.presentation.ScreenPorts
import io.github.alexistrejo.pimienta.pos.desktop.presentation.SetupHolder
import io.github.alexistrejo.pimienta.pos.desktop.sync.DEVICE_NAME_INVALID_MESSAGE
import io.github.alexistrejo.pimienta.pos.desktop.sync.DEVICE_NAME_MAX_LENGTH
import io.github.alexistrejo.pimienta.pos.desktop.sync.DEVICE_NAME_PENDING_MESSAGE
import io.github.alexistrejo.pimienta.pos.desktop.sync.DEVICE_NAME_UPDATED_MESSAGE
import io.github.alexistrejo.pimienta.pos.desktop.sync.DeviceRenameResult
import io.github.alexistrejo.pimienta.pos.desktop.sync.normalizeDeviceName
import io.github.alexistrejo.pimienta.pos.domain.Money
import kotlinx.coroutines.launch

// Local register toggles and display settings that do not come from server policy sync.
@Composable
internal fun ConfigPanel(
    ports: ScreenPorts,
    modifier: Modifier = Modifier,
    dark: Boolean = true,
    onTheme: (Boolean) -> Unit = {},
    moneyHidden: Boolean = false,
    showMoneyPrivacy: Boolean = false,
    onToggleMoneyPrivacy: () -> Unit = {},
) {
    val holder = remember(ports) { SetupHolder(ports.setup, ports.remote, ports.io) }
    val ui by holder.state.collectAsState()
    val kitchenTicketFilter = ui.kitchenTicketFilter
    val uppercaseNames = ui.uppercaseNames
    val showSku = ui.showSku
    var devicesOpen by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(holder) { holder.loadThresholds() }

    // Reuses the cashier's full-screen device panel; cashiers still open it without PIN from the sale bar.
    if (devicesOpen) {
        Box(modifier) {
            DevicesScreen(
                ports = ports,
                onReturn = { devicesOpen = false },
                returnLabel = "Volver a Configuración",
            )
        }
        return
    }

    Surface(modifier, color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Configuración", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Cada ajuste indica si aplica solo a esta tablet o si es una política de la sede que se cambia en la web.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            DeviceNameSettings(holder)
            // Theme and, for an Admin, the money mask of the panel.
            SettingsBlock("Apariencia") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onTheme(!dark) },
                ) {
                    Checkbox(
                        checked = dark,
                        onCheckedChange = { checked -> onTheme(checked) },
                    )
                    Spacer(Modifier.width(6.dp))
                    Column {
                        Text("Tema oscuro (Workspace)", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Apariencia oscura recomendada para la jornada en caja. Desactiva para usar el tema claro.",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (showMoneyPrivacy) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onToggleMoneyPrivacy),
                    ) {
                        Checkbox(
                            checked = moneyHidden,
                            onCheckedChange = { onToggleMoneyPrivacy() },
                        )
                        Spacer(Modifier.width(6.dp))
                        Column {
                            Text("Ocultar montos del panel", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Solo el administrador lo cambia; aplica a gerentes y administradores. El corte de turno siempre muestra los montos.",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            // Kitchen ticket filter; reprint from Historial is always available.
            SettingsBlock("Tickets e impresión") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { holder.setKitchenTicketFilter(!kitchenTicketFilter) },
                ) {
                    Checkbox(
                        checked = kitchenTicketFilter,
                        onCheckedChange = holder::setKitchenTicketFilter,
                    )
                    Spacer(Modifier.width(6.dp))
                    Column {
                        Text(
                            "Imprimir ticket solo para preparación y productos sin código de proveedor",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            "Chilaquiles y platillos sin barcode de empaque sí imprimen (cocina y cliente). " +
                                "Un carrito solo de empaquetados con barcode (ej. Boing) no imprime ticket, " +
                                "pero en efectivo sí se abre el cajón. Si mezclas empaque y preparación, sí imprime. " +
                                "Desactiva para imprimir todas las ventas.",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Text(
                    "La reimpresión desde Historial sigue disponible cuando haga falta un ticket.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            SettingsBlock("Dispositivos") {
                Text(
                    "Impresora, lector y pruebas de esta tablet. Los cajeros también lo abren sin PIN desde Acciones → Dispositivos.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                PosButton("Administrar dispositivos", { devicesOpen = true }, modifier = Modifier.fillMaxWidth())
            }
            // Catalog display toggles and the read-only site warning thresholds.
            SettingsBlock("Ventas") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { holder.setShowSku(!showSku) },
                ) {
                    Checkbox(
                        checked = showSku,
                        onCheckedChange = holder::setShowSku,
                    )
                    Spacer(Modifier.width(6.dp))
                    Column {
                        Text("Mostrar SKU / Código de proveedor en el catálogo", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Solo esta tablet",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { holder.setUppercaseNames(!uppercaseNames) },
                ) {
                    Checkbox(
                        checked = uppercaseNames,
                        onCheckedChange = holder::setUppercaseNames,
                    )
                    Spacer(Modifier.width(6.dp))
                    Column {
                        Text("Mostrar nombres en MAYÚSCULAS en el catálogo", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Solo esta tablet",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                SitePolicyThreshold("Advertencia de venta alta", ui.highSaleThreshold, ui.policyLoaded)
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                SitePolicyThreshold("Advertencia de cambio alto", ui.highChangeThreshold, ui.policyLoaded)
            }
        }
    }
}

// Local device name. The screen is already behind the manager PIN, so this only edits the register label.
@Composable
private fun DeviceNameSettings(holder: SetupHolder) {
    val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf("") }
    var visibleCode by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var messageIsError by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(false) }
    val (nameInteraction, forceNameKeyboard) = rememberForceSoftKeyboardInteractionSource()

    LaunchedEffect(holder) {
        val snapshot = holder.loadDeviceName()
        name = snapshot.name
        visibleCode = snapshot.visibleCode
        if (snapshot.pending) {
            message = DEVICE_NAME_PENDING_MESSAGE
            messageIsError = false
        }
        loaded = true
    }

    SettingsBlock("Esta tablet") {
        if (visibleCode.isNotBlank()) {
            Text(
                "Código $visibleCode",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            "Solo esta tablet. El nombre se envía al servidor sin volver a conectar.",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = name,
            onValueChange = {
                name = it.take(DEVICE_NAME_MAX_LENGTH)
                if (messageIsError) message = null
            },
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { if (it.isFocused) forceNameKeyboard() },
            interactionSource = nameInteraction,
            enabled = loaded && !busy,
            label = { Text("Nombre del dispositivo") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                keyboardType = KeyboardType.Text,
            ),
            colors = formFieldColors(),
        )
        message?.let {
            Text(
                it,
                style = MaterialTheme.typography.labelMedium,
                color = if (messageIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // Saves locally and tries the server; a failed PATCH stays pending until the next sync.
        PosButton(
            label = if (busy) "Guardando…" else "Guardar nombre",
            click = {
                if (normalizeDeviceName(name) == null) {
                    message = DEVICE_NAME_INVALID_MESSAGE
                    messageIsError = true
                } else {
                    busy = true
                    message = null
                    scope.launch {
                        val result = holder.renameDevice(name)
                        val saved = normalizeDeviceName(name)
                        busy = false
                        when (result) {
                            DeviceRenameResult.Invalid -> {
                                message = DEVICE_NAME_INVALID_MESSAGE
                                messageIsError = true
                            }
                            DeviceRenameResult.Synced -> {
                                if (saved != null) name = saved
                                message = DEVICE_NAME_UPDATED_MESSAGE
                                messageIsError = false
                            }
                            DeviceRenameResult.Pending -> {
                                if (saved != null) name = saved
                                message = DEVICE_NAME_PENDING_MESSAGE
                                messageIsError = false
                            }
                        }
                    }
                }
            },
            enabled = loaded && !busy && name.isNotBlank(),
            primary = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

// Read-only site policy threshold; null threshold means the site disabled the warning.
@Composable
private fun SitePolicyThreshold(title: String, thresholdCentavos: Long?, loaded: Boolean) {
    Column(Modifier.fillMaxWidth().padding(start = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.bodyMedium)
        if (loaded) {
            Text(
                thresholdCentavos?.let { "Desde ${Money.format(it)}" } ?: "Desactivada",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
        }
        Text(
            "Política de la sede · Se cambia en Web",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// Titled surface that groups related local settings inside Configuración.
@Composable
private fun SettingsBlock(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.extraSmall) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

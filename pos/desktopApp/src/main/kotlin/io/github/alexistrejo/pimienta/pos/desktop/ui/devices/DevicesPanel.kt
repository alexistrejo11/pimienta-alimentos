package io.github.alexistrejo.pimienta.pos.desktop.ui.devices
import io.github.alexistrejo.pimienta.pos.desktop.ui.common.*

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.alexistrejo.pimienta.pos.desktop.hardware.DesktopScannerRegistry
import io.github.alexistrejo.pimienta.pos.desktop.presentation.DevicesHolder
import io.github.alexistrejo.pimienta.pos.desktop.presentation.ScreenPorts
import io.github.alexistrejo.pimienta.pos.desktop.printing.DesktopPrinterLink
import io.github.alexistrejo.pimienta.pos.desktop.printing.DesktopPrinterTarget
import io.github.alexistrejo.pimienta.pos.desktop.printing.DeviceStatusLine
import io.github.alexistrejo.pimienta.pos.desktop.printing.DeviceTone
import io.github.alexistrejo.pimienta.pos.desktop.printing.desktopScannerStatusLine
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

// Devices holder bound to the composition that shows the panel.
@Composable
internal fun rememberDevicesHolder(ports: ScreenPorts): DevicesHolder {
    val scope = rememberCoroutineScope()
    return remember(ports) { DevicesHolder(ports.devices, ports.remote, ports.scheduler, ports.diagnostics, ports.printer, scope, ports.io) }
}

// Full-screen register config for the printer and scanner; no Manager PIN.
@Composable
internal fun DevicesScreen(
    ports: ScreenPorts,
    onReturn: () -> Unit,
    returnLabel: String,
) {
    val holder = rememberDevicesHolder(ports)
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PosButton(returnLabel, onReturn)
            Column(Modifier.weight(1f)) {
                Text(
                    "Impresión y dispositivos",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "Revisa la impresora y el lector de esta caja",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        DevicesPanel(
            holder = holder,
            showHeading = false,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
        )
    }
}

// Printer choice, reader, and hardware tests shared by caja and Manager Estado.
// Mobile's Bluetooth card becomes the OS print queue / port picker on Desktop.
@Composable
internal fun DevicesPanel(
    holder: DevicesHolder,
    modifier: Modifier = Modifier,
    showHeading: Boolean = true,
) {
    val ui by holder.state.collectAsState()
    var peripheralMessage by rememberSaveable { mutableStateOf<String?>(null) }
    var awaitingScan by rememberSaveable { mutableStateOf(false) }
    var showAdvanced by rememberSaveable { mutableStateOf(false) }
    var scannerSeen by remember { mutableStateOf(DesktopScannerRegistry.lastRead != null) }
    val scope = rememberCoroutineScope()
    val printer = ui.printer

    // Polls the saved printer and OS candidates, like Mobile's 2-second hardware refresh.
    LaunchedEffect(holder) {
        while (true) {
            holder.refreshPrinter()
            scannerSeen = DesktopScannerRegistry.lastRead != null
            delay(2_000)
        }
    }

    LaunchedEffect(holder) {
        holder.refreshPrintJobs()
        DesktopScannerRegistry.primary?.start()
    }

    // Waits on the registry timestamp so a missed SharedFlow subscriber still shows the scan.
    LaunchedEffect(awaitingScan) {
        if (!awaitingScan) return@LaunchedEffect
        DesktopScannerRegistry.primary?.start()
        val armedAt = System.currentTimeMillis()
        peripheralMessage = "Escanea cualquier código con el lector…"
        val value = withTimeoutOrNull(20_000) {
            while (true) {
                val at = DesktopScannerRegistry.lastReadAtMillis
                val code = DesktopScannerRegistry.lastRead
                if (code != null && at >= armedAt) return@withTimeoutOrNull code
                delay(40)
            }
        }
        peripheralMessage = if (value != null) {
            scannerSeen = true
            "El lector funciona. Leyó: $value"
        } else {
            "No llegó ninguna lectura. Revisa que el lector esté encendido y vuelve a probar."
        }
        awaitingScan = false
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (showHeading) {
            Text("Impresión y dispositivos", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }

        // Current state: one row per device with what to do when it is not ready.
        Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.extraSmall) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                printer.line?.let { DeviceStatusRow(device = "Impresora", line = it) }
                DeviceStatusRow(device = "Lector", line = desktopScannerStatusLine(scannerSeen))
            }
        }

        // Printer choice: an installed OS queue or a direct port (USB, serial or Bluetooth SPP).
        Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.extraSmall) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Impresora de esta caja", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Elige la cola de impresión instalada en el sistema o el puerto donde está conectada la impresora.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                PrinterChoiceList(
                    title = "Colas de impresión",
                    emptyText = "No hay colas de impresión instaladas en este equipo.",
                    names = printer.spoolerPrinters,
                    link = DesktopPrinterLink.SPOOLER,
                    saved = printer.target,
                    onChoose = { peripheralMessage = holder.choosePrinter(it) },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                PrinterChoiceList(
                    title = "Puertos",
                    emptyText = "No se encontraron puertos de impresora. Conecta la impresora y actualiza.",
                    names = printer.ports,
                    link = DesktopPrinterLink.PORT,
                    saved = printer.target,
                    onChoose = { peripheralMessage = holder.choosePrinter(it) },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PosButton("Actualizar lista", { scope.launch { holder.refreshPrinter() } })
                    if (printer.target != null) {
                        PosButton("Quitar impresora", { peripheralMessage = holder.clearPrinter() })
                    }
                }
            }
        }

        // Hardware checks. They never touch sales or pending events.
        Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.extraSmall) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Probar", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Las pruebas no registran ventas.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PosButton("Imprimir prueba y abrir cajón", {
                        scope.launch {
                            peripheralMessage = holder.printTestTicket()
                            holder.refreshPrinter()
                        }
                    }, primary = true)
                    PosButton(
                        if (awaitingScan) "Esperando lectura…" else "Probar lectura",
                        { awaitingScan = true },
                        enabled = !awaitingScan,
                    )
                }
                peripheralMessage?.let { Text(it, color = MaterialTheme.colorScheme.onSurface) }
            }
        }

        // Print queue internals for support; collapsed so cashiers are not asked about jobs.
        Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.extraSmall) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PosButton(
                    if (showAdvanced) "Ocultar avanzado" else "Avanzado",
                    {
                        showAdvanced = !showAdvanced
                        if (showAdvanced) holder.refreshPrintJobs()
                    },
                )
                if (showAdvanced) {
                    val failed = ui.printJobs.count { it.status == "FAILED" }
                    Text(
                        "Tickets por imprimir: ${ui.printJobs.size} · con error: $failed",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    PosButton("Reintentar tickets pendientes", {
                        peripheralMessage = holder.retryPendingPrints()
                    })
                }
            }
        }
    }
}

// One group of printer candidates; the saved one shows "Elegida" instead of a button.
@Composable
private fun PrinterChoiceList(
    title: String,
    emptyText: String,
    names: List<String>,
    link: DesktopPrinterLink,
    saved: DesktopPrinterTarget?,
    onChoose: (DesktopPrinterTarget) -> Unit,
) {
    Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    // A saved target that disappeared from the OS stays listed so the operator sees what was chosen.
    val savedHere = saved?.takeIf { it.link == link }?.name
    val shown = if (savedHere != null && savedHere !in names) listOf(savedHere) + names else names
    if (shown.isEmpty()) {
        Text(emptyText, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    shown.forEach { name ->
        val selected = name == savedHere
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (selected) {
                    Text(
                        "Elegida",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (!selected) PosButton("Usar esta", { onChoose(DesktopPrinterTarget(link, name)) })
        }
    }
}

// One device line: coloured dot, device name and plain-language state.
@Composable
internal fun DeviceStatusRow(
    device: String,
    line: DeviceStatusLine,
) {
    val dot = when (line.tone) {
        DeviceTone.OK -> MaterialTheme.colorScheme.secondary
        DeviceTone.WARNING -> MaterialTheme.colorScheme.tertiary
        DeviceTone.BLOCKED -> MaterialTheme.colorScheme.error
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(12.dp).background(dot, CircleShape))
        Column(Modifier.weight(1f)) {
            Text(
                device,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(line.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            line.detail?.let {
                Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

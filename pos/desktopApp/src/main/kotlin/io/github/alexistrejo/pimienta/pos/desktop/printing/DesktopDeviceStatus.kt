package io.github.alexistrejo.pimienta.pos.desktop.printing

// Colour of the status dot in Impresión y dispositivos: ready, usable with a caveat, or blocked (Mobile DeviceTone).
enum class DeviceTone { OK, WARNING, BLOCKED }

// One device row in plain words. Desktop has no Android fix buttons (USB permission, Bluetooth settings).
data class DeviceStatusLine(
    val title: String,
    val detail: String?,
    val tone: DeviceTone,
)

// Whether this PC can write to a saved printer port right now.
enum class DesktopPortAccess { AVAILABLE, NO_PERMISSION, MISSING }

// Answers "where does the next ticket go?" for a PC, like Mobile printerStatusLine does for USB/Bluetooth.
fun desktopPrinterStatusLine(
    target: DesktopPrinterTarget?,
    training: Boolean,
    spoolerPrinters: List<String>,
    portAccess: DesktopPortAccess?,
): DeviceStatusLine = when (target?.link) {
    null -> DeviceStatusLine(
        title = if (training) "Sin impresora · modo entrenamiento" else "Sin impresora",
        detail = "Elige una cola de impresión o un puerto abajo.",
        tone = if (training) DeviceTone.WARNING else DeviceTone.BLOCKED,
    )
    DesktopPrinterLink.SPOOLER -> if (spoolerPrinters.any { it == target.name }) {
        DeviceStatusLine(title = "Lista · cola de impresión", detail = target.name, tone = DeviceTone.OK)
    } else {
        DeviceStatusLine(
            title = "Cola no encontrada",
            detail = "${target.name} ya no aparece en el sistema. Revisa que la impresora esté instalada o elige otra.",
            tone = DeviceTone.BLOCKED,
        )
    }
    DesktopPrinterLink.PORT -> when (portAccess ?: DesktopPortAccess.MISSING) {
        DesktopPortAccess.AVAILABLE -> DeviceStatusLine(title = "Lista · por puerto", detail = target.name, tone = DeviceTone.OK)
        DesktopPortAccess.NO_PERMISSION -> DeviceStatusLine(
            title = "Puerto sin permiso",
            detail = "Esta caja no puede escribir en ${target.name}. En Linux, agrega al usuario al grupo lp o dialout.",
            tone = DeviceTone.BLOCKED,
        )
        DesktopPortAccess.MISSING -> DeviceStatusLine(
            title = "Puerto no encontrado",
            detail = "No aparece ${target.name}. Revisa el cable o elige otro puerto.",
            tone = DeviceTone.BLOCKED,
        )
    }
}

// A keyboard-wedge reader cannot be enumerated, so it counts as detected once it has sent a read.
fun desktopScannerStatusLine(present: Boolean): DeviceStatusLine = if (present) {
    DeviceStatusLine(title = "Detectado", detail = null, tone = DeviceTone.OK)
} else {
    DeviceStatusLine(
        title = "No detectado",
        detail = "Conecta el lector USB. Usa Probar lectura para confirmar.",
        tone = DeviceTone.WARNING,
    )
}

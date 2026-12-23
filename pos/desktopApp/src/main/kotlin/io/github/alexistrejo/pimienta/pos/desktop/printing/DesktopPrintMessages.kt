package io.github.alexistrejo.pimienta.pos.desktop.printing

import io.github.alexistrejo.pimienta.pos.hardware.PrintFailure
import io.github.alexistrejo.pimienta.pos.hardware.PrintResult

// Cashier-facing test-print outcome, Mobile testPrintMessage with the Desktop links (print queue or port).
fun desktopTestPrintMessage(result: PrintResult, target: DesktopPrinterTarget?): String = when (result) {
    is PrintResult.Printed -> when (target?.link) {
        DesktopPrinterLink.SPOOLER -> "Prueba enviada a la impresora ${target.name}. Revisa el ticket y el cajón."
        DesktopPrinterLink.PORT -> "Prueba enviada por el puerto ${target.name}. Revisa el ticket y el cajón."
        null -> "Prueba simulada: no hay impresora configurada."
    }
    is PrintResult.Failed -> desktopPrintFailureMessage(result.reason)
}

// Mobile printFailureMessage, rewritten for a PC: no USB/Bluetooth permission dialogs, the fix is the OS queue or port.
fun desktopPrintFailureMessage(reason: PrintFailure): String = when (reason) {
    PrintFailure.NO_PRINTER -> "No hay impresora configurada. Elige una en Dispositivos."
    PrintFailure.PERMISSION_REQUIRED -> "Esta caja no tiene permiso para usar la impresora. Revisa los permisos del puerto."
    PrintFailure.PAPER_EMPTY -> "La impresora no tiene papel. Cambia el rollo y vuelve a probar."
    PrintFailure.DISCONNECTED -> "La impresora se desconectó. Revisa el cable y vuelve a probar."
    PrintFailure.TIMEOUT -> "La impresora no respondió. Revisa que esté encendida."
    PrintFailure.UNSUPPORTED -> "Esta impresora no es compatible."
    PrintFailure.TRANSPORT_ERROR -> "No se pudo enviar a la impresora. Revisa la conexión y vuelve a probar."
}

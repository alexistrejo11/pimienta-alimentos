package io.github.alexistrejo.pimienta.pos.desktop.printing

import io.github.alexistrejo.pimienta.pos.hardware.PeripheralStatus
import io.github.alexistrejo.pimienta.pos.hardware.PrintFailure
import io.github.alexistrejo.pimienta.pos.hardware.PrintResult
import io.github.alexistrejo.pimienta.pos.hardware.PrintTransport
import io.github.alexistrejo.pimienta.pos.hardware.PrinterProfile
import io.github.alexistrejo.pimienta.pos.hardware.TicketPrinter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import javax.print.DocFlavor
import javax.print.PrintException
import javax.print.PrintService
import javax.print.PrintServiceLookup
import javax.print.SimpleDoc
import javax.print.attribute.HashPrintRequestAttributeSet
import javax.print.attribute.standard.PrinterIsAcceptingJobs

// Writes raw ESC/POS bytes to a device node or serial port:
// Linux /dev/usb/lp*, /dev/ttyUSB*, /dev/ttyACM*, /dev/rfcomm*; Windows COMn (USB-serial or Bluetooth SPP).
// A stuck write (printer off, out of paper on a serial line) is bounded by closing the port on timeout.
class DevicePortPrintTransport(
    private val portPath: String,
    private val timeoutMillis: Long = DEFAULT_TIMEOUT_MILLIS,
    private val isWindows: Boolean = isWindowsOs(),
    private val openStream: (String) -> OutputStream = { FileOutputStream(it) },
) : PrintTransport {
    private val _status = MutableStateFlow(PeripheralStatus.DISCOVERED)
    override val status: Flow<PeripheralStatus> = _status.asStateFlow()

    override suspend fun send(bytes: ByteArray): PrintResult = withContext(Dispatchers.IO) {
        val result = write(bytes)
        _status.value = when (result) {
            PrintResult.Printed -> PeripheralStatus.READY
            is PrintResult.Failed -> when (result.reason) {
                PrintFailure.PERMISSION_REQUIRED -> PeripheralStatus.PERMISSION_REQUIRED
                PrintFailure.DISCONNECTED, PrintFailure.NO_PRINTER -> PeripheralStatus.DISCONNECTED
                else -> PeripheralStatus.ERROR
            }
        }
        result
    }

    private fun write(bytes: ByteArray): PrintResult {
        val path = devicePath(portPath, isWindows)
        if (!isWindows) {
            // FileOutputStream would create a regular file for a mistyped path; device nodes must already exist.
            val node = File(path)
            if (!node.exists()) return PrintResult.Failed(PrintFailure.DISCONNECTED)
            // Linux: the user needs the lp (usblp) or dialout (tty) group.
            if (!node.canWrite()) return PrintResult.Failed(PrintFailure.PERMISSION_REQUIRED)
        }
        val stream = try {
            openStream(path)
        } catch (_: FileNotFoundException) {
            // Windows reports a missing, unplugged or busy COM port the same way.
            return PrintResult.Failed(PrintFailure.DISCONNECTED)
        } catch (_: SecurityException) {
            return PrintResult.Failed(PrintFailure.PERMISSION_REQUIRED)
        }
        val executor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "pos-printer-port").apply { isDaemon = true }
        }
        try {
            val pending = executor.submit {
                stream.write(bytes)
                stream.flush()
            }
            return try {
                pending.get(timeoutMillis, TimeUnit.MILLISECONDS)
                PrintResult.Printed
            } catch (_: TimeoutException) {
                pending.cancel(true)
                PrintResult.Failed(PrintFailure.TIMEOUT)
            } catch (_: ExecutionException) {
                PrintResult.Failed(PrintFailure.TRANSPORT_ERROR)
            }
        } finally {
            // Closing unblocks a write stuck in the kernel on both Linux and Windows.
            try {
                stream.close()
            } catch (_: IOException) {
            }
            executor.shutdownNow()
        }
    }

    companion object {
        const val DEFAULT_TIMEOUT_MILLIS = 10_000L

        // COM10+ only opens through the Win32 device namespace; the prefix also works for COM1-9.
        internal fun devicePath(portPath: String, isWindows: Boolean): String {
            val trimmed = portPath.trim()
            if (!isWindows || trimmed.startsWith("\\\\.\\")) return trimmed
            return if (trimmed.uppercase().matches(Regex("COM\\d+"))) "\\\\.\\${trimmed.uppercase()}" else trimmed
        }
    }
}

// Sends raw bytes to an OS print queue: a Windows queue for the POS-5890A driver (or "Generic / Text Only"),
// or a CUPS raw queue on Linux. Success means the spooler accepted the job, as with any OS queue.
class SpoolerPrintTransport(
    private val printerName: String,
    private val lookup: () -> List<PrintService> = { PrintServiceLookup.lookupPrintServices(null, null).toList() },
) : PrintTransport {
    private val _status = MutableStateFlow(PeripheralStatus.DISCOVERED)
    override val status: Flow<PeripheralStatus> = _status.asStateFlow()

    override suspend fun send(bytes: ByteArray): PrintResult = withContext(Dispatchers.IO) {
        val result = submit(bytes)
        _status.value = when (result) {
            PrintResult.Printed -> PeripheralStatus.READY
            is PrintResult.Failed -> if (result.reason == PrintFailure.NO_PRINTER || result.reason == PrintFailure.DISCONNECTED) {
                PeripheralStatus.DISCONNECTED
            } else {
                PeripheralStatus.ERROR
            }
        }
        result
    }

    private fun submit(bytes: ByteArray): PrintResult {
        val service = lookup().firstOrNull { it.name == printerName } ?: return PrintResult.Failed(PrintFailure.NO_PRINTER)
        if (service.getAttribute(PrinterIsAcceptingJobs::class.java) == PrinterIsAcceptingJobs.NOT_ACCEPTING_JOBS) {
            return PrintResult.Failed(PrintFailure.DISCONNECTED)
        }
        val flavor = DocFlavor.BYTE_ARRAY.AUTOSENSE
        if (!service.isDocFlavorSupported(flavor)) return PrintResult.Failed(PrintFailure.UNSUPPORTED)
        return try {
            service.createPrintJob().print(SimpleDoc(bytes, flavor, null), HashPrintRequestAttributeSet())
            PrintResult.Printed
        } catch (_: PrintException) {
            PrintResult.Failed(PrintFailure.TRANSPORT_ERROR)
        }
    }
}

// Real printer over any Desktop transport, always rendered with the POS-5890A profile like Mobile USB/Bluetooth.
class DesktopTicketPrinter(
    override val profile: PrinterProfile,
    private val transport: PrintTransport,
) : TicketPrinter {
    override val status: Flow<PeripheralStatus> = transport.status

    override suspend fun print(bytes: ByteArray): PrintResult = transport.send(bytes)
}

// Production without a configured printer: jobs stay FAILED(NO_PRINTER) and retry once one is configured.
class UnavailableTicketPrinter(override val profile: PrinterProfile) : TicketPrinter {
    override val status: Flow<PeripheralStatus> = MutableStateFlow(PeripheralStatus.DISCONNECTED).asStateFlow()

    override suspend fun print(bytes: ByteArray): PrintResult = PrintResult.Failed(PrintFailure.NO_PRINTER)
}

// Training mode without a printer: accepts every job so practice sales do not pile up (Mobile FakeTicketPrinter).
class SimulatedTicketPrinter(override val profile: PrinterProfile) : TicketPrinter {
    override val status: Flow<PeripheralStatus> = MutableStateFlow(PeripheralStatus.READY).asStateFlow()

    override suspend fun print(bytes: ByteArray): PrintResult = PrintResult.Printed
}

internal fun isWindowsOs(osName: String = System.getProperty("os.name").orEmpty()): Boolean =
    osName.lowercase().startsWith("windows")

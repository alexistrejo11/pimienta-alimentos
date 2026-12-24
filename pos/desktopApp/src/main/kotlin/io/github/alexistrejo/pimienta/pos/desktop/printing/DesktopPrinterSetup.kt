package io.github.alexistrejo.pimienta.pos.desktop.printing

import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.WinReg
import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.desktop.sync.loadProperties
import io.github.alexistrejo.pimienta.pos.desktop.sync.propertiesFileLock
import io.github.alexistrejo.pimienta.pos.desktop.sync.updateProperties
import io.github.alexistrejo.pimienta.pos.hardware.PrintTransport
import io.github.alexistrejo.pimienta.pos.hardware.PrinterProfiles
import io.github.alexistrejo.pimienta.pos.hardware.TicketPrinter
import java.io.File
import java.nio.file.Path
import javax.print.PrintServiceLookup

// How the POS-5890A is reached from this PC.
enum class DesktopPrinterLink {
    // OS print queue (Windows driver queue, Linux CUPS raw queue).
    SPOOLER,

    // Device node or serial port (Linux /dev/usb/lp0, /dev/ttyUSB0, /dev/rfcomm0; Windows COM3).
    PORT,
}

data class DesktopPrinterTarget(val link: DesktopPrinterLink, val name: String)

// Saved printer outside Room so a training reset never forgets it (Mobile PrinterPreferences).
class DesktopPrinterPreferences(private val file: Path) {
    fun target(): DesktopPrinterTarget? = synchronized(propertiesFileLock) {
        val properties = loadProperties(file)
        val link = properties.getProperty(LINK_KEY)?.let { value -> DesktopPrinterLink.entries.firstOrNull { it.name == value } }
        val name = properties.getProperty(NAME_KEY)?.takeIf { it.isNotBlank() }
        if (link == null || name == null) null else DesktopPrinterTarget(link, name)
    }

    fun save(target: DesktopPrinterTarget) = updateProperties(file) {
        setProperty(LINK_KEY, target.link.name)
        setProperty(NAME_KEY, target.name.trim())
    }

    fun clear() = updateProperties(file) {
        remove(LINK_KEY)
        remove(NAME_KEY)
    }

    companion object {
        const val FILE_NAME = "printer.properties"
        private const val LINK_KEY = "printer.link"
        private const val NAME_KEY = "printer.name"
    }
}

// Selects the printer for the active mode, like Mobile PrinterFactory: a saved printer is used in both modes;
// without one, training simulates success and production keeps jobs pending with NO_PRINTER.
object DesktopPrinterFactory {
    fun create(
        target: DesktopPrinterTarget?,
        mode: RuntimeMode,
        transportFor: (DesktopPrinterTarget) -> PrintTransport = ::defaultTransport,
    ): TicketPrinter {
        val profile = PrinterProfiles.pos5890A
        return when {
            target != null -> DesktopTicketPrinter(profile, transportFor(target))
            mode == RuntimeMode.SANDBOX -> SimulatedTicketPrinter(profile)
            else -> UnavailableTicketPrinter(profile)
        }
    }

    private fun defaultTransport(target: DesktopPrinterTarget) = when (target.link) {
        DesktopPrinterLink.SPOOLER -> SpoolerPrintTransport(target.name)
        DesktopPrinterLink.PORT -> DevicePortPrintTransport(target.name)
    }
}

// Candidates for the printer setup screen; the operator picks one and it is saved in DesktopPrinterPreferences.
object DesktopPrinterDiscovery {
    fun spoolerPrinters(): List<String> = try {
        PrintServiceLookup.lookupPrintServices(null, null).map { it.name }.sorted()
    } catch (_: RuntimeException) {
        emptyList()
    }

    fun ports(isWindows: Boolean = isWindowsOs()): List<String> = if (isWindows) windowsComPorts() else linuxDevicePorts()

    // Windows COM ports are checked against the registry list; Linux device nodes need write access.
    fun portAccess(name: String, isWindows: Boolean = isWindowsOs()): DesktopPortAccess = if (isWindows) {
        if (windowsComPorts().any { it.equals(name, ignoreCase = true) }) DesktopPortAccess.AVAILABLE else DesktopPortAccess.MISSING
    } else {
        linuxPortAccess(File(name))
    }

    internal fun linuxPortAccess(node: File): DesktopPortAccess = when {
        !node.exists() -> DesktopPortAccess.MISSING
        !node.canWrite() -> DesktopPortAccess.NO_PERMISSION
        else -> DesktopPortAccess.AVAILABLE
    }

    internal fun linuxDevicePorts(devRoot: File = File("/dev")): List<String> {
        val usbLp = File(devRoot, "usb").listFiles { file -> file.name.startsWith("lp") }.orEmpty().toList()
        val serial = devRoot.listFiles { file -> LINUX_SERIAL_PREFIXES.any { file.name.startsWith(it) } }.orEmpty().toList()
        return (usbLp + serial).map { it.path }.sorted()
    }

    // SERIALCOMM lists every present COM port, including USB-serial adapters and Bluetooth SPP ports.
    private fun windowsComPorts(): List<String> = try {
        Advapi32Util.registryGetValues(WinReg.HKEY_LOCAL_MACHINE, "HARDWARE\\DEVICEMAP\\SERIALCOMM")
            .values.map { it.toString() }
            .sortedBy { it.removePrefix("COM").toIntOrNull() ?: Int.MAX_VALUE }
    } catch (_: RuntimeException) {
        emptyList()
    } catch (_: UnsatisfiedLinkError) {
        emptyList()
    }

    private val LINUX_SERIAL_PREFIXES = listOf("ttyUSB", "ttyACM", "rfcomm")
}

package io.github.alexistrejo.pimienta.pos.desktop.printing

import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.hardware.PeripheralStatus
import io.github.alexistrejo.pimienta.pos.hardware.PrintFailure
import io.github.alexistrejo.pimienta.pos.hardware.PrintResult
import io.github.alexistrejo.pimienta.pos.hardware.PrintTransport
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.FileNotFoundException
import java.io.IOException
import java.io.OutputStream
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class DesktopPrintTransportsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val bytes = byteArrayOf(0x1B, 0x40, 0x41, 0x0A)

    @Test
    fun devicePortWritesRawBytesToAnExistingNode() = runBlocking {
        val node = tempFolder.newFile("lp0")
        val transport = DevicePortPrintTransport(node.path, isWindows = false)

        assertEquals(PrintResult.Printed, transport.send(bytes))
        assertArrayEquals(bytes, Files.readAllBytes(node.toPath()))
        assertEquals(PeripheralStatus.READY, transport.status.first())
    }

    @Test
    fun devicePortNeverCreatesAMissingNode() = runBlocking {
        val missing = tempFolder.root.resolve("ttyUSB9")
        val transport = DevicePortPrintTransport(missing.path, isWindows = false)

        assertEquals(PrintResult.Failed(PrintFailure.DISCONNECTED), transport.send(bytes))
        assertTrue(!missing.exists())
        assertEquals(PeripheralStatus.DISCONNECTED, transport.status.first())
    }

    @Test
    fun devicePortWithoutWriteAccessNeedsPermission() = runBlocking {
        assumeFalse("root can write any file", System.getProperty("user.name") == "root")
        val node = tempFolder.newFile("lp1").apply { setWritable(false) }
        val transport = DevicePortPrintTransport(node.path, isWindows = false)

        assertEquals(PrintResult.Failed(PrintFailure.PERMISSION_REQUIRED), transport.send(bytes))
        assertEquals(PeripheralStatus.PERMISSION_REQUIRED, transport.status.first())
    }

    @Test
    fun windowsComPortUsesTheDeviceNamespaceAndMapsOpenFailureToDisconnected() = runBlocking {
        assertEquals("\\\\.\\COM3", DevicePortPrintTransport.devicePath("com3", isWindows = true))
        assertEquals("\\\\.\\COM12", DevicePortPrintTransport.devicePath(" COM12 ", isWindows = true))
        assertEquals("\\\\.\\COM4", DevicePortPrintTransport.devicePath("\\\\.\\COM4", isWindows = true))
        assertEquals("/dev/ttyUSB0", DevicePortPrintTransport.devicePath("/dev/ttyUSB0", isWindows = false))

        var opened: String? = null
        val transport = DevicePortPrintTransport("COM7", isWindows = true, openStream = {
            opened = it
            throw FileNotFoundException("The system cannot find the file specified")
        })

        assertEquals(PrintResult.Failed(PrintFailure.DISCONNECTED), transport.send(bytes))
        assertEquals("\\\\.\\COM7", opened)
    }

    @Test
    fun stuckWriteTimesOutAndClosesThePort() = runBlocking {
        val closed = CountDownLatch(1)
        val stuck = object : OutputStream() {
            override fun write(b: Int) = throw UnsupportedOperationException()
            override fun write(b: ByteArray, off: Int, len: Int) {
                // Blocks like a serial write to a powered-off printer until the port is closed.
                if (!closed.await(5, TimeUnit.SECONDS)) error("never closed")
                throw IOException("closed")
            }
            override fun close() = closed.countDown()
        }
        val transport = DevicePortPrintTransport("COM1", timeoutMillis = 100, isWindows = true, openStream = { stuck })

        assertEquals(PrintResult.Failed(PrintFailure.TIMEOUT), transport.send(bytes))
        assertEquals(0L, closed.count)
        assertEquals(PeripheralStatus.ERROR, transport.status.first())
    }

    @Test
    fun writeErrorIsATransportError() = runBlocking {
        val failing = object : OutputStream() {
            override fun write(b: Int) = throw IOException("device gone")
        }
        val transport = DevicePortPrintTransport("COM1", isWindows = true, openStream = { failing })

        assertEquals(PrintResult.Failed(PrintFailure.TRANSPORT_ERROR), transport.send(bytes))
    }

    @Test
    fun spoolerWithoutTheNamedQueueHasNoPrinter() = runBlocking {
        val transport = SpoolerPrintTransport("POS-5890A", lookup = { emptyList() })

        assertEquals(PrintResult.Failed(PrintFailure.NO_PRINTER), transport.send(bytes))
        assertEquals(PeripheralStatus.DISCONNECTED, transport.status.first())
    }

    @Test
    fun preferencesRoundTripOutsideTheDatabaseAndClear() {
        val file = tempFolder.root.toPath().resolve(DesktopPrinterPreferences.FILE_NAME)
        val preferences = DesktopPrinterPreferences(file)

        assertNull(preferences.target())
        preferences.save(DesktopPrinterTarget(DesktopPrinterLink.PORT, " /dev/usb/lp0 "))
        assertEquals(DesktopPrinterTarget(DesktopPrinterLink.PORT, "/dev/usb/lp0"), DesktopPrinterPreferences(file).target())
        preferences.save(DesktopPrinterTarget(DesktopPrinterLink.SPOOLER, "POS-58 (Caja)"))
        assertEquals(DesktopPrinterTarget(DesktopPrinterLink.SPOOLER, "POS-58 (Caja)"), preferences.target())
        preferences.clear()
        assertNull(preferences.target())
    }

    @Test
    fun factoryUsesTheSavedPrinterInBothModesAndSimulatesOnlyInTraining() = runBlocking {
        val sent = mutableListOf<DesktopPrinterTarget>()
        val transportFor = { target: DesktopPrinterTarget ->
            sent += target
            object : PrintTransport {
                override val status = MutableStateFlow(PeripheralStatus.READY)
                override suspend fun send(bytes: ByteArray) = PrintResult.Printed
            }
        }
        val target = DesktopPrinterTarget(DesktopPrinterLink.PORT, "COM3")

        for (mode in RuntimeMode.entries) {
            val printer = DesktopPrinterFactory.create(target, mode, transportFor)
            assertTrue(printer is DesktopTicketPrinter)
            assertEquals("pos-5890a", printer.profile.id.lowercase())
        }
        assertEquals(2, sent.size)
        assertEquals(PrintResult.Printed, DesktopPrinterFactory.create(null, RuntimeMode.SANDBOX, transportFor).print(bytes))
        assertEquals(PrintResult.Failed(PrintFailure.NO_PRINTER), DesktopPrinterFactory.create(null, RuntimeMode.PRODUCTION, transportFor).print(bytes))
    }

    @Test
    fun linuxDiscoveryListsPrinterAndSerialNodesOnly() {
        val dev = tempFolder.newFolder("dev")
        dev.resolve("usb").mkdirs()
        listOf("usb/lp0", "usb/hiddev0", "ttyUSB0", "ttyACM1", "rfcomm0", "ttyS0", "sda").forEach { dev.resolve(it).createNewFile() }

        val ports = DesktopPrinterDiscovery.linuxDevicePorts(dev).map { it.removePrefix(dev.path) }

        assertEquals(listOf("/rfcomm0", "/ttyACM1", "/ttyUSB0", "/usb/lp0"), ports)
    }

    @Test
    fun osDetection() {
        assertTrue(isWindowsOs("Windows 11"))
        assertTrue(!isWindowsOs("Linux"))
    }
}

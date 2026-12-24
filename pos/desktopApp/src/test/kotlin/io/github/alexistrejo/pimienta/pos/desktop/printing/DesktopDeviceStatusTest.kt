package io.github.alexistrejo.pimienta.pos.desktop.printing

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

// Printer and scanner status rows for the Desktop devices panel, plus the Linux port access check.
class DesktopDeviceStatusTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun noPrinterWarnsInTrainingAndBlocksInProduction() {
        val training = desktopPrinterStatusLine(null, training = true, spoolerPrinters = emptyList(), portAccess = null)
        val production = desktopPrinterStatusLine(null, training = false, spoolerPrinters = emptyList(), portAccess = null)

        assertEquals("Sin impresora · modo entrenamiento", training.title)
        assertEquals(DeviceTone.WARNING, training.tone)
        assertEquals("Sin impresora", production.title)
        assertEquals(DeviceTone.BLOCKED, production.tone)
    }

    @Test
    fun spoolerTargetIsReadyOnlyWhileTheQueueExists() {
        val target = DesktopPrinterTarget(DesktopPrinterLink.SPOOLER, "POS-5890A")

        val ready = desktopPrinterStatusLine(target, training = false, spoolerPrinters = listOf("Otra", "POS-5890A"), portAccess = null)
        val missing = desktopPrinterStatusLine(target, training = false, spoolerPrinters = listOf("Otra"), portAccess = null)

        assertEquals(DeviceTone.OK, ready.tone)
        assertEquals("POS-5890A", ready.detail)
        assertEquals("Cola no encontrada", missing.title)
        assertEquals(DeviceTone.BLOCKED, missing.tone)
    }

    @Test
    fun portTargetReflectsAccess() {
        val target = DesktopPrinterTarget(DesktopPrinterLink.PORT, "/dev/usb/lp0")

        assertEquals(DeviceTone.OK, desktopPrinterStatusLine(target, false, emptyList(), DesktopPortAccess.AVAILABLE).tone)
        assertEquals("Puerto sin permiso", desktopPrinterStatusLine(target, false, emptyList(), DesktopPortAccess.NO_PERMISSION).title)
        assertEquals("Puerto no encontrado", desktopPrinterStatusLine(target, false, emptyList(), DesktopPortAccess.MISSING).title)
        // Missing access info counts as a missing port.
        assertEquals("Puerto no encontrado", desktopPrinterStatusLine(target, false, emptyList(), null).title)
    }

    @Test
    fun scannerIsDetectedAfterARead() {
        assertEquals(DeviceTone.OK, desktopScannerStatusLine(true).tone)
        assertEquals(DeviceTone.WARNING, desktopScannerStatusLine(false).tone)
    }

    @Test
    fun linuxPortAccessChecksExistenceAndWritePermission() {
        val node = tempFolder.newFile("lp0")

        assertEquals(DesktopPortAccess.AVAILABLE, DesktopPrinterDiscovery.linuxPortAccess(node))
        assertEquals(DesktopPortAccess.MISSING, DesktopPrinterDiscovery.linuxPortAccess(File(tempFolder.root, "lp9")))
        // Root ignores file permissions, so only assert the read-only case when the flag actually sticks.
        if (node.setWritable(false) && !node.canWrite()) {
            assertEquals(DesktopPortAccess.NO_PERMISSION, DesktopPrinterDiscovery.linuxPortAccess(node))
        }
    }
}

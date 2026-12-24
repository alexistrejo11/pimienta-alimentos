package io.github.alexistrejo.pimienta.pos.desktop.presentation

import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.desktop.printing.DesktopPortAccess
import io.github.alexistrejo.pimienta.pos.desktop.printing.DesktopPrinterLink
import io.github.alexistrejo.pimienta.pos.desktop.printing.DesktopPrinterTarget
import io.github.alexistrejo.pimienta.pos.desktop.printing.DeviceTone
import io.github.alexistrejo.pimienta.pos.domain.DeviceInfo
import io.github.alexistrejo.pimienta.pos.domain.PrintJobSummary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

// Sync, print queue and Desktop printer choice of DevicesHolder against in-memory ports.
class DevicesHolderTest {

    private class FakeDevicesOperations(val mode: RuntimeMode) : DevicesOperations {
        val jobs = mutableListOf<PrintJobSummary>()
        override fun mode() = mode
        override suspend fun device() = DeviceInfo("device-1", "Caja 1", "C1", 1L)
        override suspend fun pendingPrintJobs() = jobs.toList()
    }

    private class FakePrinterSetup : PrinterSetupOperations {
        var saved: DesktopPrinterTarget? = null
        var spooler = listOf("POS-5890A")
        var ports = listOf("/dev/usb/lp0")
        var access = DesktopPortAccess.AVAILABLE
        override fun target() = saved
        override fun save(target: DesktopPrinterTarget) { saved = target }
        override fun clear() { saved = null }
        override suspend fun spoolerPrinters() = spooler
        override suspend fun ports() = ports
        override suspend fun portAccess(name: String) = access
    }

    private val remote = FakeRemoteOperations()
    private val scheduler = RecordingScheduler()
    private val printer = FakePrinterSetup()

    private fun holder(scope: CoroutineScope, mode: RuntimeMode = RuntimeMode.SANDBOX, ops: DevicesOperations = FakeDevicesOperations(mode)) =
        DevicesHolder(ops, remote, scheduler, { "Prueba simulada" }, printer, scope, Dispatchers.Unconfined)

    @Test
    fun trainingSyncNeverCallsTheServer() = holderTest { scope ->
        val devices = holder(scope)

        devices.syncNow()

        assertEquals("Sandbox no envía eventos al backend.", devices.state.value.syncMessage)
        assertEquals(0, remote.syncs)
    }

    @Test
    fun productionSyncRunsInForegroundAndReportsTheOutcome() = holderTest { scope ->
        val devices = holder(scope, RuntimeMode.PRODUCTION)

        devices.syncNow()
        settle()

        assertEquals(1, remote.syncs)
        assertEquals(false, devices.state.value.syncing)
        assertEquals("Sincronizado", devices.state.value.syncMessage)
    }

    @Test
    fun retryWakesPrintSchedulerAndReloadsQueue() = holderTest { scope ->
        val ops = FakeDevicesOperations(RuntimeMode.SANDBOX)
        ops.jobs += PrintJobSummary("job-1", "sale-1", "FAILED", false, 0L)
        val devices = holder(scope, ops = ops)

        val message = devices.retryPendingPrints()
        settle()

        assertEquals("Reintentando los tickets pendientes.", message)
        assertEquals(1, scheduler.prints)
        assertEquals(listOf("job-1"), devices.state.value.printJobs.map { it.id })
    }

    @Test
    fun choosingAQueueSavesItWakesPrintingAndMarksItReady() = holderTest { scope ->
        val devices = holder(scope, RuntimeMode.PRODUCTION)
        devices.refreshPrinter()
        assertEquals(DeviceTone.BLOCKED, devices.state.value.printer.line?.tone)

        val message = devices.choosePrinter(DesktopPrinterTarget(DesktopPrinterLink.SPOOLER, "POS-5890A"))
        settle()

        assertEquals("Listo: se imprimirá en la cola POS-5890A.", message)
        assertEquals("POS-5890A", printer.saved?.name)
        assertEquals(1, scheduler.prints)
        assertEquals(DeviceTone.OK, devices.state.value.printer.line?.tone)
        assertEquals(listOf("/dev/usb/lp0"), devices.state.value.printer.ports)
    }

    @Test
    fun portWithoutPermissionIsBlocked() = holderTest { scope ->
        printer.saved = DesktopPrinterTarget(DesktopPrinterLink.PORT, "/dev/usb/lp0")
        printer.access = DesktopPortAccess.NO_PERMISSION
        val devices = holder(scope)

        devices.refreshPrinter()

        assertEquals("Puerto sin permiso", devices.state.value.printer.line?.title)
    }

    @Test
    fun clearingThePrinterFallsBackToTrainingSimulation() = holderTest { scope ->
        printer.saved = DesktopPrinterTarget(DesktopPrinterLink.SPOOLER, "POS-5890A")
        val devices = holder(scope)

        devices.clearPrinter()
        settle()

        assertNull(printer.saved)
        assertNull(devices.state.value.printer.target)
        assertEquals("Sin impresora · modo entrenamiento", devices.state.value.printer.line?.title)
    }
}

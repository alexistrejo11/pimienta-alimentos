package io.github.alexistrejo.pimienta.pos.desktop.app

import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.desktop.presentation.DeviceDiagnostics
import io.github.alexistrejo.pimienta.pos.desktop.presentation.PrinterSetupOperations
import io.github.alexistrejo.pimienta.pos.desktop.presentation.RemoteOperations
import io.github.alexistrejo.pimienta.pos.desktop.presentation.ScreenPorts
import io.github.alexistrejo.pimienta.pos.desktop.printing.DesktopPortAccess
import io.github.alexistrejo.pimienta.pos.desktop.printing.DesktopPrinterDiscovery
import io.github.alexistrejo.pimienta.pos.desktop.printing.DesktopPrinterFactory
import io.github.alexistrejo.pimienta.pos.desktop.printing.DesktopPrinterPreferences
import io.github.alexistrejo.pimienta.pos.desktop.printing.DesktopPrinterTarget
import io.github.alexistrejo.pimienta.pos.desktop.printing.desktopTestPrintMessage
import io.github.alexistrejo.pimienta.pos.desktop.sync.DeviceRenameResult
import io.github.alexistrejo.pimienta.pos.desktop.sync.runForegroundSync
import io.github.alexistrejo.pimienta.pos.domain.Product
import io.github.alexistrejo.pimienta.pos.hardware.EscPosEncoder
import io.github.alexistrejo.pimienta.pos.hardware.OperationalDocument
import io.github.alexistrejo.pimienta.pos.hardware.PrintableLine
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Wires the screen-holder ports for one runtime mode (Mobile AndroidScreenPorts): Room-backed operations,
// server calls, scheduler and printer test.
internal fun DesktopAppContainer.screenPorts(repository: DesktopPosRepository): ScreenPorts = ScreenPorts(
    mode = repository.mode(),
    sale = repository,
    shiftOpening = repository,
    shiftClose = repository,
    manager = repository,
    devices = repository,
    setup = repository,
    remote = DesktopRemoteOperations(this),
    scheduler = taskScheduler,
    diagnostics = DesktopDeviceDiagnostics(this, repository.mode()),
    printer = DesktopPrinterSetupOperations(printerPreferences),
)

// Saved printer (outside the database, so a training reset keeps it) and OS discovery for the devices panel.
private class DesktopPrinterSetupOperations(private val preferences: DesktopPrinterPreferences) : PrinterSetupOperations {
    override fun target(): DesktopPrinterTarget? = preferences.target()
    override fun save(target: DesktopPrinterTarget) = preferences.save(target)
    override fun clear() = preferences.clear()
    override suspend fun spoolerPrinters(): List<String> = DesktopPrinterDiscovery.spoolerPrinters()
    override suspend fun ports(): List<String> = DesktopPrinterDiscovery.ports()
    override suspend fun portAccess(name: String): DesktopPortAccess = DesktopPrinterDiscovery.portAccess(name)
}

// Repository for the container's active mode.
internal fun DesktopAppContainer.repository(mode: RuntimeMode = this.mode) = DesktopPosRepository(operations(mode), localSettings)

// Production server calls backed by DesktopRemoteCalls and the sync pipeline.
private class DesktopRemoteOperations(private val container: DesktopAppContainer) : RemoteOperations {
    private val calls get() = container.remoteCalls

    override suspend fun syncNow(): String = runForegroundSync(container.syncPipeline, container.provider)

    override suspend fun createProduct(
        name: String,
        salePriceCentavos: Long,
        saleCategory: String,
        barcode: String?,
        createdByOperatorId: Long?,
        controlledStock: Boolean,
    ): Result<Product> = calls.createProduct(name, salePriceCentavos, saleCategory, barcode, createdByOperatorId, controlledStock)

    override suspend fun updateProduct(
        product: Product,
        name: String,
        salePriceCentavos: Long,
        controlledStock: Boolean,
        barcode: String?,
        saleCategory: String,
    ): Result<Product> = calls.updateProduct(product, name, salePriceCentavos, controlledStock, barcode, saleCategory)

    override fun pendingDeviceName(): String? = calls.pendingDeviceName()

    override suspend fun renameDevice(name: String): DeviceRenameResult = calls.renameDevice(name)
}

// Prints the ESC/POS test ticket (and opens the drawer) on the printer a sale would use in this mode.
private class DesktopDeviceDiagnostics(
    private val container: DesktopAppContainer,
    private val mode: RuntimeMode,
) : DeviceDiagnostics {
    override suspend fun printTestTicket(): String = withContext(Dispatchers.IO) {
        val target = container.printerPreferences.target()
        val printer = DesktopPrinterFactory.create(target, mode)
        val document = OperationalDocument(
            title = "Prueba de impresión",
            folio = "TEST",
            occurredAt = Instant.now(),
            lines = listOf(PrintableLine("POS-5890A", "1", 0)),
            totalCentavos = 0,
        )
        val result = printer.print(EscPosEncoder(printer.profile).encode(document, openDrawer = true))
        desktopTestPrintMessage(result, target)
    }
}

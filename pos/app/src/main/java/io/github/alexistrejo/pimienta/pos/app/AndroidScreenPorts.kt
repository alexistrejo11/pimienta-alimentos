package io.github.alexistrejo.pimienta.pos.app

import android.content.Context
import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.data.sync.DeviceRenameResult
import io.github.alexistrejo.pimienta.pos.data.sync.ProvisioningRepository
import io.github.alexistrejo.pimienta.pos.data.sync.runForegroundSync
import io.github.alexistrejo.pimienta.pos.domain.PosRepository
import io.github.alexistrejo.pimienta.pos.domain.Product
import io.github.alexistrejo.pimienta.pos.hardware.EscPosEncoder
import io.github.alexistrejo.pimienta.pos.hardware.OperationalDocument
import io.github.alexistrejo.pimienta.pos.hardware.PeripheralStatus
import io.github.alexistrejo.pimienta.pos.hardware.PrintableLine
import io.github.alexistrejo.pimienta.pos.hardware.PrinterFactory
import io.github.alexistrejo.pimienta.pos.hardware.PrinterLink
import io.github.alexistrejo.pimienta.pos.hardware.testPrintMessage
import io.github.alexistrejo.pimienta.pos.presentation.DeviceDiagnostics
import io.github.alexistrejo.pimienta.pos.presentation.RemoteOperations
import io.github.alexistrejo.pimienta.pos.presentation.ScreenPorts
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Wires the screen-holder ports for one runtime mode: Room-backed operations, server calls, scheduler, printer test.
internal fun PosApplication.screenPorts(repository: PosRepository): ScreenPorts = ScreenPorts(
    mode = repository.mode(),
    sale = repository,
    shiftOpening = repository,
    shiftClose = repository,
    manager = repository,
    devices = repository,
    setup = repository,
    remote = AndroidRemoteOperations(this),
    scheduler = taskScheduler,
    diagnostics = AndroidDeviceDiagnostics(this, repository.mode()),
)

// Production server calls backed by the provisioning repository and the sync pipeline.
private class AndroidRemoteOperations(private val app: PosApplication) : RemoteOperations {
    private val provisioning by lazy { ProvisioningRepository(app, app.databaseProvider) }

    override suspend fun syncNow(): String = runForegroundSync(app)

    override suspend fun createProduct(
        name: String,
        salePriceCentavos: Long,
        saleCategory: String,
        barcode: String?,
        createdByOperatorId: Long?,
        controlledStock: Boolean,
    ): Result<Product> = provisioning.createProduct(name, salePriceCentavos, saleCategory, barcode, createdByOperatorId, controlledStock)

    override suspend fun updateProduct(
        product: Product,
        name: String,
        salePriceCentavos: Long,
        controlledStock: Boolean,
        barcode: String?,
        saleCategory: String,
    ): Result<Product> = provisioning.updateProduct(product, name, salePriceCentavos, controlledStock, barcode, saleCategory)

    override fun pendingDeviceName(): String? = provisioning.pendingDeviceName()

    override suspend fun renameDevice(name: String): DeviceRenameResult = provisioning.renameDevice(name)
}

// Prints the ESC/POS test ticket (and opens the drawer) on whichever route the tablet would use for a sale.
private class AndroidDeviceDiagnostics(context: Context, private val mode: RuntimeMode) : DeviceDiagnostics {
    private val context = context.applicationContext

    override suspend fun printTestTicket(): String = withContext(Dispatchers.IO) {
        val printer = PrinterFactory.create(context, mode)
        val encoder = EscPosEncoder(printer.profile)
        val document = OperationalDocument(
            title = "Prueba de impresión",
            folio = "TEST",
            occurredAt = Instant.now(),
            lines = listOf(PrintableLine("POS-5890A", "1", 0)),
            totalCentavos = 0,
        )
        val result = printer.print(encoder.encode(document, openDrawer = true))
        val availability = PrinterFactory.availability(context, mode)
        val link = if (availability.status == PeripheralStatus.READY) availability.link else PrinterLink.NONE
        testPrintMessage(result, link)
    }
}

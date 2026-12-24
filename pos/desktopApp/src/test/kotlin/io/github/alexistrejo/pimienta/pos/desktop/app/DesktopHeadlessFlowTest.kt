package io.github.alexistrejo.pimienta.pos.desktop.app

import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopPosDatabase
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.ProductEntity
import io.github.alexistrejo.pimienta.pos.desktop.sync.InMemorySecretBackend
import io.github.alexistrejo.pimienta.pos.desktop.sync.SyncTestPayloads
import io.github.alexistrejo.pimienta.pos.desktop.usecase.toDomain
import io.github.alexistrejo.pimienta.pos.domain.CartLine
import io.github.alexistrejo.pimienta.pos.domain.InventoryMovementKind
import io.github.alexistrejo.pimienta.pos.domain.Money
import io.github.alexistrejo.pimienta.pos.domain.PaymentMethod
import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopDatabaseClosingException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Path
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue

// End-to-end Desktop flow through the composition root, without UI: the same wiring X6b will drive.
class DesktopHeadlessFlowTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val cashierId = "user-debug-cashier"
    private val managerId = "user-debug-manager"
    private val adminId = "user-debug-admin"
    private val trainingPin = "1234"

    private fun container(dir: Path, isDebug: Boolean = true) =
        DesktopAppContainer(dataDir = dir, isDebug = isDebug, appVersionName = "2.0.0-test", secrets = InMemorySecretBackend())

    private fun line(product: ProductEntity, quantity: Int) = CartLine(
        productId = product.id,
        name = product.name,
        category = product.saleCategory,
        unitPriceCentavos = Money.fromInput(product.price)!!,
        stockPolicy = product.stockPolicy,
        quantity = quantity,
    )

    // Background print drains run on the container scope; wait until none is left to print.
    private suspend fun awaitPrintQueueDrained(db: DesktopPosDatabase) = withTimeout(10_000) {
        val queue = db.syncAndPrintDao()
        while (listOf("PENDING", "PRINTING", "FAILED").any { queue.listPrintJobsByStatus(it).isNotEmpty() }) delay(20)
    }

    @Test
    fun trainingRunsAFullShiftAndPrintsThroughTheSimulatedPrinter() = runBlocking {
        val dir = tempFolder.newFolder().toPath()
        container(dir).use { app ->
            assertEquals(RuntimeMode.SANDBOX, app.mode)
            app.start()
            app.awaitActiveDatabaseReady()

            val db = app.provider.database()
            assertEquals(129, db.catalogDao().listProducts().size)
            assertEquals(3, db.userAndDeviceDao().listActiveUsers().size)
            assertNotNull(db.userAndDeviceDao().currentDevice())

            val ops = app.operations()
            val shift = ops.openShift(cashierId, 50_000L)!!
            val product = db.catalogDao().listProducts().first { it.available }
            val sale = ops.confirmSale(UUID.randomUUID().toString(), shift.id, listOf(line(product, 2)), PaymentMethod.CASH, 100_000L).getOrThrow()
            app.taskScheduler.enqueuePrint()
            awaitPrintQueueDrained(db)

            val admin = db.userAndDeviceDao().findUserById(adminId)!!.toDomain()
            assertTrue(ops.cancelCashSale(sale, admin, "Cliente se arrepintió"))
            val kept = ops.confirmSale(UUID.randomUUID().toString(), shift.id, listOf(line(product, 1)), PaymentMethod.CASH, 100_000L).getOrThrow()
            assertTrue(ops.recordInventoryMovement(shift, product.toDomain(), 1, InventoryMovementKind.WASTE, "Caducado"))
            assertNotNull(ops.recordCashWithdrawal(shift, 10_000L, managerId, trainingPin))
            ops.requestTicketReprint(kept.id)

            val expected = 50_000L + kept.totalCentavos - 10_000L
            val attempt = ops.submitCashCount(shift, expected, "total=$expected")!!
            val manager = db.userAndDeviceDao().findUserById(managerId)!!.toDomain()
            assertEquals(Result.success(true), ops.approveShiftClose(shift, attempt, manager, trainingPin))
            app.taskScheduler.enqueuePrint()
            awaitPrintQueueDrained(db)

            val printed = db.syncAndPrintDao().listPrintJobsByStatus("PRINTED").map { it.documentType }
            assertTrue(printed.containsAll(listOf("SALE", "CASH_WITHDRAWAL", "SHIFT_CLOSE")))
            assertEquals("CLOSED", db.operationsDao().findShiftById(shift.id)?.status)
            assertEquals(expected, db.operationsDao().findShiftClose(shift.id)?.expectedCashCentavos)
            // Training never syncs: events stay local.
            assertTrue(db.syncAndPrintDao().listOutboxEvents().all { it.status == "PENDING" })

            app.resetTrainingPlayground()
            assertNull(db.operationsDao().findShiftById(shift.id))
            assertEquals(129, db.catalogDao().listProducts().size)
        }
    }

    @Test
    fun restartKeepsTrainingSalesAndModeChangesPersist() = runBlocking {
        val dir = tempFolder.newFolder().toPath()
        val shiftId = container(dir).use { app ->
            app.start()
            app.awaitActiveDatabaseReady()
            app.operations().openShift(cashierId, 0L)!!.id
        }

        container(dir).use { app ->
            app.start()
            app.awaitActiveDatabaseReady()
            assertEquals("OPEN", app.provider.database().operationsDao().findShiftById(shiftId)?.status)

            app.exitTrainingMode()
            assertEquals(RuntimeMode.PRODUCTION, app.mode)
            assertEquals(0, app.provider.database(RuntimeMode.SANDBOX).catalogDao().listProducts().size)
        }

        // A release build reads the persisted mode instead of its own default.
        container(dir, isDebug = false).use { app ->
            assertEquals(RuntimeMode.PRODUCTION, app.mode)
            app.enterTrainingMode()
            assertEquals(129, app.provider.database().catalogDao().listProducts().size)
        }
    }

    @Test
    fun shutdownStopsBackgroundWorkKeepsCommittedSalesAndRefusesLateWrites() = runBlocking {
        val dir = tempFolder.newFolder().toPath()
        val app = container(dir)
        app.start()
        app.awaitActiveDatabaseReady()
        val ops = app.operations()
        val shift = ops.openShift(cashierId, 0L)!!
        val product = app.provider.database().catalogDao().listProducts().first { it.available }
        val sale = ops.confirmSale(UUID.randomUUID().toString(), shift.id, listOf(line(product, 1)), PaymentMethod.CASH, 100_000L).getOrThrow()
        app.taskScheduler.enqueuePrint()

        assertTrue(app.shutdown(timeoutMillis = 10_000))
        assertTrue(app.scope.coroutineContext[Job]!!.isCancelled)
        try {
            ops.confirmSale(UUID.randomUUID().toString(), shift.id, listOf(line(product, 1)), PaymentMethod.CASH, 100_000L)
            fail("A sale after shutdown must be refused")
        } catch (expected: DesktopDatabaseClosingException) {
        }

        container(dir).use { reopened ->
            reopened.start()
            reopened.awaitActiveDatabaseReady()
            assertNotNull(reopened.provider.database().operationsDao().findSaleById(sale.id))
        }
    }

    @Test
    fun productionEnrollsSellsAndPushesTheSaleThroughBackgroundSync() = runBlocking {
        val events = ConcurrentLinkedQueue<String>()
        val server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = when (request.path!!.substringBefore('?')) {
                    "/api/v1/pos/devices/enroll" -> json(ENROLL_JSON)
                    "/api/v1/pos/sync/bootstrap" -> json(SyncTestPayloads.bootstrapJson(deviceName = "Caja 1", lastDeviceSequence = null))
                    "/api/v1/pos/sync/changes" -> json("""{"schemaVersion":1,"nextCursor":"cur-2","operations":[]}""")
                    "/api/v1/pos/telemetry/events" -> json("""{"accepted":0}""")
                    "/api/v1/pos/sync/events" -> {
                        val body = request.body.readUtf8()
                        events += body
                        val ids = Regex("\"eventId\":\"([^\"]+)\"").findAll(body).map { it.groupValues[1] }
                        json("""{"results":[${ids.joinToString(",") { """{"eventId":"$it","status":"ACCEPTED"}""" }}]}""")
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
            start()
        }
        try {
            container(tempFolder.newFolder().toPath()).use { app ->
                app.provider.modes.setMode(RuntimeMode.PRODUCTION)
                app.start()
                app.awaitActiveDatabaseReady()

                app.enroller.enroll(server.url("/").toString().trimEnd('/'), code = "CODE-1", name = "Caja 1")
                val db = app.provider.database()
                assertEquals(2, db.catalogDao().listProducts().size)

                val ops = app.operations()
                val shift = ops.openShift("op-1", 20_000L)!!
                val product = db.catalogDao().findProductById("p-1")!!
                ops.confirmSale(UUID.randomUUID().toString(), shift.id, listOf(line(product, 1)), PaymentMethod.CASH, 2_000L).getOrThrow()
                app.taskScheduler.enqueueSync()

                withTimeout(10_000) {
                    while (db.syncAndPrintDao().listOutboxEvents().any { it.status != "SYNCED" }) delay(20)
                }
                val pushed = events.joinToString("\n")
                assertTrue(pushed.contains("SHIFT_OPENED"))
                assertTrue(pushed.contains("SALE_CONFIRMED"))
                // Production without a saved printer keeps the ticket waiting instead of dropping it.
                app.taskScheduler.enqueuePrint()
                withTimeout(10_000) {
                    while (db.syncAndPrintDao().listPrintJobsByStatus("FAILED").isEmpty()) delay(20)
                }
                assertEquals("NO_PRINTER", db.syncAndPrintDao().listPrintJobsByStatus("FAILED").single().lastError)
            }
        } finally {
            server.shutdown()
        }
    }

    private fun json(body: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(body)

    private companion object {
        val ENROLL_JSON = """
            {"deviceId":"dev-1","visibleCode":"T1","status":"ACTIVE",
             "site":{"id":"site-1","name":"Sede Centro","address":"Calle 1","currency":"MXN"},
             "accessToken":"acc-1","refreshToken":"ref-1",
             "accessTokenExpiresInSeconds":900,"refreshTokenExpiresInSeconds":2592000,
             "refreshTokenMaxExpiresInSeconds":31536000,"minAppVersion":"1.0.0",
             "eventSchemaVersions":{"SALE_CONFIRMED":1},"lastDeviceSequence":null}
        """.trimIndent()
    }
}

package io.github.alexistrejo.pimienta.pos.desktop.sync

import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.data.sync.DeviceApi
import io.github.alexistrejo.pimienta.pos.data.sync.DeviceApiFactory
import io.github.alexistrejo.pimienta.pos.data.sync.EventResult
import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopDatabaseProvider
import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopPosDatabase
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.CatalogCategoryEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.DeviceEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.LocalUserEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.OutboxEventEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.ProductEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.SiteEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.SyncStateEntity
import io.github.alexistrejo.pimienta.pos.desktop.usecase.FixedRuntimeModeStore
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DesktopCatalogSyncTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var provider: DesktopDatabaseProvider
    private lateinit var db: DesktopPosDatabase
    private lateinit var config: DesktopDeviceConfigStore
    private lateinit var sync: DesktopCatalogSync

    @Before
    fun setUp() {
        provider = DesktopDatabaseProvider(FixedRuntimeModeStore(RuntimeMode.PRODUCTION), dataDir = folder.root.toPath())
        db = provider.database(RuntimeMode.PRODUCTION)
        config = DesktopDeviceConfigStore(folder.root.toPath().resolve("device.properties"))
        sync = DesktopCatalogSync(provider, config, now = { 1_000L })
    }

    @After
    fun tearDown() = provider.close()

    private suspend fun seedEnrolledDevice(nextSequence: Long = 3) {
        db.catalogDao().upsertSite(SiteEntity("site-1", "Sede Centro", "Calle 1", "MXN"))
        db.userAndDeviceDao().upsertDevice(DeviceEntity("dev-1", "Caja 1", "T1", nextSequence, "site-1", "ACTIVE"))
        db.syncAndPrintDao().upsertSyncState(SyncStateEntity(baseUrl = "https://api.test", status = "ENROLLED"))
    }

    private suspend fun insertEvent(id: String, sequence: Long, status: String = "IN_FLIGHT") =
        db.syncAndPrintDao().insertOutboxEvent(OutboxEventEntity(id, sequence, "SALE_CONFIRMED", "sale-$id", status, 10L))

    @Test
    fun bootstrapReplacesCatalogKeepsOutboxAndMarksSyncedEvents() = runBlocking {
        seedEnrolledDevice(nextSequence = 3)
        db.catalogDao().upsertProducts(listOf(ProductEntity("old", "OLD", null, "Viejo", "X", "PIECE", "1.00", "1.00", true, "0", "0", "UNLIMITED", null)))
        db.userAndDeviceDao().upsertUsers(listOf(LocalUserEntity("old-op", "Viejo", "CASHIER", "h", true)))
        insertEvent("ev-1", 1)
        insertEvent("ev-2", 2)

        sync.applyBootstrap(SyncTestPayloads.bootstrap(), listOf(EventResult("ev-1", "ACCEPTED", incidentId = "inc-1")))

        assertEquals(listOf("p-1", "p-2"), db.catalogDao().listProducts().map { it.id }.sorted())
        val agua = db.catalogDao().findProductById("p-1")!!
        assertEquals("15.00", agua.price)
        assertEquals("8.00", agua.cost)
        assertEquals("24", agua.stock)
        assertEquals("24", agua.centralStock)
        assertEquals("UNLIMITED", db.catalogDao().findProductById("p-2")!!.stockPolicy)
        assertEquals(listOf("CASHIER", "ADMIN"), listOf("op-1", "op-2").map { db.userAndDeviceDao().findUserById(it)!!.role })
        assertNull(db.userAndDeviceDao().findUserById("old-op"))
        assertEquals(
            listOf("Bebidas", "Comida", "Varios"),
            db.catalogDao().listActiveCategories().map(CatalogCategoryEntity::name),
        )
        val policy = db.catalogDao().currentPolicy()!!
        assertEquals("""["Varios","Bebidas"]""", policy.openAmountCategoriesJson)
        assertEquals(12, policy.staleCatalogWarnHours)
        assertEquals(50000L, policy.highSaleWarningCentavos)
        assertTrue(policy.allowNegativeStock)

        // Server last sequence 7 is ahead of local 3: the next local event must be 8.
        val device = db.userAndDeviceDao().currentDevice()!!
        assertEquals(8L, device.nextEventSequence)
        assertEquals("Caja servidor", device.name)

        val state = db.syncAndPrintDao().currentSyncState()!!
        assertEquals("cur-1", state.changesCursor)
        assertEquals("snap-1", state.bootstrapSnapshotId)
        assertEquals("ONLINE", state.status)
        assertEquals("https://api.test", state.baseUrl)
        assertEquals(1_000L, state.lastSuccessfulAtEpochMillis)

        val events = db.syncAndPrintDao().listOutboxEvents().associateBy { it.id }
        assertEquals("SYNCED", events.getValue("ev-1").status)
        assertEquals("inc-1", events.getValue("ev-1").incidentId)
        assertEquals("IN_FLIGHT", events.getValue("ev-2").status)
    }

    @Test
    fun bootstrapWithoutLocalDeviceDoesNotCreateOne() = runBlocking {
        sync.applyBootstrap(SyncTestPayloads.bootstrap())
        assertNull(db.userAndDeviceDao().currentDevice())
        assertEquals(2, db.catalogDao().countProducts())
    }

    @Test
    fun repeatedSnapshotIdRollsBackTheWholeImportLikeMobile() = runBlocking {
        seedEnrolledDevice()
        sync.applyBootstrap(SyncTestPayloads.bootstrap(snapshotId = "snap-1", cursor = "cur-1"))

        val failure = runCatching { sync.applyBootstrap(SyncTestPayloads.bootstrap(snapshotId = "snap-1", cursor = "cur-2")) }

        assertTrue(failure.isFailure)
        assertEquals("cur-1", db.syncAndPrintDao().currentSyncState()?.changesCursor)
        assertEquals(2, db.catalogDao().countProducts())
    }

    @Test
    fun changesApplyEveryEntityAndAdvanceTheCursor() = runBlocking {
        seedEnrolledDevice()
        sync.applyBootstrap(SyncTestPayloads.bootstrap())
        insertEvent("ev-9", 9)

        sync.applyChanges(
            SyncTestPayloads.changes(
                """
                {"schemaVersion":1,"nextCursor":"cur-2","operations":[
                  {"op":"UPSERT","entity":"product","id":"p-3","data":{"id":"p-3","sku":"JUGO","name":"Jugo","saleCategory":"Jugos","unit":"PIECE","priceCentavos":2250,"costCentavos":1000,"available":true,"stockQuantity":3,"stockMinQuantity":1,"stockPolicy":"CONTROLLED"}},
                  {"op":"deactivate","entity":"product","id":"p-2"},
                  {"op":"upsert","entity":"operator","id":"op-3","data":{"id":"op-3","displayName":"Gerente Demo","role":"manager","pinHash":"h3","active":true}},
                  {"op":"deactivate","entity":"user","id":"op-1"},
                  {"op":"upsert","entity":"policies","id":"site-1","data":{"allowOpenProducts":false,"openAmountCategories":["Donativos"],"stockless":true}}
                ],
                 "site":{"id":"site-1","name":"Sede Centro Renombrada","address":"Calle 2","currency":"MXN"}}
                """.trimIndent(),
            ),
            listOf(EventResult("ev-9", "DUPLICATE")),
        )

        assertEquals(listOf("p-1", "p-3"), db.catalogDao().listProducts().map { it.id }.sorted())
        assertEquals("22.50", db.catalogDao().findProductById("p-3")!!.price)
        assertNull(db.userAndDeviceDao().findUserById("op-1"))
        assertEquals("MANAGER", db.userAndDeviceDao().findUserById("op-3")!!.role)
        val policy = db.catalogDao().currentPolicy()!!
        assertTrue(policy.stockless)
        assertFalse(policy.allowOpenProducts)
        assertEquals("""["Donativos"]""", policy.openAmountCategoriesJson)
        assertTrue(db.catalogDao().listActiveCategories().map { it.name }.containsAll(listOf("Jugos", "Donativos")))
        assertEquals(SiteEntity("site-1", "Sede Centro Renombrada", "Calle 2", "MXN"), db.catalogDao().currentSite())
        val state = db.syncAndPrintDao().currentSyncState()!!
        assertEquals("cur-2", state.changesCursor)
        assertEquals("ONLINE", state.status)
        assertEquals("SYNCED", db.syncAndPrintDao().listOutboxEvents().single().status)
    }

    @Test
    fun siteWithDifferentIdReplacesThePreviousRowAndPolicyDeactivateClearsProjection() = runBlocking {
        seedEnrolledDevice()
        sync.applyBootstrap(SyncTestPayloads.bootstrap())

        sync.applyChanges(
            SyncTestPayloads.changes(
                """
                {"schemaVersion":1,"nextCursor":"cur-3","operations":[
                  {"op":"upsert","entity":"site","id":"site-2","data":{"id":"site-2","name":"Sede Norte"}},
                  {"op":"deactivate","entity":"policy","id":"site-1"}]}
                """.trimIndent(),
            ),
        )

        assertEquals(SiteEntity("site-2", "Sede Norte", "", "MXN"), db.catalogDao().currentSite())
        assertNull(db.catalogDao().currentPolicy())
        assertTrue(db.catalogDao().listActiveCategories().isEmpty())
    }

    @Test
    fun unsupportedOperationRollsBackEarlierOperationsAndKeepsTheCursor() = runBlocking {
        seedEnrolledDevice()
        sync.applyBootstrap(SyncTestPayloads.bootstrap())

        val failure = runCatching {
            sync.applyChanges(
                SyncTestPayloads.changes(
                    """
                    {"schemaVersion":1,"nextCursor":"cur-bad","operations":[
                      {"op":"deactivate","entity":"product","id":"p-1"},
                      {"op":"upsert","entity":"promotion","id":"x"}]}
                    """.trimIndent(),
                ),
            )
        }

        assertEquals("Unsupported POS change entity: promotion", failure.exceptionOrNull()?.message)
        assertEquals(2, db.catalogDao().countProducts())
        assertEquals("cur-1", db.syncAndPrintDao().currentSyncState()?.changesCursor)
    }

    @Test
    fun changesWithoutLocalSiteFail() = runBlocking {
        val failure = runCatching {
            sync.applyChanges(SyncTestPayloads.changes("""{"schemaVersion":1,"nextCursor":"c","operations":[]}"""))
        }
        assertEquals("Cannot apply POS changes without a local site", failure.exceptionOrNull()?.message)
        assertNull(db.syncAndPrintDao().currentSyncState())
    }

    @Test
    fun pendingRenameIsPushedConfirmedOrKeptAndSurvivesBootstrap() = runBlocking {
        seedEnrolledDevice()
        val server = MockWebServer().apply { start() }
        try {
            val api: DeviceApi = DeviceApiFactory.create(server.url("/").toString()) { "acc" }
            assertTrue(sync.pushPendingDeviceName(api))
            assertEquals(0, server.requestCount)

            config.savePendingDeviceName("  Caja Norte  ")
            server.enqueue(MockResponse().setResponseCode(503))
            assertFalse(sync.pushPendingDeviceName(api))
            assertEquals("Caja Norte", sync.pendingDeviceName())

            // A bootstrap overwrites the device name with the server's; the pending rename is put back.
            sync.applyBootstrap(SyncTestPayloads.bootstrap(deviceName = "Caja servidor"))
            sync.reapplyPendingDeviceName()
            assertEquals("Caja Norte", db.userAndDeviceDao().currentDevice()?.name)

            server.enqueue(
                MockResponse().setHeader("Content-Type", "application/json").setBody(
                    """{"deviceId":"dev-1","visibleCode":"T1","status":"ACTIVE","deviceName":"Caja Norte (T1)",
                        "site":{"id":"site-1","name":"Sede Centro"}}""",
                ),
            )
            assertTrue(sync.pushPendingDeviceName(api))
            assertNull(config.pendingDeviceName())
            assertEquals("Caja Norte (T1)", db.userAndDeviceDao().currentDevice()?.name)
            server.takeRequest()
            assertEquals("""{"deviceName":"Caja Norte"}""", server.takeRequest().body.readUtf8())
        } finally {
            server.shutdown()
        }
    }
}

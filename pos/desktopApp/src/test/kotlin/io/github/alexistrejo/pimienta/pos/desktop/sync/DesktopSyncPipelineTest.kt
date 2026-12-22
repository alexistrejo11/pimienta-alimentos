package io.github.alexistrejo.pimienta.pos.desktop.sync

import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.data.sync.DeviceSession
import io.github.alexistrejo.pimienta.pos.data.sync.DeviceSessionPolicy
import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopDatabaseProvider
import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopPosDatabase
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.DeviceEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.OutboxEventEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.SyncStateEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.TelemetryEventEntity
import io.github.alexistrejo.pimienta.pos.desktop.usecase.FixedRuntimeModeStore
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.ConcurrentLinkedQueue

class DesktopSyncPipelineTest {
    @get:Rule
    val folder = TemporaryFolder()

    // Answers by endpoint; each endpoint pops scripted responses and falls back to its default.
    private class Routes : Dispatcher() {
        val scripted = mutableMapOf<String, ConcurrentLinkedQueue<MockResponse>>()
        val defaults = mutableMapOf<String, MockResponse>()
        val seen = ConcurrentLinkedQueue<RecordedRequest>()

        fun script(path: String, vararg responses: MockResponse) {
            scripted.getOrPut(path) { ConcurrentLinkedQueue() }.addAll(responses)
        }

        override fun dispatch(request: RecordedRequest): MockResponse {
            seen += request
            val path = request.path!!.substringBefore('?')
            return scripted[path]?.poll() ?: defaults[path] ?: MockResponse().setResponseCode(404)
        }

        fun paths() = seen.map { it.path!!.substringBefore('?') }
        fun bodiesOf(path: String) = seen.filter { it.path!!.startsWith(path) }.map { it.body.readUtf8() }
    }

    private lateinit var server: MockWebServer
    private lateinit var routes: Routes
    private lateinit var modes: FixedRuntimeModeStore
    private lateinit var provider: DesktopDatabaseProvider
    private lateinit var db: DesktopPosDatabase
    private lateinit var secrets: InMemorySecretBackend
    private lateinit var tokens: DesktopDeviceTokenStore
    private lateinit var catalogSync: DesktopCatalogSync
    private var reenrollmentCallbacks = 0
    private val clock = 1_766_340_000_000L

    @Before
    fun setUp() {
        routes = Routes()
        routes.defaults[EVENTS] = json("""{"results":[]}""")
        routes.defaults[CHANGES] = json("""{"schemaVersion":1,"nextCursor":"cur-2","operations":[]}""")
        routes.defaults[BOOTSTRAP] = json(SyncTestPayloads.bootstrapJson(snapshotId = "snap-2", cursor = "cur-boot"))
        routes.defaults[TELEMETRY] = json("""{"accepted":0}""")
        server = MockWebServer().apply { dispatcher = routes; start() }
        modes = FixedRuntimeModeStore(RuntimeMode.PRODUCTION)
        provider = DesktopDatabaseProvider(modes, dataDir = folder.root.toPath())
        db = provider.database(RuntimeMode.PRODUCTION)
        secrets = InMemorySecretBackend()
        tokens = DesktopDeviceTokenStore(secrets)
        catalogSync = DesktopCatalogSync(provider, DesktopDeviceConfigStore(folder.root.toPath().resolve("device.properties")), now = { clock })
    }

    @After
    fun tearDown() {
        provider.close()
        server.shutdown()
    }

    private fun pipeline() = DesktopSyncPipeline(
        provider = provider,
        session = DeviceSession(tokens),
        catalogSync = catalogSync,
        appVersionName = "2.0.0-test",
        onReenrollmentRequired = { reenrollmentCallbacks++ },
        now = { clock },
    )

    private fun json(body: String, code: Int = 200) =
        MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body)

    // Enrolled production device with a synced catalog (cursor cur-1) and valid tokens.
    private suspend fun seedEnrolled(deviceSiteId: String? = "site-1") {
        db.userAndDeviceDao().upsertDevice(DeviceEntity("dev-1", "Caja 1", "T1", 20, deviceSiteId, "ACTIVE"))
        catalogSync.applyBootstrap(SyncTestPayloads.bootstrap(lastDeviceSequence = null))
        if (deviceSiteId == null) db.userAndDeviceDao().upsertDevice(db.userAndDeviceDao().currentDevice()!!.copy(siteId = null))
        val state = db.syncAndPrintDao().currentSyncState()!!
        db.syncAndPrintDao().upsertSyncState(state.copy(baseUrl = server.url("/").toString().trimEnd('/')))
        tokens.save("acc-1", "ref-1")
    }

    private suspend fun queueEvent(id: String, sequence: Long, status: String = "PENDING") =
        db.syncAndPrintDao().insertOutboxEvent(
            OutboxEventEntity(
                id = id, sequence = sequence, type = "SALE_CONFIRMED", aggregateId = "sale-$id", status = status,
                createdAtEpochMillis = clock - 60_000, payloadJson = """{"saleId":"sale-$id"}""",
            ),
        )

    private suspend fun event(id: String) = db.syncAndPrintDao().listOutboxEvents().single { it.id == id }
    private suspend fun state() = db.syncAndPrintDao().currentSyncState()!!

    @Test
    fun skipsInTrainingModeOrWhenNotEnrolled() = runBlocking {
        assertEquals(DesktopSyncOutcome.SKIPPED, pipeline().run())
        seedEnrolled()
        modes.setMode(RuntimeMode.SANDBOX)
        assertEquals(DesktopSyncOutcome.SKIPPED, pipeline().run())
        assertEquals(0, routes.seen.size)
    }

    @Test
    fun pushesTheOutboxPullsChangesAndUploadsTelemetry() = runBlocking {
        seedEnrolled()
        queueEvent("ev-1", 20)
        queueEvent("ev-2", 21)
        queueEvent("ev-3", 22)
        db.syncAndPrintDao().insertTelemetryEvent(TelemetryEventEntity("t-1", eventType = "boot", level = "INFO", message = "hola", occurredAtEpochMillis = clock))
        routes.script(
            EVENTS,
            json("""{"results":[{"eventId":"ev-1","status":"ACCEPTED"},{"eventId":"ev-2","status":"REJECTED","message":"bad total"}]}"""),
        )

        assertEquals(DesktopSyncOutcome.SUCCESS, pipeline().run())

        assertEquals(listOf(EVENTS, CHANGES, TELEMETRY), routes.paths())
        val sent = routes.bodiesOf(EVENTS).single()
        assertTrue(sent.contains(""""eventId":"ev-1","eventType":"SALE_CONFIRMED","schemaVersion":1,"deviceId":"dev-1","siteId":"site-1","deviceSequence":20"""))
        assertEquals("Bearer acc-1", routes.seen.first().getHeader("Authorization"))
        assertEquals("/api/v1/pos/sync/changes?cursor=cur-1", routes.seen.elementAt(1).path)
        assertEquals("SYNCED", event("ev-1").status)
        assertEquals("REJECTED", event("ev-2").status)
        assertEquals("bad total", event("ev-2").lastError)
        // Missing from the response: retried later with Mobile's 2-minute backoff.
        assertEquals("FAILED_RETRYABLE", event("ev-3").status)
        assertEquals(clock + 120_000, event("ev-3").nextAttemptAtEpochMillis)
        val telemetry = routes.bodiesOf(TELEMETRY).single()
        assertTrue(telemetry.contains(""""eventType":"boot""""))
        assertTrue(telemetry.contains(""""health":{"syncState":"ONLINE","pendingEvents":1,"oldestPendingAgeSeconds":0,"appVersion":"2.0.0-test"}"""))
        assertTrue(db.syncAndPrintDao().pendingTelemetry(10).isEmpty())
        assertEquals("cur-2", state().changesCursor)
        assertEquals("ONLINE", state().status)
        assertNull(state().lastError)
    }

    @Test
    fun validationFailureOnABatchIsolatesTheBadEvent() = runBlocking {
        seedEnrolled()
        queueEvent("ev-1", 20)
        queueEvent("ev-2", 21)
        queueEvent("ev-3", 22)
        routes.script(
            EVENTS,
            json("""{"code":"VALIDATION"}""", code = 422),
            json("""{"results":[{"eventId":"ev-1","status":"ACCEPTED"}]}"""),
            json("""{"code":"VALIDATION"}""", code = 422),
            json("""{"results":[{"eventId":"ev-3","status":"DUPLICATE"}]}"""),
        )

        assertEquals(DesktopSyncOutcome.SUCCESS, pipeline().run())

        assertEquals(4, routes.bodiesOf(EVENTS).size)
        assertEquals("SYNCED", event("ev-1").status)
        assertEquals("REJECTED", event("ev-2").status)
        assertTrue(event("ev-2").lastError!!.startsWith("HTTP 422"))
        assertEquals("SYNCED", event("ev-3").status)
        // The diagnostic is recorded and shipped with the same run's telemetry upload.
        assertTrue(routes.bodiesOf(TELEMETRY).single().contains(""""eventType":"sync_event_rejected""""))
        assertTrue(db.syncAndPrintDao().listTelemetryEvents().isEmpty())
    }

    @Test
    fun serverErrorOnPushKeepsEventsRetryableButStillPullsTheCatalog() = runBlocking {
        seedEnrolled()
        queueEvent("ev-1", 20)
        routes.script(EVENTS, MockResponse().setResponseCode(503))

        assertEquals(DesktopSyncOutcome.RETRY, pipeline().run())

        assertEquals("FAILED_RETRYABLE", event("ev-1").status)
        assertEquals(1, event("ev-1").attemptCount)
        assertEquals("cur-2", state().changesCursor)
        assertEquals("RETRYING", state().status)
        assertEquals("HTTP 503 Server Error", state().lastError)
    }

    @Test
    fun interruptedInFlightEventsAreResentOnTheNextRun() = runBlocking {
        seedEnrolled()
        queueEvent("ev-1", 20, status = "IN_FLIGHT")
        routes.script(EVENTS, json("""{"results":[{"eventId":"ev-1","status":"ACCEPTED"}]}"""))

        assertEquals(DesktopSyncOutcome.SUCCESS, pipeline().run())
        assertEquals("SYNCED", event("ev-1").status)
    }

    @Test
    fun deviceWithoutSiteLeavesEventsInFlightAndSkipsThePull() = runBlocking {
        seedEnrolled(deviceSiteId = null)
        queueEvent("ev-1", 20)

        assertEquals(DesktopSyncOutcome.SUCCESS, pipeline().run())

        assertEquals(listOf(TELEMETRY), routes.paths())
        assertEquals("IN_FLIGHT", event("ev-1").status)
    }

    @Test
    fun invalidCursorFallsBackToBootstrap() = runBlocking {
        seedEnrolled()
        routes.script(CHANGES, json("""{"errorCode":"POS_SYNC_CURSOR_INVALID"}""", code = 409))

        assertEquals(DesktopSyncOutcome.SUCCESS, pipeline().run())

        assertEquals(listOf(CHANGES, TELEMETRY, BOOTSTRAP), routes.paths())
        assertEquals("cur-boot", state().changesCursor)
        assertEquals("snap-2", state().bootstrapSnapshotId)
        assertEquals("ONLINE", state().status)
    }

    @Test
    fun otherConflictIsARetryWithoutBootstrap() = runBlocking {
        seedEnrolled()
        routes.script(CHANGES, json("""{"errorCode":"SOMETHING_ELSE"}""", code = 409))

        assertEquals(DesktopSyncOutcome.RETRY, pipeline().run())

        assertFalse(routes.paths().contains(BOOTSTRAP))
        assertEquals("cur-1", state().changesCursor)
        assertEquals("RETRYING", state().status)
    }

    @Test
    fun emptyLocalCatalogPullsABootstrapInsteadOfChanges() = runBlocking {
        seedEnrolled()
        db.catalogDao().clearProducts()

        assertEquals(DesktopSyncOutcome.SUCCESS, pipeline().run())

        assertEquals(listOf(BOOTSTRAP, TELEMETRY), routes.paths())
        assertEquals(2, db.catalogDao().countProducts())
    }

    @Test
    fun expiredAccessTokenIsRefreshedAndTheRunContinues() = runBlocking {
        seedEnrolled()
        routes.script(CHANGES, MockResponse().setResponseCode(401))
        routes.script(REFRESH, json(tokenPair("acc-2", "ref-2")))

        assertEquals(DesktopSyncOutcome.SUCCESS, pipeline().run())

        assertEquals("acc-2", tokens.access())
        assertEquals("ref-2", tokens.refresh())
        assertEquals("""{"refreshToken":"ref-1"}""", routes.bodiesOf(REFRESH).single())
        assertEquals("Bearer acc-2", routes.seen.last { it.path!!.startsWith(CHANGES) }.getHeader("Authorization"))
        assertEquals("cur-2", state().changesCursor)
    }

    @Test
    fun revokedDeviceResetsTheSessionButKeepsTheOutbox() = runBlocking {
        seedEnrolled()
        queueEvent("ev-1", 20)
        routes.script(EVENTS, json("""{"results":[{"eventId":"ev-1","status":"ACCEPTED"}]}"""))
        routes.script(CHANGES, MockResponse().setResponseCode(403))

        assertEquals(DesktopSyncOutcome.FAILURE, pipeline().run())

        assertReset(DeviceSessionPolicy.revokedDeviceMessage())
        // The server accepted it, but the pull failed before the commit that marks it synced: resent later.
        assertEquals("IN_FLIGHT", event("ev-1").status)
    }

    @Test
    fun rejectedRefreshTokenRequiresReenrollment() = runBlocking {
        seedEnrolled()
        routes.script(CHANGES, MockResponse().setResponseCode(401))
        routes.script(REFRESH, MockResponse().setResponseCode(401))

        assertEquals(DesktopSyncOutcome.FAILURE, pipeline().run())
        assertReset(DeviceSessionPolicy.invalidRefreshTokenMessage())
    }

    @Test
    fun missingTokensRequireReenrollment() = runBlocking {
        seedEnrolled()
        tokens.clear()

        assertEquals(DesktopSyncOutcome.FAILURE, pipeline().run())
        assertReset(DeviceSessionPolicy.missingRefreshTokenMessage())
        assertEquals(0, routes.seen.size)
    }

    @Test
    fun refreshNetworkFailureIsARetryWithoutReset() = runBlocking {
        seedEnrolled()
        routes.script(CHANGES, MockResponse().setResponseCode(401))
        routes.script(REFRESH, MockResponse().setResponseCode(502))

        assertEquals(DesktopSyncOutcome.RETRY, pipeline().run())

        assertEquals("acc-1", tokens.access())
        assertEquals("RETRYING", state().status)
        assertEquals(2, db.catalogDao().countProducts())
        assertEquals(0, reenrollmentCallbacks)
    }

    @Test
    fun keyringFailureIsARetryAndNeverWipesTheSession() = runBlocking {
        seedEnrolled()
        val broken = object : io.github.alexistrejo.pimienta.pos.data.sync.DeviceTokenStore {
            override fun access(): String? = throw IllegalStateException("secret-tool lookup failed with exit 1: locked")
            override fun refresh(): String? = throw IllegalStateException("locked")
            override fun save(access: String, refresh: String) = Unit
            override fun clear() = throw AssertionError("must not clear tokens")
        }
        val pipeline = DesktopSyncPipeline(provider, DeviceSession(broken), catalogSync, "2.0.0-test", { reenrollmentCallbacks++ }, { clock })

        assertEquals(DesktopSyncOutcome.RETRY, pipeline.run())

        assertEquals("RETRYING", state().status)
        assertTrue(state().lastError!!.contains("locked"))
        assertEquals(2, db.catalogDao().countProducts())
        assertEquals(0, reenrollmentCallbacks)
        assertEquals(0, routes.seen.size)
    }

    private suspend fun assertReset(reason: String) {
        assertNull(tokens.access())
        assertNull(tokens.refresh())
        assertEquals(0, db.catalogDao().countProducts())
        assertEquals(0, db.userAndDeviceDao().countUsers())
        assertNull(db.catalogDao().currentSite())
        assertEquals(1, reenrollmentCallbacks)
        assertEquals(
            SyncStateEntity(lastError = reason, status = "REQUIRES_REENROLLMENT"),
            state(),
        )
        // The device row (and its sequence clock) survives so a re-enroll never reuses sequences.
        assertEquals("dev-1", db.userAndDeviceDao().currentDevice()?.id)
    }

    private fun tokenPair(access: String, refresh: String) =
        """{"accessToken":"$access","refreshToken":"$refresh","accessTokenExpiresInSeconds":900,
            "refreshTokenExpiresInSeconds":2592000,"refreshTokenMaxExpiresInSeconds":31536000}"""

    private companion object {
        const val EVENTS = "/api/v1/pos/sync/events"
        const val CHANGES = "/api/v1/pos/sync/changes"
        const val BOOTSTRAP = "/api/v1/pos/sync/bootstrap"
        const val TELEMETRY = "/api/v1/pos/telemetry/events"
        const val REFRESH = "/api/v1/pos/devices/refresh"
    }
}

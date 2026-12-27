package io.github.alexistrejo.pimienta.pos.desktop.sync

import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.data.sync.DeviceSession
import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopDatabaseProvider
import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopPosDatabase
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.DeviceEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.SiteEntity
import io.github.alexistrejo.pimienta.pos.desktop.usecase.FixedRuntimeModeStore
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DesktopEnrollDeviceTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var server: MockWebServer
    private lateinit var provider: DesktopDatabaseProvider
    private lateinit var db: DesktopPosDatabase
    private lateinit var secrets: InMemorySecretBackend
    private lateinit var configStore: DesktopDeviceConfigStore

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        provider = DesktopDatabaseProvider(FixedRuntimeModeStore(RuntimeMode.PRODUCTION), dataDir = folder.root.toPath())
        db = provider.database(RuntimeMode.PRODUCTION)
        secrets = InMemorySecretBackend()
        configStore = DesktopDeviceConfigStore(folder.root.toPath().resolve("device.properties"))
    }

    @After
    fun tearDown() {
        provider.close()
        server.shutdown()
    }

    private fun enroller(isDebug: Boolean = true) = DesktopEnrollDevice(
        provider = provider,
        session = DeviceSession(DesktopDeviceTokenStore(secrets)),
        deviceConfig = configStore,
        catalogSync = DesktopCatalogSync(provider, configStore),
        appVersionName = "2.0.0-test",
        isDebug = isDebug,
        newId = { "generated-public-id" },
    )

    private fun baseUrl() = server.url("/").toString().trimEnd('/')

    private fun enrollJson(lastDeviceSequence: Long?) = """
        {"deviceId":"dev-1","visibleCode":"T1","status":"ACTIVE",
         "site":{"id":"site-1","name":"Sede Centro","address":"Calle 1","currency":"MXN"},
         "accessToken":"acc-1","refreshToken":"ref-1",
         "accessTokenExpiresInSeconds":900,"refreshTokenExpiresInSeconds":2592000,
         "refreshTokenMaxExpiresInSeconds":31536000,"minAppVersion":"1.0.0",
         "eventSchemaVersions":{"SALE_CONFIRMED":1},"lastDeviceSequence":${lastDeviceSequence ?: "null"}}
    """.trimIndent()

    private fun enqueueJson(body: String) =
        server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(body))

    @Test
    fun enrollPersistsTokensDeviceAndImportsTheCatalogWithTheNewAccessToken() = runBlocking {
        configStore.savePendingDeviceName("Caja vieja")
        enqueueJson(enrollJson(lastDeviceSequence = 4))
        enqueueJson(SyncTestPayloads.bootstrapJson(deviceName = "Caja 1", lastDeviceSequence = 4))

        enroller().enroll(baseUrl(), code = "CODE-1", name = "Caja 1")

        val request = server.takeRequest()
        assertEquals("/api/v1/pos/devices/enroll", request.path)
        assertNull(request.getHeader("Authorization"))
        val body = request.body.readUtf8()
        assertTrue(body.contains("\"enrollmentCode\":\"CODE-1\""))
        assertTrue(body.contains("\"devicePublicId\":\"generated-public-id\""))
        assertTrue(body.contains("\"deviceName\":\"Caja 1\""))
        assertTrue(body.contains("\"appVersion\":\"2.0.0-test\""))
        val bootstrap = server.takeRequest()
        assertEquals("/api/v1/pos/sync/bootstrap", bootstrap.path)
        assertEquals("Bearer acc-1", bootstrap.getHeader("Authorization"))

        assertEquals("generated-public-id", configStore.publicId())
        assertNull(configStore.pendingDeviceName())
        assertEquals("acc-1", DesktopDeviceTokenStore(secrets).access())
        assertEquals("ref-1", DesktopDeviceTokenStore(secrets).refresh())
        assertEquals(SiteEntity("site-1", "Sede Centro", "Calle 1", "MXN"), db.catalogDao().currentSite())
        val device = db.userAndDeviceDao().currentDevice()
        assertEquals(DeviceEntity(
            id = "dev-1", name = "Caja 1", visibleCode = "T1", nextEventSequence = 5, siteId = "site-1",
            status = "ACTIVE", minAppVersion = "1.0.0", schemaVersionsJson = """{"SALE_CONFIRMED":1}""",
        ), device)
        assertEquals(2, db.catalogDao().countProducts())
        assertEquals(2, db.userAndDeviceDao().countUsers())
        val sync = db.syncAndPrintDao().currentSyncState()!!
        assertEquals(baseUrl(), sync.baseUrl)
        assertEquals("ONLINE", sync.status)
        assertEquals("cur-1", sync.changesCursor)
        assertNull(sync.lastError)
    }

    @Test
    fun failedBootstrapKeepsTheEnrollmentAndLeavesSyncRetrying() = runBlocking {
        enqueueJson(enrollJson(lastDeviceSequence = null))
        server.enqueue(MockResponse().setResponseCode(503))

        val failure = runCatching { enroller().enroll(baseUrl(), code = "CODE-1", name = "Caja 1") }.exceptionOrNull()

        assertTrue(failure != null)
        assertEquals("acc-1", DesktopDeviceTokenStore(secrets).access())
        assertEquals("dev-1", db.userAndDeviceDao().currentDevice()?.id)
        assertEquals(0, db.catalogDao().countProducts())
        val sync = db.syncAndPrintDao().currentSyncState()!!
        assertEquals(baseUrl(), sync.baseUrl)
        assertEquals("RETRYING", sync.status)
        assertNull(sync.changesCursor)
        assertTrue(sync.lastError!!.contains("503"))
    }

    @Test
    fun reenrollReplacesSiteAndKeepsLocalSequenceWhenItIsAhead() = runBlocking {
        db.catalogDao().upsertSite(SiteEntity("site-old", "Sede vieja", "", "MXN"))
        db.userAndDeviceDao().upsertDevice(DeviceEntity("dev-1", "Caja 1", "T1", nextEventSequence = 50, siteId = "site-old"))
        enqueueJson(enrollJson(lastDeviceSequence = 3))
        enqueueJson(SyncTestPayloads.bootstrapJson(lastDeviceSequence = 3))

        enroller().enroll(baseUrl(), code = "CODE-2", name = "Caja 1")

        assertEquals("site-1", db.catalogDao().currentSite()?.id)
        assertEquals(50L, db.userAndDeviceDao().currentDevice()?.nextEventSequence)
    }

    @Test
    fun serverRejectionWritesNothingButKeepsTheGeneratedPublicId() = runBlocking {
        configStore.savePendingDeviceName("Caja 1")
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"code":"INVALID_ENROLLMENT_CODE"}"""))

        val failure = runCatching { enroller().enroll(baseUrl(), code = "BAD", name = "Caja 1") }.exceptionOrNull()

        assertTrue(failure != null)
        assertNull(secrets.read(DesktopDeviceTokenStore.TOKENS_KEY))
        assertNull(db.userAndDeviceDao().currentDevice())
        assertNull(db.catalogDao().currentSite())
        assertNull(db.syncAndPrintDao().currentSyncState())
        // Mobile saves the publicId before the call, so a retry keeps the same device identity.
        assertEquals("generated-public-id", configStore.publicId())
        assertEquals("Caja 1", configStore.pendingDeviceName())
    }

    @Test
    fun cleartextUrlIsRejectedInReleaseBeforeAnyRequest() = runBlocking {
        val failure = runCatching { enroller(isDebug = false).enroll(baseUrl(), code = "CODE-3", name = "Caja 1") }.exceptionOrNull()

        assertTrue(failure is IllegalArgumentException)
        assertEquals("La URL debe usar HTTPS en release", failure?.message)
        assertEquals(0, server.requestCount)
        assertNull(configStore.publicId())
        assertNull(secrets.read(DesktopDeviceTokenStore.TOKENS_KEY))
    }
}

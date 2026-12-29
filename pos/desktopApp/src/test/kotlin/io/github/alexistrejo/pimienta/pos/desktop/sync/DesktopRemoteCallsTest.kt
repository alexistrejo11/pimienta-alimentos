package io.github.alexistrejo.pimienta.pos.desktop.sync

import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.data.sync.DeviceSession
import io.github.alexistrejo.pimienta.pos.data.sync.PosApiUserMessages
import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopDatabaseProvider
import io.github.alexistrejo.pimienta.pos.desktop.usecase.FixedRuntimeModeStore
import io.github.alexistrejo.pimienta.pos.desktop.usecase.toDomain
import io.github.alexistrejo.pimienta.pos.domain.Money
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DesktopRemoteCallsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val server = MockWebServer()
    private lateinit var provider: DesktopDatabaseProvider
    private lateinit var calls: DesktopRemoteCalls

    @Before
    fun setUp() = runBlocking {
        server.start()
        provider = DesktopDatabaseProvider(FixedRuntimeModeStore(RuntimeMode.PRODUCTION), dataDir = folder.root.toPath())
        val config = DesktopDeviceConfigStore(folder.root.toPath().resolve("device.properties"))
        val catalogSync = DesktopCatalogSync(provider, config)
        catalogSync.applyBootstrap(SyncTestPayloads.bootstrap(lastDeviceSequence = null))
        val sync = provider.database(RuntimeMode.PRODUCTION).syncAndPrintDao()
        sync.upsertSyncState(sync.currentSyncState()!!.copy(baseUrl = server.url("/").toString().trimEnd('/')))
        val tokens = DesktopDeviceTokenStore(InMemorySecretBackend()).apply { save("acc-1", "ref-1") }
        calls = DesktopRemoteCalls(provider, DeviceSession(tokens), catalogSync, config)
    }

    @After
    fun tearDown() {
        provider.close()
        server.shutdown()
    }

    private val catalog get() = provider.database(RuntimeMode.PRODUCTION).catalogDao()

    private fun json(body: String, code: Int = 200) =
        MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body)

    @Test
    fun offerEditOnlyCallsOfferAndPersistsTheResponse() = runBlocking {
        val product = catalog.findProductById("p-1")!!.toDomain()
        server.enqueue(json("""{"id":"p-1","sku":"S1","name":"Agua","saleCategory":"Snacks","unit":"PIECE","priceCentavos":2100,"costCentavos":800,"available":false,"stockQuantity":24,"stockMinQuantity":0,"stockPolicy":"NOT_CONTROLLED"}"""))

        val updated = calls.updateProduct(product, 2_100L, false, "Snacks").getOrThrow()

        assertEquals(1, server.requestCount)
        val request = server.takeRequest()
        assertEquals("PUT", request.method)
        assertEquals("/api/v1/pos/sync/products/p-1/offer", request.path)
        assertEquals("21.00", updated.price)
        assertEquals("21.00", catalog.findProductById("p-1")!!.price)
        assertTrue(catalog.activeCategoriesForSite("site-1").any { it.name == "Snacks" })
    }

    @Test
    fun unchangedOfferSkipsTheServer() = runBlocking {
        val product = catalog.findProductById("p-1")!!.toDomain()
        calls.updateProduct(product, Money.fromCatalog(product.price), product.stockPolicy == "CONTROLLED", product.saleCategory).getOrThrow()
        assertEquals(0, server.requestCount)
    }

    @Test
    fun missingOfferFailsOnceAndKeepsTheCache() = runBlocking {
        val stored = catalog.findProductById("p-1")!!
        server.enqueue(json("""{"errorCode":"HEADQUARTER_ITEM_NOT_FOUND"}""", 404))

        val failure = calls.updateProduct(stored.toDomain(), 2_100L, false, "Bebidas").exceptionOrNull()!!

        assertEquals(1, server.requestCount)
        assertEquals(stored, catalog.findProductById("p-1"))
        assertTrue(PosApiUserMessages.forOfferEdit(failure).contains("ya no tiene oferta"))
    }
}

package io.github.alexistrejo.pimienta.pos.desktop.presentation

import io.github.alexistrejo.pimienta.pos.domain.PaymentMethod
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Cart, scan, confirmation, and restore behavior of SaleHolder against in-memory ports.
class SaleHolderTest {

    private val ops = FakeSaleOperations()
    private val remote = FakeRemoteOperations()
    private val scheduler = RecordingScheduler()

    private fun holder(scope: CoroutineScope, restored: String? = null) = SaleHolder(
        shift = testShift,
        ops = ops,
        remote = remote,
        scheduler = scheduler,
        scope = scope,
        users = { listOf(testManager) },
        policy = { null },
        io = Dispatchers.Unconfined,
        restored = restored,
    )

    @Test
    fun addingTheSameProductTwiceIncrementsQuantity() = holderTest { scope ->
        val sale = holder(scope)
        sale.add(testProduct("1"))
        sale.add(testProduct("1"))

        val cart = sale.state.value.cart
        assertEquals(1, cart.size)
        assertEquals(2, cart.single().quantity)
        assertEquals(5_000L, sale.state.value.chargeCentavos)
    }

    @Test
    fun confirmedSaleClearsDraftAndAsksSchedulerToPrintAndSync() = holderTest { scope ->
        val sale = holder(scope)
        sale.add(testProduct("1"))
        sale.requestCheckout()
        sale.setTendered("50")
        assertTrue(sale.state.value.checkout)

        sale.requestConfirm(PaymentMethod.CASH, 5_000L)
        settle()

        val state = sale.state.value
        assertTrue(state.cart.isEmpty())
        assertFalse(state.checkout)
        assertEquals("", state.tendered)
        assertEquals("F-1", state.completedFolio)
        assertEquals(1, state.pendingEvents)
        assertEquals(1, scheduler.prints)
        assertEquals(1, scheduler.syncs)
    }

    @Test
    fun failedConfirmationKeepsCartAndSkipsScheduler() = holderTest { scope ->
        ops.confirmFailure = "Sin folios"
        val sale = holder(scope)
        sale.add(testProduct("1"))
        sale.requestCheckout()

        sale.requestConfirm(PaymentMethod.CASH, 2_500L)
        settle()

        assertEquals(1, sale.state.value.cart.size)
        assertFalse(sale.state.value.busy)
        assertEquals("Sin folios", withTimeout(1_000) { sale.messages.first() })
        assertEquals(0, scheduler.prints)
        assertEquals(0, scheduler.syncs)
    }

    @Test
    fun unknownScanOpensPendingCatalogAndKnownScanAddsProduct() = holderTest { scope ->
        ops.catalog["7501"] = testProduct("1")
        val sale = holder(scope)

        sale.resolveScan(sale.acceptScan("  999  ")!!)
        assertEquals("999", sale.state.value.pendingCatalogBarcode)

        sale.dismissPendingCatalog()
        sale.resolveScan(sale.acceptScan("7501")!!)
        assertNull(sale.state.value.pendingCatalogBarcode)
        assertEquals("1", sale.state.value.cart.single().productId)
    }

    @Test
    fun pendingBarcodeLineOnlyJoinsTheTicket() = holderTest { scope ->
        val sale = holder(scope)
        sale.resolveScan("999")

        sale.addPendingCatalogLine("999", 1_500L)
        settle()

        assertNull(sale.state.value.pendingCatalogBarcode)
        val line = sale.state.value.cart.single()
        assertNull(line.productId)
        assertEquals("999", line.sourceBarcode)
        assertEquals(1_500L, line.unitPriceCentavos)
        assertTrue(remote.offerEdits.isEmpty())
        assertTrue(ops.catalog.isEmpty())
    }

    @Test
    fun scanDuringCheckoutReturnsToCart() = holderTest { scope ->
        val sale = holder(scope)
        sale.add(testProduct("1"))
        sale.requestCheckout()
        sale.setTendered("100")

        sale.acceptScan("7502")

        val state = sale.state.value
        assertFalse(state.checkout)
        assertEquals("", state.tendered)
        assertEquals(PortraitPanel.CART, state.portraitPanel)
    }

    @Test
    fun snapshotRestoresCartCheckoutAndTendered() = holderTest { scope ->
        val original = holder(scope)
        original.add(testProduct("1"))
        original.requestCheckout()
        original.setPaymentMethod(PaymentMethod.EXTERNAL_CARD_MP)
        original.setTendered("30")

        val restored = holder(scope, original.snapshot()).state.value

        assertEquals(original.state.value.cart, restored.cart)
        assertTrue(restored.checkout)
        assertEquals(PaymentMethod.EXTERNAL_CARD_MP, restored.paymentMethod)
        assertEquals("30", restored.tendered)
    }

    @Test
    fun trainingCatalogSyncNeverCallsTheServer() = holderTest { scope ->
        val sale = holder(scope)

        sale.syncCatalogNow()
        settle()

        assertEquals(0, remote.syncs)
        assertFalse(sale.state.value.syncBusy)
        assertTrue(withTimeout(1_000) { sale.messages.first() }.startsWith("Capacitación"))
    }
}

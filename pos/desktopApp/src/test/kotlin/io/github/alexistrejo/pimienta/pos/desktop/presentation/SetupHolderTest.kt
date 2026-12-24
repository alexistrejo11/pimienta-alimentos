package io.github.alexistrejo.pimienta.pos.desktop.presentation

import io.github.alexistrejo.pimienta.pos.desktop.sync.DeviceRenameResult
import io.github.alexistrejo.pimienta.pos.domain.DeviceInfo
import io.github.alexistrejo.pimienta.pos.domain.Product
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// Configuración settings, thresholds and device rename of SetupHolder against in-memory ports.
class SetupHolderTest {

    private class FakeSetupOperations : SetupOperations {
        var kitchen = false
        var uppercase = false
        var sku = true
        override fun kitchenTicketPrintFilterEnabled() = kitchen
        override fun setKitchenTicketPrintFilterEnabled(enabled: Boolean) { kitchen = enabled }
        override fun salesCardNamesUppercase() = uppercase
        override fun setSalesCardNamesUppercase(enabled: Boolean) { uppercase = enabled }
        override fun salesCardShowSku() = sku
        override fun setSalesCardShowSku(enabled: Boolean) { sku = enabled }
        override suspend fun highSaleWarningCentavos(): Long? = 100_000L
        override suspend fun highChangeWarningCentavos(): Long? = null
        override suspend fun device() = DeviceInfo("device-1", "Caja 1", "T3", 1L)
    }

    // Records renames and reports a pending server PATCH, like an offline register.
    private class RenameRemote(var pending: String? = null) : RemoteOperations {
        val renamed = mutableListOf<String>()
        override suspend fun syncNow() = ""
        override suspend fun createProduct(
            name: String,
            salePriceCentavos: Long,
            saleCategory: String,
            barcode: String?,
            createdByOperatorId: Long?,
            controlledStock: Boolean,
        ): Result<Product> = Result.failure(UnsupportedOperationException())
        override suspend fun updateProduct(
            product: Product,
            name: String,
            salePriceCentavos: Long,
            controlledStock: Boolean,
            barcode: String?,
            saleCategory: String,
        ): Result<Product> = Result.failure(UnsupportedOperationException())
        override fun pendingDeviceName() = pending
        override suspend fun renameDevice(name: String): DeviceRenameResult {
            renamed += name
            pending = name
            return DeviceRenameResult.Pending
        }
    }

    private val ops = FakeSetupOperations()

    @Test
    fun togglesUpdateStateAndPersist() {
        val setup = SetupHolder(ops, RenameRemote(), Dispatchers.Unconfined)

        setup.setKitchenTicketFilter(true)
        setup.setUppercaseNames(true)
        setup.setShowSku(false)

        val state = setup.state.value
        assertTrue(state.kitchenTicketFilter && ops.kitchen)
        assertTrue(state.uppercaseNames && ops.uppercase)
        assertFalse(state.showSku || ops.sku)
    }

    @Test
    fun thresholdsLoadFromCachedPolicy() = runBlocking {
        val setup = SetupHolder(ops, RenameRemote(), Dispatchers.Unconfined)
        assertFalse(setup.state.value.policyLoaded)

        setup.loadThresholds()

        val state = setup.state.value
        assertTrue(state.policyLoaded)
        assertEquals(100_000L, state.highSaleThreshold)
        assertEquals(null, state.highChangeThreshold)
    }

    @Test
    fun pendingRenameWinsOverStoredName() = runBlocking {
        val remote = RenameRemote(pending = "Caja cafetería")
        val setup = SetupHolder(ops, remote, Dispatchers.Unconfined)

        val snapshot = setup.loadDeviceName()

        assertEquals("Caja cafetería", snapshot.name)
        assertEquals("T3", snapshot.visibleCode)
        assertTrue(snapshot.pending)
    }

    @Test
    fun renameGoesThroughRemote() = runBlocking {
        val remote = RenameRemote()
        val setup = SetupHolder(ops, remote, Dispatchers.Unconfined)
        assertFalse(setup.loadDeviceName().pending)

        assertEquals(DeviceRenameResult.Pending, setup.renameDevice("Caja 2"))
        assertEquals(listOf("Caja 2"), remote.renamed)
    }
}

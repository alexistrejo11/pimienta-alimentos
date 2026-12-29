package io.github.alexistrejo.pimienta.pos.desktop.presentation

import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.domain.DashboardSummary
import io.github.alexistrejo.pimienta.pos.domain.LocalUser
import io.github.alexistrejo.pimienta.pos.domain.Product
import io.github.alexistrejo.pimienta.pos.domain.Sale
import io.github.alexistrejo.pimienta.pos.domain.WithdrawalDetail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ManagerOfferEditTest {

    // Records training offer edits; every other manager operation is unused here.
    private class FakeManagerOperations(private val runtime: RuntimeMode) : ManagerOperations {
        val trainingEdits = mutableListOf<Triple<String, Long, String>>()
        override suspend fun authenticate(userId: String, pin: String) = false
        override fun mode() = runtime
        override fun managerMoneyHidden() = false
        override fun setManagerMoneyHidden(hidden: Boolean) = Unit
        override suspend fun dailySummary(now: Long): DashboardSummary = throw UnsupportedOperationException()
        override suspend fun salesForShift(shiftId: String) = emptyList<Sale>()
        override suspend fun requestReprint(documentId: String, documentType: String) = Unit
        override suspend fun cancelCashSale(sale: Sale, authorizer: LocalUser, reason: String) = false
        override suspend fun withdrawalDetails(shiftId: String) = emptyList<WithdrawalDetail>()
        override fun observeProducts(): Flow<List<Product>> = emptyFlow()
        override suspend fun updateTrainingProduct(
            product: Product,
            salePriceCentavos: Long,
            controlledStock: Boolean,
            saleCategory: String,
        ): Result<Product> {
            trainingEdits += Triple(product.id, salePriceCentavos, saleCategory)
            return Result.success(product)
        }
    }

    private val product = testProduct("7", price = "25.00")

    @Test
    fun productionEditSendsOneOfferChangeAndSkipsUnchanged() = holderTest { scope ->
        val remote = FakeRemoteOperations()
        val ops = FakeManagerOperations(RuntimeMode.PRODUCTION)
        val holder = ManagerHolder(testManager, ops, remote, RecordingScheduler(), scope, Dispatchers.Unconfined)

        assertNull(holder.updateProduct(product, "Bebidas", 2_500L, false))
        assertNull(holder.updateProduct(product, "Snacks", 2_700L, false))

        assertEquals(listOf(Triple("7", 2_700L, "Snacks")), remote.offerEdits)
        assertTrue(ops.trainingEdits.isEmpty())
    }

    @Test
    fun failedOfferEditReportsOnceWithoutRetrying() = holderTest { scope ->
        val remote = FakeRemoteOperations().apply { offerFailure = IllegalStateException("Dispositivo no conectado.") }
        val holder = ManagerHolder(testManager, FakeManagerOperations(RuntimeMode.PRODUCTION), remote, RecordingScheduler(), scope, Dispatchers.Unconfined)

        assertEquals("Dispositivo no conectado.", holder.updateProduct(product, "Bebidas", 3_000L, false))
        assertEquals(1, remote.offerEdits.size)
    }

    @Test
    fun trainingEditStaysLocal() = holderTest { scope ->
        val remote = FakeRemoteOperations()
        val ops = FakeManagerOperations(RuntimeMode.SANDBOX)
        val holder = ManagerHolder(testManager, ops, remote, RecordingScheduler(), scope, Dispatchers.Unconfined)

        assertNull(holder.updateProduct(product, "Bebidas", 3_000L, true))

        assertEquals(listOf(Triple("7", 3_000L, "Bebidas")), ops.trainingEdits)
        assertTrue(remote.offerEdits.isEmpty())
    }
}

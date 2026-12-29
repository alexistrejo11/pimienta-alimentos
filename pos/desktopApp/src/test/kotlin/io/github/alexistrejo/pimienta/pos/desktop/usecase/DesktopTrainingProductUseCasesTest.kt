package io.github.alexistrejo.pimienta.pos.desktop.usecase

import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DesktopTrainingProductUseCasesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun fixture(mode: RuntimeMode = RuntimeMode.SANDBOX) = DesktopUseCaseFixture(tempFolder.newFolder().toPath(), mode)

    @Test
    fun updateChangesOnlyTheOfferAndKeepsIdentity() = runBlocking {
        fixture().use {
            it.seed()
            val update = DesktopUpdateTrainingProduct(it.runner, it.mode)
            val agua = it.agua.toDomain()

            val updated = update(agua, 4_000L, controlledStock = false, saleCategory = " Bebidas frías ").getOrThrow()

            assertEquals("40.00", updated.price)
            assertEquals("Bebidas frías", updated.saleCategory)
            assertEquals("NOT_CONTROLLED", updated.stockPolicy)
            assertEquals(agua.name, updated.name)
            assertEquals(agua.sku, updated.sku)
            assertEquals(agua.barcode, updated.barcode)
            assertEquals(agua.available, updated.available)
            assertTrue(it.db.catalogDao().activeCategoriesForSite("site-1").any { c -> c.name == "Bebidas frías" })
        }
    }

    @Test
    fun updateKeepsCategoryWhenBlankAndNeverInserts() = runBlocking {
        fixture().use {
            it.seed()
            val update = DesktopUpdateTrainingProduct(it.runner, it.mode)
            val sandwich = it.sandwich.toDomain()

            val updated = update(sandwich, 4_000L, controlledStock = false, saleCategory = " ").getOrThrow()
            val missing = update(sandwich.copy(id = "missing"), 4_000L, controlledStock = false, saleCategory = "Comida")

            assertEquals("Comida", updated.saleCategory)
            assertTrue(missing.isFailure)
        }
    }

    @Test
    fun updateIsBlockedInProduction() = runBlocking {
        fixture(RuntimeMode.PRODUCTION).use {
            it.seed()
            val blocked = DesktopUpdateTrainingProduct(it.runner, it.mode)(it.agua.toDomain(), 1_000L, false, "Bebidas")
            assertEquals("Solo capacitación edita productos en local.", blocked.exceptionOrNull()?.message)
        }
    }
}

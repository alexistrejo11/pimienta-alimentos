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
    fun createSavesProductAndCategoryInTraining() = runBlocking {
        fixture().use {
            it.seed()
            val create = DesktopCreateTrainingProduct(it.runner, it.mode, newId = { "abcdef12-0000-0000-0000-000000000000" })

            val product = create(" Jugo ", 2_250L, " Bebidas frías ", " 750111 ", controlledStock = true).getOrThrow()

            assertEquals("TRN-abcdef12", product.sku)
            assertEquals("Jugo", product.name)
            assertEquals("750111", product.barcode)
            assertEquals("22.50", product.price)
            assertEquals("CONTROLLED", product.stockPolicy)
            assertEquals("abcdef12-0000-0000-0000-000000000000", it.db.catalogDao().findProductByCode("750111")?.id)
            assertTrue(it.db.catalogDao().activeCategoriesForSite("site-1").any { c -> c.name == "Bebidas frías" })
        }
    }

    @Test
    fun createRejectsDuplicateBarcodeAndProductionMode() = runBlocking {
        fixture().use {
            it.seed()
            val duplicate = DesktopCreateTrainingProduct(it.runner, it.mode)("Otra agua", 1_000L, "Bebidas", it.agua.barcode, false)
            assertEquals("Ya existe un producto con ese código de barras.", duplicate.exceptionOrNull()?.message)
        }
        fixture(RuntimeMode.PRODUCTION).use {
            it.seed()
            val blocked = DesktopCreateTrainingProduct(it.runner, it.mode)("Jugo", 1_000L, "Bebidas", null, false)
            assertEquals("Solo capacitación guarda productos en local.", blocked.exceptionOrNull()?.message)
        }
    }

    @Test
    fun updateKeepsCategoryWhenBlankAndRejectsTakenBarcode() = runBlocking {
        fixture().use {
            it.seed()
            val update = DesktopUpdateTrainingProduct(it.runner, it.mode)
            val sandwich = it.sandwich.toDomain()

            val updated = update(sandwich, "Sándwich grande", 4_000L, controlledStock = false, barcode = "", saleCategory = " ").getOrThrow()
            val taken = update(sandwich, "Sándwich", 4_000L, controlledStock = false, barcode = it.agua.barcode, saleCategory = "Comida")

            assertEquals("Sándwich grande", updated.name)
            assertEquals("40.00", updated.price)
            assertEquals("Comida", updated.saleCategory)
            assertEquals("Ya existe un producto con ese código de barras.", taken.exceptionOrNull()?.message)
        }
    }
}

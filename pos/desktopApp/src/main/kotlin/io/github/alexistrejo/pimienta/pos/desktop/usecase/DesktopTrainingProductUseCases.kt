package io.github.alexistrejo.pimienta.pos.desktop.usecase

import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopTransactionRunner
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.CatalogCategoryEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.ProductEntity
import io.github.alexistrejo.pimienta.pos.domain.Product
import java.math.BigDecimal

// Updates only the offer (price, category, stock policy) inside the training scratch database.
class DesktopUpdateTrainingProduct(
    private val runner: DesktopTransactionRunner,
    private val mode: RuntimeMode,
) {
    suspend operator fun invoke(
        product: Product,
        salePriceCentavos: Long,
        controlledStock: Boolean,
        saleCategory: String,
    ): Result<Product> {
        if (mode != RuntimeMode.SANDBOX) {
            return Result.failure(IllegalStateException("Solo capacitación edita productos en local."))
        }
        val catalog = runner.database.catalogDao()
        val stored = catalog.findProductWithStockById(product.id)
            ?: return Result.failure(IllegalStateException("No se encontró ${product.name} en el catálogo local."))
        val nextCategory = saleCategory.trim().ifBlank { stored.saleCategory }
        val updated = stored.copy(
            saleCategory = nextCategory,
            price = BigDecimal.valueOf(salePriceCentavos, 2).toPlainString(),
            stockPolicy = if (controlledStock) "CONTROLLED" else "NOT_CONTROLLED",
        )
        runner.saveTrainingProduct(updated)
        return Result.success(updated.toDomain())
    }
}

// Writes the product and makes sure its sale category exists for the current site.
private suspend fun DesktopTransactionRunner.saveTrainingProduct(product: ProductEntity) {
    write {
        catalogDao().upsertProducts(listOf(product))
        val siteId = catalogDao().currentSite()?.id
        if (siteId != null && product.saleCategory.isNotBlank()) {
            catalogDao().upsertCategories(listOf(CatalogCategoryEntity(siteId, product.saleCategory)))
        }
    }
}

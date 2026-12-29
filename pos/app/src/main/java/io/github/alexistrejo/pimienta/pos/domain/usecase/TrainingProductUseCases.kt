package io.github.alexistrejo.pimienta.pos.domain.usecase

import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.data.local.entity.CatalogCategoryEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.ProductEntity
import io.github.alexistrejo.pimienta.pos.data.local.toDomain
import io.github.alexistrejo.pimienta.pos.domain.Product
import java.math.BigDecimal

// Updates only the offer (price, category, stock policy) inside the training scratch database.
internal class UpdateTrainingProduct(private val store: PosLocalStore) {
    operator fun invoke(
        product: Product,
        salePriceCentavos: Long,
        controlledStock: Boolean,
        saleCategory: String,
    ): Result<Product> {
        if (store.mode != RuntimeMode.SANDBOX) {
            return Result.failure(IllegalStateException("Solo capacitación edita productos en local."))
        }
        val database = store.database
        val stored = database.productDao().findById(product.id)
            ?: return Result.failure(IllegalStateException("No se encontró ${product.name} en el catálogo local."))
        val nextCategory = saleCategory.trim().ifBlank { stored.saleCategory }
        val updated = stored.copy(
            saleCategory = nextCategory,
            price = BigDecimal.valueOf(salePriceCentavos, 2).toPlainString(),
            stockPolicy = if (controlledStock) "CONTROLLED" else "NOT_CONTROLLED",
        )
        store.saveTrainingProduct(updated)
        return Result.success(updated.toDomain())
    }
}

// Writes the product and makes sure its sale category exists for the current site.
private fun PosLocalStore.saveTrainingProduct(product: ProductEntity) {
    val database = database
    database.runInTransaction {
        database.productDao().insertAll(listOf(product))
        val siteId = database.siteDao().current()?.id
        if (siteId != null && product.saleCategory.isNotBlank()) {
            database.syncProjectionDao().insertCategories(listOf(CatalogCategoryEntity(siteId, product.saleCategory)))
        }
    }
}

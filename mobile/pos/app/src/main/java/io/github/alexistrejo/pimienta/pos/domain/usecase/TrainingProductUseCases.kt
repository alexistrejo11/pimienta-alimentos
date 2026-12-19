package io.github.alexistrejo.pimienta.pos.domain.usecase

import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.data.local.entity.CatalogCategoryEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.ProductEntity
import io.github.alexistrejo.pimienta.pos.data.local.toDomain
import io.github.alexistrejo.pimienta.pos.data.sync.catalogBarcode
import io.github.alexistrejo.pimienta.pos.data.sync.trainingProductEntity
import io.github.alexistrejo.pimienta.pos.domain.Product
import java.math.BigDecimal
import java.util.UUID

private const val DUPLICATE_BARCODE_MESSAGE = "Ya existe un producto con ese código de barras."

// Saves a product only in the training scratch DB so cashiers can practice the create flow.
internal class CreateTrainingProduct(private val store: PosLocalStore) {
    operator fun invoke(
        name: String,
        salePriceCentavos: Long,
        saleCategory: String,
        barcode: String?,
        controlledStock: Boolean,
    ): Result<Product> {
        if (store.mode != RuntimeMode.SANDBOX) {
            return Result.failure(IllegalStateException("Solo capacitación guarda productos en local."))
        }
        val database = store.database
        val trimmedBarcode = barcode?.trim()?.takeIf { it.isNotEmpty() }
        if (trimmedBarcode != null && database.productDao().findByCode(trimmedBarcode) != null) {
            return Result.failure(IllegalStateException(DUPLICATE_BARCODE_MESSAGE))
        }
        val product = trainingProductEntity(
            name = name.trim(),
            saleCategory = saleCategory.trim(),
            salePriceCentavos = salePriceCentavos,
            barcode = trimmedBarcode,
            controlledStock = controlledStock,
            id = UUID.randomUUID().toString(),
        )
        store.saveTrainingProduct(product)
        return Result.success(product.toDomain())
    }
}

// Updates name, barcode, price, category, and stock policy only inside the training scratch database.
internal class UpdateTrainingProduct(private val store: PosLocalStore) {
    operator fun invoke(
        product: Product,
        name: String,
        salePriceCentavos: Long,
        controlledStock: Boolean,
        barcode: String?,
        saleCategory: String,
    ): Result<Product> {
        if (store.mode != RuntimeMode.SANDBOX) {
            return Result.failure(IllegalStateException("Solo capacitación edita productos en local."))
        }
        val database = store.database
        val stored = database.productDao().findById(product.id)
            ?: return Result.failure(IllegalStateException("No se encontró ${product.name} en el catálogo local."))
        val nextBarcode = catalogBarcode(barcode, stored.sku)
        if (nextBarcode != null) {
            val taken = database.productDao().findByCode(nextBarcode)
            if (taken != null && taken.id != stored.id) {
                return Result.failure(IllegalStateException(DUPLICATE_BARCODE_MESSAGE))
            }
        }
        val nextCategory = saleCategory.trim().ifBlank { stored.saleCategory }
        val updated = stored.copy(
            name = name.trim(),
            barcode = nextBarcode,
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

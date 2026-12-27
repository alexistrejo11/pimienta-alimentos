package io.github.alexistrejo.pimienta.pos.desktop.usecase

import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.data.sync.ProductDto
import io.github.alexistrejo.pimienta.pos.data.sync.catalogBarcode
import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopTransactionRunner
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.CatalogCategoryEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.ProductEntity
import io.github.alexistrejo.pimienta.pos.desktop.sync.toProductEntity
import io.github.alexistrejo.pimienta.pos.domain.Product
import java.math.BigDecimal
import java.util.UUID

private const val DUPLICATE_BARCODE_MESSAGE = "Ya existe un producto con ese código de barras."

// Saves a product only in the training scratch DB so cashiers can practice the create flow (Mobile CreateTrainingProduct).
class DesktopCreateTrainingProduct(
    private val runner: DesktopTransactionRunner,
    private val mode: RuntimeMode,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    suspend operator fun invoke(
        name: String,
        salePriceCentavos: Long,
        saleCategory: String,
        barcode: String?,
        controlledStock: Boolean,
    ): Result<Product> {
        if (mode != RuntimeMode.SANDBOX) {
            return Result.failure(IllegalStateException("Solo capacitación guarda productos en local."))
        }
        val trimmedBarcode = barcode?.trim()?.takeIf { it.isNotEmpty() }
        if (trimmedBarcode != null && runner.database.catalogDao().findProductByCode(trimmedBarcode) != null) {
            return Result.failure(IllegalStateException(DUPLICATE_BARCODE_MESSAGE))
        }
        val product = trainingProductEntity(
            name = name.trim(),
            saleCategory = saleCategory.trim(),
            salePriceCentavos = salePriceCentavos,
            barcode = trimmedBarcode,
            controlledStock = controlledStock,
            id = newId(),
        )
        runner.saveTrainingProduct(product)
        return Result.success(product.toDomain())
    }
}

// Updates name, barcode, price, category, and stock policy only inside the training scratch database (Mobile UpdateTrainingProduct).
class DesktopUpdateTrainingProduct(
    private val runner: DesktopTransactionRunner,
    private val mode: RuntimeMode,
) {
    suspend operator fun invoke(
        product: Product,
        name: String,
        salePriceCentavos: Long,
        controlledStock: Boolean,
        barcode: String?,
        saleCategory: String,
    ): Result<Product> {
        if (mode != RuntimeMode.SANDBOX) {
            return Result.failure(IllegalStateException("Solo capacitación edita productos en local."))
        }
        val catalog = runner.database.catalogDao()
        val stored = catalog.findProductWithStockById(product.id)
            ?: return Result.failure(IllegalStateException("No se encontró ${product.name} en el catálogo local."))
        val nextBarcode = catalogBarcode(barcode, stored.sku)
        if (nextBarcode != null) {
            val taken = catalog.findProductByCode(nextBarcode)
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
        runner.saveTrainingProduct(updated)
        return Result.success(updated.toDomain())
    }
}

// Builds a training-only catalog row, same values as Mobile CatalogMappings.trainingProductEntity.
internal fun trainingProductEntity(
    name: String,
    saleCategory: String,
    salePriceCentavos: Long,
    barcode: String?,
    controlledStock: Boolean,
    id: String,
): ProductEntity = ProductDto(
    id = id,
    sku = "TRN-${id.take(8)}",
    barcode = barcode,
    name = name,
    saleCategory = saleCategory,
    unit = "PIECE",
    priceCentavos = salePriceCentavos,
    costCentavos = 0,
    available = true,
    stockQuantity = 0,
    stockMinQuantity = 0,
    stockPolicy = if (controlledStock) "CONTROLLED" else "NOT_CONTROLLED",
).toProductEntity()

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

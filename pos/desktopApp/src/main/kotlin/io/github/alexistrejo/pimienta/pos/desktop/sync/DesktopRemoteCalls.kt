package io.github.alexistrejo.pimienta.pos.desktop.sync

import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.data.sync.AuthenticatedCallOutcome
import io.github.alexistrejo.pimienta.pos.data.sync.CreatePosProductRequest
import io.github.alexistrejo.pimienta.pos.data.sync.DeviceApi
import io.github.alexistrejo.pimienta.pos.data.sync.DeviceConfigStore
import io.github.alexistrejo.pimienta.pos.data.sync.DeviceMeResponse
import io.github.alexistrejo.pimienta.pos.data.sync.DeviceSession
import io.github.alexistrejo.pimienta.pos.data.sync.DeviceSessionPolicy
import io.github.alexistrejo.pimienta.pos.data.sync.ProductDto
import io.github.alexistrejo.pimienta.pos.data.sync.RenameDeviceRequest
import io.github.alexistrejo.pimienta.pos.data.sync.RenamePosProductRequest
import io.github.alexistrejo.pimienta.pos.data.sync.UpdatePosProductOfferRequest
import io.github.alexistrejo.pimienta.pos.data.sync.applyPlannedProductEdit
import io.github.alexistrejo.pimienta.pos.data.sync.catalogBarcode
import io.github.alexistrejo.pimienta.pos.data.sync.planProductEdit
import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopDatabaseProvider
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.CatalogCategoryEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.ProductEntity
import io.github.alexistrejo.pimienta.pos.desktop.usecase.toDomain
import io.github.alexistrejo.pimienta.pos.domain.Money
import io.github.alexistrejo.pimienta.pos.domain.Product
import kotlinx.coroutines.CancellationException

/**
 * Production-only server calls behind the screens, ported from Mobile ProvisioningRepository:
 * create and edit a catalog product, and rename this device. Same requests, messages and Room writes.
 */
internal class DesktopRemoteCalls(
    private val provider: DesktopDatabaseProvider,
    private val session: DeviceSession,
    private val catalogSync: DesktopCatalogSync,
    private val deviceConfig: DeviceConfigStore,
) {
    private val runner get() = provider.transactionRunner(RuntimeMode.PRODUCTION)

    // Creates a POS-sellable product on the server and upserts it locally; never invents a local id.
    suspend fun createProduct(
        name: String,
        salePriceCentavos: Long,
        saleCategory: String,
        barcode: String?,
        createdByOperatorId: Long?,
        controlledStock: Boolean,
    ): Result<Product> {
        val request = CreatePosProductRequest(
            name = name.trim(),
            salePriceCentavos = salePriceCentavos,
            saleCategory = saleCategory.trim(),
            barcode = barcode?.trim()?.takeIf { it.isNotEmpty() },
            createdByOperatorId = createdByOperatorId,
            stockPolicy = if (controlledStock) "CONTROLLED" else "NOT_CONTROLLED",
        )
        return callDevice { api -> persistCreatedProduct(api.createProduct(request)).toDomain() }
    }

    // Updates name and/or the site offer, skipping the side that did not change and saving after each response.
    suspend fun updateProduct(
        product: Product,
        name: String,
        salePriceCentavos: Long,
        controlledStock: Boolean,
        barcode: String?,
        saleCategory: String,
    ): Result<Product> {
        val plan = planProductEdit(
            originalName = product.name,
            originalPriceCentavos = Money.fromCatalog(product.price),
            originalControlled = product.stockPolicy == "CONTROLLED",
            originalBarcode = product.barcode,
            sku = product.sku,
            name = name,
            priceCentavos = salePriceCentavos,
            controlled = controlledStock,
            barcode = barcode,
            originalCategory = product.saleCategory,
            category = saleCategory,
        )
        if (!plan.rename && !plan.offer) return Result.success(product)
        val saved = mutableListOf<ProductDto>()
        return try {
            applyPlannedProductEdit(
                plan = plan,
                rename = {
                    callDevice { api ->
                        api.renameProduct(product.id, RenamePosProductRequest(name.trim(), catalogBarcode(barcode, product.sku)))
                    }.getOrThrow()
                },
                offer = {
                    callDevice { api ->
                        api.updateProductOffer(
                            product.id,
                            UpdatePosProductOfferRequest(
                                salePriceCentavos,
                                if (controlledStock) "CONTROLLED" else "NOT_CONTROLLED",
                                saleCategory.trim(),
                            ),
                        )
                    }.getOrThrow()
                },
                // applyPlannedProductEdit persists synchronously; the suspend Room write happens right after each call.
                persist = { dto -> saved += dto },
            )
            var latest = product
            saved.forEach { latest = persistCreatedProduct(it).toDomain() }
            Result.success(latest)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            saved.forEach { persistCreatedProduct(it) }
            Result.failure(error)
        }
    }

    fun pendingDeviceName(): String? = catalogSync.pendingDeviceName()

    // Saves the name locally right away, keeps it pending, and tries the PATCH; a failure waits for the next sync.
    suspend fun renameDevice(rawName: String): DeviceRenameResult {
        val name = normalizeDeviceName(rawName) ?: return DeviceRenameResult.Invalid
        val dao = runner.database.userAndDeviceDao()
        val device = dao.currentDevice() ?: return DeviceRenameResult.Invalid
        if (name == device.name && pendingDeviceName() == null) return DeviceRenameResult.Synced
        dao.upsertDevice(device.copy(name = name))
        deviceConfig.savePendingDeviceName(name)
        return pushPendingRename { api -> api.renameDevice(RenameDeviceRequest(name)) }
    }

    private suspend fun pushPendingRename(call: suspend (DeviceApi) -> DeviceMeResponse): DeviceRenameResult {
        val pending = pendingDeviceName() ?: return DeviceRenameResult.Synced
        return callDevice { api -> call(api) }.fold(
            onSuccess = { me ->
                catalogSync.confirmDeviceName(me.deviceName.ifBlank { pending })
                DeviceRenameResult.Synced
            },
            onFailure = { DeviceRenameResult.Pending },
        )
    }

    // One device call, refreshing the access token once on 401; a refresh failure here never resets the session.
    private suspend fun <T> callDevice(block: suspend (DeviceApi) -> T): Result<T> {
        val state = runner.database.syncAndPrintDao().currentSyncState()
        val baseUrl = state?.baseUrl?.trim()?.takeIf { it.isNotEmpty() }
            ?: return Result.failure(IllegalStateException("Dispositivo no conectado."))
        return when (val outcome = session.withAuth(baseUrl) { api -> block(api) }) {
            is AuthenticatedCallOutcome.Success -> Result.success(outcome.value)
            AuthenticatedCallOutcome.MissingAccess ->
                Result.failure(IllegalStateException("Sesión del dispositivo inválida. Vuelve a conectar la caja."))
            AuthenticatedCallOutcome.MissingRefresh ->
                Result.failure(IllegalStateException(DeviceSessionPolicy.missingRefreshTokenMessage()))
            is AuthenticatedCallOutcome.CallFailed -> Result.failure(outcome.error)
            is AuthenticatedCallOutcome.RefreshFailed -> Result.failure(outcome.error)
        }
    }

    private suspend fun persistCreatedProduct(dto: ProductDto): ProductEntity {
        val product = dto.toProductEntity()
        runner.write {
            catalogDao().upsertProducts(listOf(product))
            val siteId = catalogDao().currentSite()?.id
            if (siteId != null && product.saleCategory.isNotBlank()) {
                catalogDao().upsertCategories(listOf(CatalogCategoryEntity(siteId, product.saleCategory)))
            }
        }
        return product
    }
}

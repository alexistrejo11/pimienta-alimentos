package io.github.alexistrejo.pimienta.pos.desktop.sync

import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.data.sync.AuthenticatedCallOutcome
import io.github.alexistrejo.pimienta.pos.data.sync.DeviceApi
import io.github.alexistrejo.pimienta.pos.data.sync.DeviceConfigStore
import io.github.alexistrejo.pimienta.pos.data.sync.DeviceMeResponse
import io.github.alexistrejo.pimienta.pos.data.sync.DeviceSession
import io.github.alexistrejo.pimienta.pos.data.sync.DeviceSessionPolicy
import io.github.alexistrejo.pimienta.pos.data.sync.ProductDto
import io.github.alexistrejo.pimienta.pos.data.sync.RenameDeviceRequest
import io.github.alexistrejo.pimienta.pos.data.sync.UpdatePosProductOfferRequest
import io.github.alexistrejo.pimienta.pos.data.sync.offerChanged
import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopDatabaseProvider
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.CatalogCategoryEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.ProductEntity
import io.github.alexistrejo.pimienta.pos.desktop.usecase.toDomain
import io.github.alexistrejo.pimienta.pos.domain.Money
import io.github.alexistrejo.pimienta.pos.domain.Product

/**
 * Production-only server calls behind the screens, ported from Mobile ProvisioningRepository:
 * edit an existing catalog offer, and rename this device. Same requests, messages and Room writes.
 */
internal class DesktopRemoteCalls(
    private val provider: DesktopDatabaseProvider,
    private val session: DeviceSession,
    private val catalogSync: DesktopCatalogSync,
    private val deviceConfig: DeviceConfigStore,
) {
    private val runner get() = provider.transactionRunner(RuntimeMode.PRODUCTION)

    // Edits the existing offer of this sede and saves the server response. A missing offer is never recreated.
    suspend fun updateProduct(
        product: Product,
        salePriceCentavos: Long,
        controlledStock: Boolean,
        saleCategory: String,
    ): Result<Product> {
        val changed = offerChanged(
            originalPriceCentavos = Money.fromCatalog(product.price),
            originalControlled = product.stockPolicy == "CONTROLLED",
            originalCategory = product.saleCategory,
            priceCentavos = salePriceCentavos,
            controlled = controlledStock,
            category = saleCategory,
        )
        if (!changed) return Result.success(product)
        val request = UpdatePosProductOfferRequest(
            salePriceCentavos,
            if (controlledStock) "CONTROLLED" else "NOT_CONTROLLED",
            saleCategory.trim(),
        )
        return callDevice { api -> persistUpdatedOffer(api.updateProductOffer(product.id, request)).toDomain() }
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

    // Stores the edited offer and its sale category for the current site.
    private suspend fun persistUpdatedOffer(dto: ProductDto): ProductEntity {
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

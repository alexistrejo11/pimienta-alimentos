package io.github.alexistrejo.pimienta.pos.desktop.sync

import io.github.alexistrejo.pimienta.pos.data.sync.OperatorDto
import io.github.alexistrejo.pimienta.pos.data.sync.ProductDto
import io.github.alexistrejo.pimienta.pos.data.sync.SiteDto
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.DeviceEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.LocalUserEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.ProductEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.SiteEntity
import io.github.alexistrejo.pimienta.pos.domain.LocalUser
import java.math.BigDecimal

// Maps Device API catalog DTOs onto Desktop Room rows, same values as Mobile CatalogMappings.kt.
internal fun ProductDto.toProductEntity() = ProductEntity(
    id = id,
    sku = sku,
    barcode = barcode,
    name = name,
    saleCategory = saleCategory,
    unit = unit,
    price = BigDecimal.valueOf(priceCentavos, 2).toPlainString(),
    cost = BigDecimal.valueOf(costCentavos, 2).toPlainString(),
    available = available,
    stock = stockQuantity.toString(),
    stockMin = stockMinQuantity.toString(),
    stockPolicy = stockPolicy,
    negativeStockLimit = null,
)

internal fun OperatorDto.toUser() = LocalUserEntity(id, displayName, LocalUser.normalizeRole(role), pinHash, active)

internal fun SiteDto.toSite() = SiteEntity(id, name, address, currency)

// Same id replaces the site row; a different id drops the previous site first (Mobile SiteSync.kt).
internal fun siteNeedsClear(currentId: String?, incomingId: String): Boolean =
    currentId != null && currentId != incomingId

// Device-name rules copied from Mobile DeviceNameSync.kt (internal to :app, so not shareable as-is).
internal const val DEVICE_NAME_MIN_LENGTH = 3
internal const val DEVICE_NAME_MAX_LENGTH = 40
internal const val DEVICE_NAME_UPDATED_MESSAGE = "Nombre actualizado"
internal const val DEVICE_NAME_PENDING_MESSAGE =
    "Guardado en esta caja; pendiente de sincronizar con el servidor."
internal const val DEVICE_NAME_INVALID_MESSAGE = "Escribe un nombre de entre 3 y 40 caracteres."

// Outcome of a local rename plus the attempt to PATCH the device.
internal sealed class DeviceRenameResult {
    data object Invalid : DeviceRenameResult()
    data object Synced : DeviceRenameResult()
    data object Pending : DeviceRenameResult()
}

// Trimmed name accepted by enroll and PATCH /devices/me. Null when the text cannot be saved.
internal fun normalizeDeviceName(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.length < DEVICE_NAME_MIN_LENGTH || trimmed.length > DEVICE_NAME_MAX_LENGTH) return null
    return trimmed
}

// Pending rename read back from storage: trimmed, and blank means nothing is pending.
internal fun normalizePendingDeviceName(raw: String?): String? = raw?.trim()?.takeIf { it.isNotEmpty() }

// Server name wins after a successful PATCH. A blank response keeps the local name.
internal fun deviceAfterConfirmedRename(device: DeviceEntity, canonical: String): DeviceEntity =
    device.copy(name = normalizeDeviceName(canonical) ?: device.name)

// Bootstrap writes the server snapshot, then a still-pending local rename is put back.
internal fun deviceAfterBootstrap(device: DeviceEntity, snapshotName: String, pending: String?): DeviceEntity =
    device.copy(name = pending?.let(::normalizeDeviceName) ?: snapshotName)

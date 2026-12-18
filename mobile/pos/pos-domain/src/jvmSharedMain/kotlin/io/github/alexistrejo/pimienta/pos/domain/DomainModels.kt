package io.github.alexistrejo.pimienta.pos.domain

// Domain projections independent of Room entities, shared between Android and future Desktop UI/use-cases.

data class LocalUser(
    val id: String,
    val displayName: String,
    val role: String,
    val pinHash: String,
    val active: Boolean,
) {
    val isAdmin: Boolean get() = normalizeRole(role) == ROLE_ADMIN
    val isManager: Boolean get() = normalizeRole(role) == ROLE_MANAGER
    val isCashier: Boolean get() = normalizeRole(role) == ROLE_CASHIER
    val isManagerOrAdmin: Boolean get() = isManager || isAdmin
    val spanishRoleLabel: String get() = spanishRoleLabel(role)

    fun displayTitle(isTraining: Boolean = false): String =
        if (isTraining || pinHash == SANDBOX_PIN_HASH) "$displayName (PIN: 1234)" else displayName

    companion object {
        const val ROLE_ADMIN = "ADMIN"
        const val ROLE_MANAGER = "MANAGER"
        const val ROLE_CASHIER = "CASHIER"
        private const val SANDBOX_PIN_HASH = "3383b6e47c9df8a2ff5f39fc976ddf7ae2591fa84434bb58594eef7a45981354"

        // Device API may send admin; older tablets stored SUPERADMIN. Both become ADMIN locally.
        fun normalizeRole(raw: String): String = when (raw.trim().uppercase()) {
            "ADMIN", "SUPERADMIN" -> ROLE_ADMIN
            "MANAGER" -> ROLE_MANAGER
            "CASHIER" -> ROLE_CASHIER
            else -> raw.trim()
        }

        fun spanishRoleLabel(raw: String): String = when (normalizeRole(raw)) {
            ROLE_ADMIN -> "Administrador"
            ROLE_MANAGER -> "Gerente"
            ROLE_CASHIER -> "Cajero"
            else -> raw
        }
    }
}

data class Product(
    val id: String,
    val sku: String,
    val barcode: String?,
    val name: String,
    val saleCategory: String,
    val unit: String,
    val price: String,
    val cost: String,
    val available: Boolean,
    val stock: String,
    val stockMin: String,
    val stockPolicy: String,
    val negativeStockLimit: Int?,
    val centralStock: String = stock,
) {
    // Checks if the product has a distinct supplier barcode (not blank and not equal to the SKU).
    fun hasDistinctBarcode(): Boolean {
        val trimmed = barcode?.trim() ?: return false
        return trimmed.isNotEmpty() && !trimmed.equals(sku.trim(), ignoreCase = true)
    }
}

data class Shift(
    val id: String,
    val deviceId: String,
    val siteId: String,
    val cashierId: String,
    val openingCashCentavos: Long,
    val openedAtEpochMillis: Long,
    val status: String,
    val nextFolioNumber: Long,
)

data class Sale(
    val id: String,
    val folio: String,
    val shiftId: String,
    val cashierId: String,
    val grossCentavos: Long,
    val discountCentavos: Long,
    val totalCentavos: Long,
    val paymentMethod: String,
    val tenderedCentavos: Long,
    val changeCentavos: Long,
    val confirmedAtEpochMillis: Long,
    val status: String = "CONFIRMED",
)

data class SaleLine(
    val id: String,
    val saleId: String,
    val productId: String?,
    val productName: String,
    val categoryName: String,
    val quantity: Int,
    val unitPriceCentavos: Long,
    val subtotalCentavos: Long,
    val stockPolicy: String,
    val lineType: String = "CATALOG",
    val sourceBarcode: String? = null,
    val authorizedByOperatorId: Long? = null,
    val authorizedAtEpochMillis: Long? = null,
    val unitCostCentavos: Long? = null,
)

data class CashCountAttempt(
    val id: String,
    val shiftId: String,
    val cashierId: String,
    val totalCentavos: Long,
    val denominations: String,
    val status: String,
    val note: String?,
    val createdAtEpochMillis: Long,
)

data class CashWithdrawal(
    val id: String,
    val folio: String,
    val shiftId: String,
    val cashierId: String,
    val amountCentavos: Long,
    val reason: String,
    val authorizedByUserId: String,
    val authorizedByRole: String,
    val createdAtEpochMillis: Long,
)

data class DeviceInfo(
    val id: String,
    val name: String,
    val visibleCode: String,
    val nextEventSequence: Long,
    val siteId: String? = null,
    val status: String = "SANDBOX",
    val minAppVersion: String? = null,
    val schemaVersionsJson: String? = null,
)

data class PrintJobSummary(
    val id: String,
    val saleId: String,
    val status: String,
    val duplicate: Boolean,
    val createdAtEpochMillis: Long,
    val documentType: String = "SALE",
    val templateVersion: Int = 1,
    val attemptCount: Int = 0,
    val lastAttemptAtEpochMillis: Long? = null,
    val lastError: String? = null,
)

data class PosPolicy(
    val siteId: String,
    val allowNegativeStock: Boolean,
    val allowOpenProducts: Boolean,
    val defaultNegativeStockLimit: Int?,
    val staleCatalogWarnHours: Int,
    val staleCatalogBlockHours: Int,
    val openAmountCategoriesJson: String,
    val stockless: Boolean = false,
    val highSaleWarningCentavos: Long? = null,
    val highChangeWarningCentavos: Long? = null,
)

data class SyncStatus(
    val baseUrl: String? = null,
    val changesCursor: String? = null,
    val bootstrapSnapshotId: String? = null,
    val lastSuccessfulAtEpochMillis: Long? = null,
    val lastError: String? = null,
    val status: String = "NOT_CONFIGURED",
)

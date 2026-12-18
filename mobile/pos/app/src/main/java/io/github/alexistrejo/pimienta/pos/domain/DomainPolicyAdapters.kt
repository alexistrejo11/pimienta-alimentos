package io.github.alexistrejo.pimienta.pos.domain

import io.github.alexistrejo.pimienta.pos.data.local.PosDatabaseProvider
import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.data.local.entity.CashWithdrawalEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.LocalUserEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.PosPolicyEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.ProductEntity

// Room-entity adapters for the shared domain policies in :pos-domain while UI still consumes *Entity.

fun HighSaleWarning.thresholdCentavos(policy: PosPolicyEntity?): Long? =
    thresholdCentavos(policy?.highSaleWarningCentavos)

fun UnusualChangeWarning.thresholdCentavos(policy: PosPolicyEntity?): Long? =
    thresholdCentavos(policy?.highChangeWarningCentavos)

fun SaleTicketPolicy.shouldQueueAutomaticSaleTicket(
    kitchenTicketFilterEnabled: Boolean,
    lines: List<CartLine>,
    productsById: Map<String, ProductEntity>,
): Boolean = shouldQueueAutomaticSaleTicket(
    kitchenTicketFilterEnabled = kitchenTicketFilterEnabled,
    lines = lines,
    hasDistinctBarcodeById = { id -> productsById[id]?.hasDistinctBarcode() == true },
)

fun TrainingModePolicy.isEnrolled(provider: PosDatabaseProvider): Boolean =
    provider.database(RuntimeMode.PRODUCTION).syncDao().state()?.baseUrl != null

// One withdrawal plus the people and queue states already stored on the tablet, for read-only display.
data class WithdrawalDetail(
    val withdrawal: CashWithdrawalEntity,
    val cashier: LocalUserEntity?,
    val authorizer: LocalUserEntity?,
    val printStatus: String?,
    val syncStatus: String?,
)

fun WithdrawalLabels.operator(userId: String, user: LocalUserEntity?): String =
    operator(userId, user?.displayName)

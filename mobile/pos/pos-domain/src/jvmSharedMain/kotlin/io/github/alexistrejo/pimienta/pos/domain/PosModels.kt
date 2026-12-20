package io.github.alexistrejo.pimienta.pos.domain

// Represents the payment choice exposed by local checkout.
enum class PaymentMethod { CASH, EXTERNAL_CARD_MP, CORTESIA }

// Provides the immutable totals shown by the local Corte Z summary.
data class ShiftTotals(
    val grossCentavos: Long,
    val discountsCentavos: Long,
    val netCentavos: Long,
    val courtesyCentavos: Long,
    val ticketCount: Int = 0,
    val cancelledCount: Int = 0,
)

// Contains the local operational metrics shown on the Manager dashboard.
data class DashboardSummary(
    val grossCentavos: Long,
    val discountsCentavos: Long,
    val netCentavos: Long,
    val ticketCount: Int,
    val averageTicketCentavos: Long,
    val cashCollectedCentavos: Long,
    val withdrawalsCentavos: Long,
    val withdrawalCount: Int,
    val cancelledCount: Int,
    val wasteCount: Int,
    val pendingEvents: Int,
    val topProducts: List<TopProductSummary>,
)

// Represents a compact top-product row without exposing database entities to UI.
data class TopProductSummary(val name: String, val quantity: Int, val amountCentavos: Long)

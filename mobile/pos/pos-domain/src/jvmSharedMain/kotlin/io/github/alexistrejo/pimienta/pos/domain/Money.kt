package io.github.alexistrejo.pimienta.pos.domain

import java.math.BigDecimal
import java.math.RoundingMode

// Converts and formats money as integer centavos so POS totals never use floating point.
object Money {
    // Catalog prices are decimal peso strings persisted from Device API centavos.
    fun fromCatalog(value: String): Long =
        fromInput(value) ?: error("Precio de catálogo inválido: $value")

    // Accepts keypad or typed pesos with at most two decimals. Commas are treated as the decimal mark.
    fun fromInput(value: String): Long? {
        val normalized = value.trim().replace(',', '.')
        if (normalized.isEmpty() || normalized == "." || normalized.contains('e', ignoreCase = true)) return null
        val fraction = normalized.substringAfter('.', missingDelimiterValue = "")
        if (normalized.count { it == '.' } > 1 || fraction.length > 2) return null
        val decimal = normalized.toBigDecimalOrNull() ?: return null
        if (decimal.signum() < 0) return null
        return runCatching {
            decimal.movePointRight(2).setScale(0, RoundingMode.UNNECESSARY).longValueExact()
        }.getOrNull()
    }

    // Ticket-safe amount without a currency symbol, grouped by thousands (1,000.00) and including shortages such as -20.50.
    // Display only: fromInput reads commas as decimal marks, so this output must never be parsed back.
    fun formatAmount(centavos: Long): String {
        val sign = if (centavos < 0) "-" else ""
        val absolute = if (centavos == Long.MIN_VALUE) Long.MAX_VALUE else if (centavos < 0) -centavos else centavos
        val pesos = (absolute / 100).toString().reversed().chunked(3).joinToString(",").reversed()
        return "$sign$pesos.${(absolute % 100).toString().padStart(2, '0')}"
    }

    fun format(centavos: Long): String {
        val amount = formatAmount(centavos)
        return if (amount.startsWith("-")) "-\$${amount.drop(1)}" else "\$$amount"
    }

    // Rounds the mean ticket to the nearest centavo instead of truncating toward zero.
    fun averageCentavos(totalCentavos: Long, count: Int): Long {
        if (count <= 0) return 0
        return BigDecimal.valueOf(totalCentavos)
            .divide(BigDecimal.valueOf(count.toLong()), 0, RoundingMode.HALF_UP)
            .longValueExact()
    }
}

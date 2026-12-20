package io.github.alexistrejo.pimienta.pos.domain

// Soft check for a mistyped "Efectivo recibido": asks to confirm when the cash change reaches the
// site threshold. It never blocks the sale.
object UnusualChangeWarning {
    // $1,000.00 MXN; must match PosOperationalConfig.DEFAULT_HIGH_CHANGE_WARNING_CENTAVOS on the server.
    const val DEFAULT_CENTAVOS: Long = 100_000L

    // Effective threshold from a raw policy value; null means the warning is disabled.
    fun thresholdCentavos(rawCentavos: Long?): Long? = when {
        rawCentavos == null || rawCentavos < 0 -> DEFAULT_CENTAVOS
        rawCentavos == 0L -> null
        else -> rawCentavos
    }

    // Effective threshold from the cached site policy; null means the warning is disabled.
    fun thresholdCentavos(policy: PosPolicy?): Long? = thresholdCentavos(policy?.highChangeWarningCentavos)

    fun shouldWarn(method: PaymentMethod, tenderedCentavos: Long, netCentavos: Long, thresholdCentavos: Long?): Boolean =
        thresholdCentavos != null &&
            method == PaymentMethod.CASH &&
            tenderedCentavos >= netCentavos &&
            SaleCalculator.changeCentavos(tenderedCentavos, netCentavos) >= thresholdCentavos
}

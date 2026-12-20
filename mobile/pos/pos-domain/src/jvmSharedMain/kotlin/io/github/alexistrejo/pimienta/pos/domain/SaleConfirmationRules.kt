package io.github.alexistrejo.pimienta.pos.domain

// Captures the manager approval that makes one draft discount eligible for confirmation.
// amountCentavos is the quoted discount (gross − charge). Confirm recomputes it from the mode.
data class SaleDiscountDraft(
    val amountCentavos: Long,
    val reason: String,
    val authorizedBy: LocalUser,
    val mode: DiscountMode,
    val targetCentavos: Long? = null,
)

// Money a sale stores once its lines, discount and payment passed validation.
data class SaleAmounts(
    val grossCentavos: Long,
    val discountCentavos: Long,
    val totalCentavos: Long,
    val tenderedCentavos: Long,
    val changeCentavos: Long,
)

// Local checks run before a sale is written. Failures carry the cashier-facing message.
object SaleConfirmationRules {
    // Rejects empty carts, invalid quantities/prices, unavailable products and malformed open amounts.
    fun validateLines(
        lines: List<CartLine>,
        findProduct: (String) -> Product?,
        allowOpenProducts: Boolean,
        openAmountCategories: Set<String>,
    ): Result<Unit> {
        if (lines.isEmpty()) return Result.failure(IllegalArgumentException("El carrito está vacío."))
        if (lines.any { it.quantity <= 0 || it.unitPriceCentavos <= 0 }) {
            return Result.failure(IllegalArgumentException("Hay una línea con cantidad o precio inválido."))
        }
        lines.forEach { line ->
            when (line.lineType) {
                SaleLineType.CATALOG -> {
                    val product = line.productId?.let(findProduct)
                        ?: return Result.failure(IllegalArgumentException("No se encontró ${line.name} en el catálogo local."))
                    if (!product.available) {
                        return Result.failure(IllegalArgumentException("${product.name} no está disponible."))
                    }
                    // Controlled stock is deducted after the sale, including below zero.
                }
                SaleLineType.PENDING_CATALOG -> Unit
                SaleLineType.OPEN_AMOUNT -> openAmountProblem(line, allowOpenProducts, openAmountCategories)
                    ?.let { return Result.failure(it) }
            }
        }
        return Result.success(Unit)
    }

    // Recomputes the authorized mode against the costs snapshotted for this sale.
    fun resolveDiscount(discount: SaleDiscountDraft?, costedLines: List<CartLine>): Result<Long> {
        if (discount == null) return Result.success(0L)
        if (discount.reason.isBlank() || !discount.authorizedBy.isManagerOrAdmin) {
            return Result.failure(IllegalArgumentException("El descuento no es válido."))
        }
        return when (val quote = SaleCalculator.quote(discount.mode, costedLines, discount.targetCentavos)) {
            is DiscountQuote.Accepted -> Result.success(quote.discountCentavos)
            is DiscountQuote.Blocked -> Result.failure(DiscountRejectedException(quote.block, quote.lineNames))
        }
    }

    // Checks the payment against the net total and returns what the sale row stores.
    fun amounts(
        grossCentavos: Long,
        discountCentavos: Long,
        method: PaymentMethod,
        tenderedCentavos: Long,
    ): Result<SaleAmounts> {
        val total = SaleCalculator.netCentavos(grossCentavos, discountCentavos)
        if (total == 0L && (method != PaymentMethod.CORTESIA || !SaleCalculator.isFullCourtesy(grossCentavos, discountCentavos))) {
            return Result.failure(IllegalArgumentException("Una venta en cero debe registrarse como cortesía."))
        }
        if (total > 0L && method == PaymentMethod.CORTESIA) {
            return Result.failure(IllegalArgumentException("La cortesía solo aplica cuando el descuento cubre el total."))
        }
        if (method == PaymentMethod.CASH && tenderedCentavos < total) {
            return Result.failure(IllegalArgumentException("El efectivo recibido es menor al total."))
        }
        val isCash = method == PaymentMethod.CASH
        return Result.success(
            SaleAmounts(
                grossCentavos = grossCentavos,
                discountCentavos = discountCentavos,
                totalCentavos = total,
                tenderedCentavos = if (isCash) tenderedCentavos else total,
                changeCentavos = if (isCash) SaleCalculator.changeCentavos(tenderedCentavos, total) else 0L,
            ),
        )
    }

    private fun openAmountProblem(
        line: CartLine,
        allowOpenProducts: Boolean,
        openAmountCategories: Set<String>,
    ): Exception? = when {
        !allowOpenProducts ->
            IllegalStateException("Monto abierto no está habilitado en esta sede.")
        line.quantity != 1 || line.unitPriceCentavos <= 0 ->
            IllegalArgumentException("Cada monto abierto debe ser una línea de cantidad 1.")
        line.category.trim() !in openAmountCategories ->
            IllegalArgumentException("La categoría ${line.category} no está permitida para monto abierto.")
        line.productId != null || !line.sourceBarcode.isNullOrBlank() || line.stockPolicy != "NOT_CONTROLLED" ->
            IllegalArgumentException("La línea de monto abierto no es válida.")
        !openAmountNameMatchesCategory(line.name, line.category) ->
            IllegalArgumentException("La descripción de monto abierto no coincide con la categoría.")
        else -> null
    }
}

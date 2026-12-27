package io.github.alexistrejo.pimienta.pos.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SaleConfirmationRulesTest {
    private val manager = LocalUser("m1", "Gerente", "MANAGER", "hash", true)
    private val cashier = LocalUser("c1", "Cajero", "CASHIER", "hash", true)
    private val agua = product("p1", available = true)
    private val agotado = product("p2", available = false)
    private val catalog = mapOf(agua.id to agua, agotado.id to agotado)

    @Test
    fun validCatalogCartPasses() {
        val result = validate(listOf(catalogLine("p1")))
        assertTrue(result.isSuccess)
    }

    @Test
    fun emptyCartAndInvalidLinesAreRejected() {
        assertMessage("El carrito está vacío.", validate(emptyList()))
        assertMessage("Hay una línea con cantidad o precio inválido.", validate(listOf(catalogLine("p1", quantity = 0))))
    }

    @Test
    fun missingOrUnavailableProductsAreRejected() {
        assertMessage("No se encontró Item en el catálogo local.", validate(listOf(catalogLine("missing"))))
        assertMessage("Item no está disponible.", validate(listOf(catalogLine("p2"))))
    }

    @Test
    fun pendingCatalogLinesSkipCatalogLookup() {
        val pending = catalogLine("missing").copy(lineType = SaleLineType.PENDING_CATALOG, productId = null, sourceBarcode = "750")
        assertTrue(validate(listOf(pending)).isSuccess)
    }

    @Test
    fun openAmountFollowsSitePolicy() {
        val line = openLine("Snack")
        assertTrue(validate(listOf(line), allowOpen = true, categories = setOf("Snack")).isSuccess)
        assertMessage("Monto abierto no está habilitado en esta sede.", validate(listOf(line), allowOpen = false, categories = setOf("Snack")))
        assertMessage(
            "La categoría Snack no está permitida para monto abierto.",
            validate(listOf(line), allowOpen = true, categories = setOf("Bebidas")),
        )
        assertMessage(
            "Cada monto abierto debe ser una línea de cantidad 1.",
            validate(listOf(line.copy(quantity = 2)), allowOpen = true, categories = setOf("Snack")),
        )
        assertMessage(
            "La descripción de monto abierto no coincide con la categoría.",
            validate(listOf(line.copy(name = "Otra cosa")), allowOpen = true, categories = setOf("Snack")),
        )
        assertMessage(
            "La línea de monto abierto no es válida.",
            validate(listOf(line.copy(stockPolicy = "CONTROLLED")), allowOpen = true, categories = setOf("Snack")),
        )
    }

    @Test
    fun noDiscountResolvesToZero() {
        assertEquals(0L, SaleConfirmationRules.resolveDiscount(null, listOf(catalogLine("p1"))).getOrThrow())
    }

    @Test
    fun discountNeedsReasonAndManager() {
        val lines = listOf(catalogLine("p1"))
        val noReason = SaleDiscountDraft(1_000, " ", manager, DiscountMode.FULL_COURTESY)
        val byCashier = SaleDiscountDraft(1_000, "Promo", cashier, DiscountMode.FULL_COURTESY)
        assertMessage("El descuento no es válido.", SaleConfirmationRules.resolveDiscount(noReason, lines))
        assertMessage("El descuento no es válido.", SaleConfirmationRules.resolveDiscount(byCashier, lines))
    }

    @Test
    fun discountIsRecomputedFromTheModeNotTheDraftAmount() {
        val lines = listOf(catalogLine("p1", unitPrice = 2_000))
        val draft = SaleDiscountDraft(amountCentavos = 1, reason = "Cliente", authorizedBy = manager, mode = DiscountMode.TARGET_AMOUNT, targetCentavos = 1_500)
        assertEquals(500L, SaleConfirmationRules.resolveDiscount(draft, lines).getOrThrow())
    }

    @Test
    fun atCostWithoutCostIsBlocked() {
        val lines = listOf(catalogLine("p1"))
        val draft = SaleDiscountDraft(0, "Empleado", manager, DiscountMode.AT_COST)
        val error = SaleConfirmationRules.resolveDiscount(draft, lines).exceptionOrNull()
        assertTrue(error is DiscountRejectedException)
        assertEquals(DiscountBlock.MISSING_UNIT_COST, (error as DiscountRejectedException).block)
    }

    @Test
    fun cashSaleStoresTenderedAndChange() {
        val amounts = SaleConfirmationRules.amounts(2_000, 0, PaymentMethod.CASH, 5_000).getOrThrow()
        assertEquals(SaleAmounts(2_000, 0, 2_000, 5_000, 3_000), amounts)
    }

    @Test
    fun cardSaleStoresTotalAsTenderedWithoutChange() {
        val amounts = SaleConfirmationRules.amounts(2_000, 500, PaymentMethod.EXTERNAL_CARD_MP, 0).getOrThrow()
        assertEquals(SaleAmounts(2_000, 500, 1_500, 1_500, 0), amounts)
    }

    @Test
    fun paymentRulesRejectShortCashAndMisusedCourtesy() {
        assertMessage("El efectivo recibido es menor al total.", SaleConfirmationRules.amounts(2_000, 0, PaymentMethod.CASH, 1_000))
        assertMessage("Una venta en cero debe registrarse como cortesía.", SaleConfirmationRules.amounts(2_000, 2_000, PaymentMethod.CASH, 0))
        assertMessage("La cortesía solo aplica cuando el descuento cubre el total.", SaleConfirmationRules.amounts(2_000, 500, PaymentMethod.CORTESIA, 0))
        assertTrue(SaleConfirmationRules.amounts(2_000, 2_000, PaymentMethod.CORTESIA, 0).isSuccess)
    }

    private fun validate(lines: List<CartLine>, allowOpen: Boolean = false, categories: Set<String> = emptySet()) =
        SaleConfirmationRules.validateLines(lines, { catalog[it] }, allowOpen, categories)

    private fun assertMessage(expected: String, result: Result<*>) {
        assertEquals(expected, result.exceptionOrNull()?.message)
    }

    private fun catalogLine(productId: String, quantity: Int = 1, unitPrice: Long = 1_500) =
        CartLine(productId, "Item", "Bebidas", unitPrice, "NOT_CONTROLLED", quantity)

    private fun openLine(category: String) = CartLine(
        productId = null,
        name = formatOpenAmountProductName(category),
        category = category,
        unitPriceCentavos = 4_500,
        stockPolicy = "NOT_CONTROLLED",
        quantity = 1,
        lineType = SaleLineType.OPEN_AMOUNT,
        cartLineId = "open-1",
    )

    private fun product(id: String, available: Boolean) = Product(
        id = id,
        sku = "SKU-$id",
        barcode = null,
        name = "Item",
        saleCategory = "Bebidas",
        unit = "PZA",
        price = "15.00",
        cost = "0",
        available = available,
        stock = "0",
        stockMin = "0",
        stockPolicy = "NOT_CONTROLLED",
        negativeStockLimit = null,
    )
}

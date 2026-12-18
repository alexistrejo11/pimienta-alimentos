package io.github.alexistrejo.pimienta.pos.domain

import io.github.alexistrejo.pimienta.pos.data.local.entity.LocalUserEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.PosPolicyEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.ProductEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Entity overloads must delegate to the shared :pos-domain rules; the rules themselves are tested there.
class DomainPolicyAdaptersTest {

    private fun policy(highSale: Long?, highChange: Long?) = PosPolicyEntity(
        siteId = "1",
        allowNegativeStock = true,
        allowOpenProducts = false,
        defaultNegativeStockLimit = null,
        staleCatalogWarnHours = 24,
        staleCatalogBlockHours = 72,
        openAmountCategoriesJson = "[]",
        highSaleWarningCentavos = highSale,
        highChangeWarningCentavos = highChange,
    )

    private fun product(id: String, sku: String, barcode: String?) = ProductEntity(
        id = id,
        sku = sku,
        barcode = barcode,
        name = "Item",
        saleCategory = "Bebidas",
        unit = "PZA",
        price = "10.00",
        cost = "0",
        available = true,
        stock = "0",
        stockMin = "0",
        stockPolicy = "NOT_CONTROLLED",
        negativeStockLimit = null,
    )

    private fun catalogLine(productId: String) = CartLine(
        productId = productId,
        name = "Item",
        category = "Bebidas",
        unitPriceCentavos = 1000,
        stockPolicy = "NOT_CONTROLLED",
        quantity = 1,
    )

    @Test
    fun thresholdsReadTheMatchingEntityField() {
        assertEquals(HighSaleWarning.DEFAULT_CENTAVOS, HighSaleWarning.thresholdCentavos(null as PosPolicyEntity?))
        assertEquals(500_000L, HighSaleWarning.thresholdCentavos(policy(highSale = 500_000, highChange = 0)))
        assertNull(HighSaleWarning.thresholdCentavos(policy(highSale = 0, highChange = 50_000)))

        assertEquals(UnusualChangeWarning.DEFAULT_CENTAVOS, UnusualChangeWarning.thresholdCentavos(null as PosPolicyEntity?))
        assertEquals(50_000L, UnusualChangeWarning.thresholdCentavos(policy(highSale = 0, highChange = 50_000)))
        assertNull(UnusualChangeWarning.thresholdCentavos(policy(highSale = 500_000, highChange = 0)))
    }

    @Test
    fun saleTicketUsesEntityBarcodeRule() {
        val packaged = product(id = "p1", sku = "SKU-1", barcode = "750111")
        val skuEcho = product(id = "p2", sku = "SAME", barcode = "SAME")
        val products = mapOf(packaged.id to packaged, skuEcho.id to skuEcho)

        assertFalse(SaleTicketPolicy.shouldQueueAutomaticSaleTicket(true, listOf(catalogLine("p1")), products))
        assertTrue(SaleTicketPolicy.shouldQueueAutomaticSaleTicket(true, listOf(catalogLine("p2")), products))
        assertTrue(SaleTicketPolicy.shouldQueueAutomaticSaleTicket(false, listOf(catalogLine("p1")), products))
    }

    @Test
    fun withdrawalOperatorUsesEntityDisplayName() {
        val laura = LocalUserEntity("5", "Laura", "MANAGER", "hash", true)
        assertEquals("Laura", WithdrawalLabels.operator("5", laura))
        assertEquals("Operador #2", WithdrawalLabels.operator("2", null as LocalUserEntity?))
    }

    @Test
    fun entityRoleRulesMatchDomainRoleRules() {
        val roles = listOf("ADMIN", "admin", "SUPERADMIN", " manager ", "Cashier", "AUDITOR", "")
        roles.forEach { role ->
            assertEquals(role, LocalUser.normalizeRole(role), LocalUserEntity.normalizeRole(role))
            assertEquals(role, LocalUser.spanishRoleLabel(role), LocalUserEntity.spanishRoleLabel(role))
        }
    }
}

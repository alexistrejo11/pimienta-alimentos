package io.github.alexistrejo.pimienta.pos.domain

import io.github.alexistrejo.pimienta.pos.data.local.entity.LocalUserEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.ProductEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// Entity overloads used inside Room transactions must delegate to the shared :pos-domain rules.
class DomainPolicyAdaptersTest {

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
    fun saleTicketUsesEntityBarcodeRule() {
        val packaged = product(id = "p1", sku = "SKU-1", barcode = "750111")
        val skuEcho = product(id = "p2", sku = "SAME", barcode = "SAME")
        val products = mapOf(packaged.id to packaged, skuEcho.id to skuEcho)

        assertFalse(SaleTicketPolicy.shouldQueueAutomaticSaleTicket(true, listOf(catalogLine("p1")), products))
        assertTrue(SaleTicketPolicy.shouldQueueAutomaticSaleTicket(true, listOf(catalogLine("p2")), products))
        assertTrue(SaleTicketPolicy.shouldQueueAutomaticSaleTicket(false, listOf(catalogLine("p1")), products))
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
